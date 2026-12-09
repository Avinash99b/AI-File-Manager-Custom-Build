package com.aviansh.aifilemanager.domain.agent

/**
 * Returns the first balanced `{ ... }` JSON object found in [raw].
 *
 * Models routinely wrap their JSON in markdown fences or surrounding prose
 * ("Sure, here is the plan: { ... }"). The previous implementation only stripped
 * leading/trailing fences, so any extra text caused a parse failure and burned a
 * loop iteration. This scans for the object and tracks brace depth while
 * ignoring braces that appear inside JSON strings.
 *
 * Returns null when no complete object is present.
 */
internal fun extractJsonObject(raw: String): String? {
    if (raw.isBlank()) return null

    val start = raw.indexOf('{')
    if (start < 0) return null

    var depth = 0
    var inString = false
    var escaped = false

    for (i in start until raw.length) {
        val c = raw[i]
        if (inString) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> inString = false
            }
        } else {
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return raw.substring(start, i + 1)
                }
            }
        }
    }
    return null
}
