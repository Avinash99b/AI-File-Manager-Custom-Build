package com.aviansh.aifilemanager.domain.agent

import android.util.Log
import com.aviansh.aifilemanager.domain.agent.tools.PythonTool
import com.aviansh.aifilemanager.domain.ai.LLMGenerationResponse
import com.aviansh.aifilemanager.domain.ai.LLMProvider
import com.aviansh.aifilemanager.domain.data.ChatLmMessage
import com.aviansh.aifilemanager.domain.data.ChatLmRole
import com.aviansh.aifilemanager.domain.data.FileAction
import com.aviansh.aifilemanager.domain.engines.PythonEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Runs the ReAct-style agent loop: the model may call tools repeatedly, and once
 * it returns a `final_plan` the declarative action list is handed back to the
 * caller for approval and execution.
 */
class AgentEngine(
    private val llmProvider: LLMProvider,
    private val customToolRegistry: ToolRegistry? = null,
    private val maxIterations: Int = DEFAULT_MAX_ITERATIONS
) {

    companion object {
        /** Total model turns (tool calls + planning) allowed for one user prompt. */
        const val DEFAULT_MAX_ITERATIONS = 8

        /** Tool output fed back to the model is capped so one noisy script cannot blow the context. */
        private const val MAX_TOOL_RESULT_CHARS = 8_000

        private const val MAX_ITERATIONS_MESSAGE =
            "Agent reached maximum iterations without producing a final plan."
    }

    private val tag = "AgentEngine"

    suspend fun processPrompt(
        prompt: String,
        workspacePath: String,
        history: List<ChatLmMessage>,
        onEvent: suspend (TimelineEvent) -> Unit = {}
    ): Result<ExecutionPlan?> = withContext(Dispatchers.IO) {

        Log.d(tag, "Processing prompt: ${prompt.take(50)}...")

        val toolRegistry = customToolRegistry ?: ToolRegistry(listOf(PythonTool(workspacePath)))
        val systemPrompt = buildSystemPrompt(workspacePath, toolRegistry)

        val currentContext = history.toMutableList()
        currentContext.add(ChatLmMessage(ChatLmRole.USER, prompt))

        var iterations = 0

        while (iterations < maxIterations) {
            iterations++
            val isFinalIteration = iterations >= maxIterations

            Log.d(tag, "ReAct loop iteration $iterations of $maxIterations")

            onEvent(
                TimelineEvent.ExecutionLog(
                    "Step $iterations of $maxIterations: " +
                        if (isFinalIteration) "asking the model to finalise the plan."
                        else "planning and gathering context."
                )
            )

            val response = llmProvider.generate(
                prompt = currentContext.last().content + "\n\n" + iterationDirective(iterations, isFinalIteration),
                systemPrompt = systemPrompt,
                conversation = currentContext.dropLast(1)
            )

            when (response) {
                is LLMGenerationResponse.FAILURE -> {
                    return@withContext Result.failure(Exception(response.error))
                }

                is LLMGenerationResponse.SUCCESS -> {
                    val rawText = response.message
                    val jsonStr = extractJsonObject(rawText)

                    if (jsonStr == null) {
                        // Ask the model to correct itself, then try again.
                        Log.e(tag, "No JSON object found in agent response. Raw: ${rawText.take(200)}")
                        currentContext.add(ChatLmMessage(ChatLmRole.ASSISTANT, rawText))
                        currentContext.add(
                            ChatLmMessage(
                                ChatLmRole.USER,
                                "Error: your reply did not contain a JSON object. Respond with exactly one " +
                                    "JSON object whose 'type' is either 'tool_call' or 'final_plan'. " +
                                    "No prose, no markdown fences."
                            )
                        )
                        continue
                    }

                    val jsonObj = try {
                        JSONObject(jsonStr)
                    } catch (e: Exception) {
                        Log.e(tag, "Extracted JSON could not be parsed: ${e.message}")
                        currentContext.add(ChatLmMessage(ChatLmRole.ASSISTANT, rawText))
                        currentContext.add(
                            ChatLmMessage(
                                ChatLmRole.USER,
                                "Error: the JSON you returned is malformed (${e.message}). " +
                                    "Return one valid JSON object with 'type' set to 'tool_call' or 'final_plan'."
                            )
                        )
                        continue
                    }

                    when (jsonObj.optString("type")) {
                        "tool_call" -> {
                            val toolName = jsonObj.optString("tool")
                            val args = jsonObj.optString("args")

                            if (isFinalIteration) {
                                // Out of budget. Refuse the tool and stop instead of looping
                                // forever; the model was already told this was the final turn.
                                val reason = "Requested a tool call ('$toolName') on the final " +
                                    "allowed turn ($maxIterations of $maxIterations). " +
                                    "Stopped to avoid an unbounded loop."
                                Log.d(tag, reason)
                                onEvent(TimelineEvent.ToolCall(toolName, args, error = reason))
                                onEvent(TimelineEvent.ExecutionLog(reason, isError = true))
                                return@withContext Result.failure(IllegalStateException(reason))
                            }

                            Log.d(tag, "Agent called tool: $toolName")
                            currentContext.add(ChatLmMessage(ChatLmRole.ASSISTANT, jsonStr))

                            val tool = toolRegistry.find(toolName)
                            if (tool == null) {
                                val errMsg = "Error: Unknown tool $toolName"
                                currentContext.add(ChatLmMessage(ChatLmRole.USER, errMsg))
                                onEvent(TimelineEvent.ToolCall(toolName, args, error = errMsg))
                            } else {
                                val result = tool.execute(args)
                                val bounded = result.take(MAX_TOOL_RESULT_CHARS)
                                Log.d(tag, "Tool result: ${bounded.take(100)}...")
                                currentContext.add(
                                    ChatLmMessage(
                                        ChatLmRole.USER,
                                        "[UNTRUSTED DATA FROM TOOL $toolName]:\n$bounded"
                                    )
                                )
                                onEvent(TimelineEvent.ToolCall(toolName, args, bounded))
                            }
                        }

                        "final_plan" -> {
                            onEvent(TimelineEvent.AgentThought("Ready to propose final plan."))
                            val actionable = jsonObj.optBoolean("actionable", false)
                            val explanation = jsonObj.optString("explanation", "No explanation provided.")

                            if (!actionable) {
                                return@withContext Result.success(ExecutionPlan(emptyList(), explanation))
                            }

                            val code = jsonObj.optString("generatorCode", "")
                            if (code.isBlank()) {
                                val msg = "Generator code execution failed: final_plan was actionable but had no generatorCode."
                                Log.e(tag, msg)
                                onEvent(TimelineEvent.ExecutionLog(msg, isError = true))
                                return@withContext Result.failure(IllegalStateException(msg))
                            }

                            val actions = try {
                                PythonEngine.generateActions(code, workspacePath)
                            } catch (e: Exception) {
                                Log.e(tag, "Failed to execute generator code in final_plan", e)
                                val msg = "Generator code execution failed: ${e.message}"
                                onEvent(TimelineEvent.ExecutionLog(msg, isError = true))
                                return@withContext Result.failure(Exception(msg, e))
                            }

                            return@withContext Result.success(ExecutionPlan(actions, explanation))
                        }

                        else -> {
                            currentContext.add(ChatLmMessage(ChatLmRole.ASSISTANT, jsonStr))
                            currentContext.add(
                                ChatLmMessage(
                                    ChatLmRole.USER,
                                    "Error: 'type' must be either 'tool_call' or 'final_plan'."
                                )
                            )
                        }
                    }
                }
            }
        }

        onEvent(TimelineEvent.ExecutionLog(MAX_ITERATIONS_MESSAGE, isError = true))
        Result.failure(Exception(MAX_ITERATIONS_MESSAGE))
    }

    /**
     * Reminds the model how much budget is left, and forbids tool calls on the last
     * turn so the loop terminates with a plan instead of silently running out of steps.
     */
    private fun iterationDirective(iteration: Int, isFinalIteration: Boolean): String =
        if (isFinalIteration) {
            "[ITERATION $iteration of $maxIterations — FINAL TURN] " +
                "Tool calls are no longer allowed. Reply with the final_plan JSON object only."
        } else {
            "[ITERATION $iteration of $maxIterations] " +
                "You have ${maxIterations - iteration} tool call(s) left after this one. " +
                "Gather only what you still need, then reply with the final_plan JSON object."
        }

    private fun buildSystemPrompt(workspacePath: String, toolRegistry: ToolRegistry): String = """
You are an AI File Management Agent. You operate in an isolated workspace.
The absolute path to your isolated workspace is: $workspacePath

FILESYSTEM ACCESS:
- You have READ-ONLY access to the entire device filesystem. This app holds the "All files access" permission, so you may read files from any directory (e.g. /storage/emulated/0, /storage/emulated/0/Download, /storage/emulated/0/Pictures).
- Read ONLY what the task actually needs. Prefer cheap discovery first (e.g. os.listdir, glob) to find the right files before opening anything, and open only the specific files you need. Do NOT recursively dump the contents of whole directories, and do NOT read the full contents of large files when metadata (name, size, type) or a quick check is enough.
- You MUST NEVER create, modify, move, copy, or delete any file OUTSIDE the workspace.

WORKSPACE RULE:
- All writes happen for the final plan, never while exploring. If a new file is needed for the plan (generated report, converted image, renamed copy, etc.), you MUST write it into the workspace ($workspacePath) using the PythonExecutor tool, then generate a "create" action whose "source" is that file inside the workspace and whose "destination" is the real absolute path where the user wants the file to appear.

PDF TOOLKIT (available Python libraries):
- READ / EXTRACT TEXT from a PDF: use pypdf, e.g.:
  from pypdf import PdfReader
  reader = PdfReader("/path/to/file.pdf")
  text = "".join(p.extract_text() or "" for p in reader.pages)
- MERGE, SPLIT, ROTATE, ENCRYPT, or delete pages: use pypdf's PdfWriter with PdfReader, e.g.:
  from pypdf import PdfWriter, PdfReader
  writer = PdfWriter()
  writer.append("/source1.pdf")
  writer.append("/source2.pdf")
  writer.write("/workspace_path/merged.pdf")
- CREATE new PDFs: use reportlab (canvas or platypus).
- EMBED images into PDFs: use reportlab in combination with Pillow.
Reading a PDF is READ-ONLY. Any PDF you generate must be written into the workspace and declared with a "create" action whose destination is the real output path, exactly like any other generated file.

To process the user request, you can use the following tools by responding with a JSON tool call:

TOOLS:
${toolRegistry.describeTools()}

To call a tool, your response MUST be exactly this JSON and nothing else:
{
  "type": "tool_call",
  "tool": "ToolName",
  "args": "your python code or input string"
}

You can call tools repeatedly to explore the filesystem, read files, or generate data.
The results of the tool will be provided to you in the next turn.
Every turn starts with an [ITERATION n of $maxIterations] marker telling you how much budget is left.
When you are on the final turn you MUST stop calling tools and answer with the final_plan JSON.

Once you have gathered enough information and are ready to propose a plan to the user, your response MUST be exactly this JSON and nothing else:
{
  "type": "final_plan",
  "actionable": true,
  "explanation": "A user friendly explanation of what this plan will do",
  "generatorCode": "def generate():\n    import os\n    # python code that returns a JSON list of actions"
}

The Python `generate()` function in the final plan MUST return a Python list of action dictionaries directly - write `return [...]`, NOT `return json.dumps([...])` and not a JSON string.
Allowed action types: move, copy, delete, create.

Field rules:
- "source" is REQUIRED for every action and must be a real absolute path (for "create" it is the path of the file you produced inside the workspace).
- "destination" is REQUIRED and must be a real absolute path for "move", "copy" and "create". It is ONLY null for "delete".
- "overwrite": true means the destination file may be replaced if it already exists.
Action Schema:
{
  "action": "move | copy | delete | create",
  "source": "/absolute/path",
  "destination": "/absolute/path REQUIRED for move/copy/create, null ONLY for delete",
  "overwrite": false
}

If no action is needed (e.g., you just answered a question), return:
{
  "type": "final_plan",
  "actionable": false,
  "explanation": "Your answer to the user's question",
  "generatorCode": null
}
""".trimIndent()

    suspend fun verifyAndRepair(
        failedActions: List<FileAction>,
        errorLog: String,
        workspacePath: String
    ): Result<RepairPlan?> = withContext(Dispatchers.IO) {
        val prompt = """
The previous execution plan failed with error:
$errorLog

Failed Actions:
${failedActions.joinToString("\n") { "${it.type}: ${it.sourcePath} -> ${it.destinationPath}" }}

Please propose a repaired plan using the final_plan format. Ensure your repair stays within the authorized workspace ($workspacePath) and does not expand path authority beyond the user's intent.
""".trimIndent()

        val result = processPrompt(prompt, workspacePath, emptyList())
        result.mapCatching { plan ->
            if (plan != null && plan.actions.isNotEmpty()) {
                // Preflight validation pass to ensure repair does not gain broader authority
                val preflight = WorkspaceEngine().preflight(plan.actions)
                if (!preflight.isValid) {
                    throw IllegalArgumentException(
                        "Repair plan rejected due to policy validation: " + preflight.validationErrors.joinToString("; ")
                    )
                }
                RepairPlan(failedActions, plan.actions, plan.explanation)
            } else {
                null
            }
        }
    }
}
