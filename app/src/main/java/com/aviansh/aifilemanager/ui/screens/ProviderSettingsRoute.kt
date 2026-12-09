package com.aviansh.aifilemanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aviansh.aifilemanager.domain.ai.ProviderKind
import com.aviansh.aifilemanager.domain.ai.ThinkingLevel
import com.aviansh.aifilemanager.domain.ai.providers.GeminiAIProvider
import com.aviansh.aifilemanager.domain.ai.providers.OpenAICompatibleProvider
import com.aviansh.aifilemanager.domain.prefs.GeminiPreferences
import com.aviansh.aifilemanager.domain.repository.GeminiModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val PresetGeminiModels = listOf(
    "gemini-3.1-flash-lite",
    "gemini-3.1-flash",
    "gemini-3.1-pro",
    "gemini-2.5-flash",
    "gemini-2.5-pro"
)

private const val OPENAI_BASE_URL_HINT =
    "Examples: https://api.openai.com/v1  ·  https://openrouter.ai/api/v1  ·  http://192.168.1.10:11434/v1"

private fun providerDisplayName(kind: ProviderKind): String = when (kind) {
    ProviderKind.GEMINI -> "Google Gemini"
    ProviderKind.OPENAI_COMPATIBLE -> "OpenAI-compatible"
}

@Immutable
data class ProviderSettingsUiState(
    /** Which provider tab is open in the UI. */
    val selectedProvider: ProviderKind = ProviderKind.GEMINI,
    /** Which provider the agent will actually use (the last saved one). */
    val activeProvider: ProviderKind = ProviderKind.GEMINI,

    // --- Gemini ---
    val geminiApiKey: String = "",
    val geminiModelName: String = PresetGeminiModels.first(),
    val geminiCustomModelEnabled: Boolean = false,
    val geminiCustomModelText: String = "",
    val geminiApiKeyVisible: Boolean = false,
    val isGeminiConfigured: Boolean = false,

    // --- OpenAI-compatible ---
    val openAiBaseUrl: String = GeminiPreferences.DEFAULT_OPENAI_BASE_URL,
    val openAiModelName: String = "",
    val openAiApiKey: String = "",
    val openAiApiKeyVisible: Boolean = false,
    val openAiThinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
    val availableModels: List<String> = emptyList(),
    val isOpenAiConfigured: Boolean = false,

    // --- Shared ---
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isTesting: Boolean = false,
    val isFetchingModels: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val connectionResult: String? = null
) {
    val effectiveGeminiModel: String
        get() = if (geminiCustomModelEnabled) geminiCustomModelText.trim() else geminiModelName.trim()

    val canSaveGemini: Boolean
        get() = !isLoading && !isSaving && !isTesting &&
            geminiApiKey.isNotBlank() && effectiveGeminiModel.isNotBlank()

    val canTestGemini: Boolean
        get() = canSaveGemini

    val canSaveOpenAi: Boolean
        get() = !isLoading && !isSaving && !isTesting &&
            openAiBaseUrl.isNotBlank() && openAiModelName.isNotBlank()

    val canTestOpenAi: Boolean
        get() = canSaveOpenAi

    val canFetchModels: Boolean
        get() = !isLoading && !isFetchingModels && openAiBaseUrl.isNotBlank()

    val canSaveSelected: Boolean
        get() = if (selectedProvider == ProviderKind.GEMINI) canSaveGemini else canSaveOpenAi

    val canTestSelected: Boolean
        get() = if (selectedProvider == ProviderKind.GEMINI) canTestGemini else canTestOpenAi

    val isSelectedProviderConfigured: Boolean
        get() = if (selectedProvider == ProviderKind.GEMINI) isGeminiConfigured else isOpenAiConfigured
}

sealed interface ProviderSettingsEvent {
    data class Snackbar(val message: String) : ProviderSettingsEvent
}

@HiltViewModel
class ProviderSettingsViewModel @Inject constructor(
    private val repository: GeminiModelRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProviderSettingsUiState())
    val uiState: StateFlow<ProviderSettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ProviderSettingsEvent>()
    val events: SharedFlow<ProviderSettingsEvent> = _events

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, connectionResult = null) }

            val active = repository.getActiveProviderKind()

            val geminiKey = repository.getApiKey().orEmpty()
            val storedGeminiModel = repository.getModelName().orEmpty().ifBlank { PresetGeminiModels.first() }
            val geminiIsCustom = storedGeminiModel !in PresetGeminiModels

            val openAi = repository.getOpenAiConfig()
            val openAiKey = repository.getOpenAiApiKey().orEmpty()

            _uiState.update {
                it.copy(
                    selectedProvider = active,
                    activeProvider = active,
                    geminiApiKey = geminiKey,
                    geminiModelName = if (geminiIsCustom) PresetGeminiModels.first() else storedGeminiModel,
                    geminiCustomModelEnabled = geminiIsCustom,
                    geminiCustomModelText = if (geminiIsCustom) storedGeminiModel else "",
                    isGeminiConfigured = geminiKey.isNotBlank(),
                    openAiBaseUrl = openAi.baseUrl,
                    openAiModelName = openAi.modelName,
                    openAiApiKey = openAiKey,
                    openAiThinkingLevel = openAi.thinkingLevel,
                    isOpenAiConfigured = openAi.modelName.isNotBlank(),
                    availableModels = emptyList(),
                    isLoading = false,
                    connectionResult = null
                )
            }
        }
    }

    fun selectProvider(kind: ProviderKind) {
        _uiState.update { it.copy(selectedProvider = kind, connectionResult = null) }
    }

    // ------------------------------------------------------------ Gemini input

    fun onGeminiApiKeyChange(value: String) =
        _uiState.update { it.copy(geminiApiKey = value, connectionResult = null) }

    fun onGeminiModelChange(value: String) =
        _uiState.update {
            it.copy(
                geminiModelName = value,
                geminiCustomModelEnabled = false,
                geminiCustomModelText = "",
                connectionResult = null
            )
        }

    fun onGeminiCustomModelEnabledChange(enabled: Boolean) =
        _uiState.update {
            it.copy(
                geminiCustomModelEnabled = enabled,
                geminiCustomModelText = if (enabled && it.geminiCustomModelText.isBlank()) it.geminiModelName else it.geminiCustomModelText,
                connectionResult = null
            )
        }

    fun onGeminiCustomModelTextChange(value: String) =
        _uiState.update { it.copy(geminiCustomModelText = value, connectionResult = null) }

    fun toggleGeminiApiKeyVisibility() =
        _uiState.update { it.copy(geminiApiKeyVisible = !it.geminiApiKeyVisible) }

    // ------------------------------------------------- OpenAI-compatible input

    fun onOpenAiBaseUrlChange(value: String) =
        _uiState.update { it.copy(openAiBaseUrl = value, connectionResult = null, availableModels = emptyList()) }

    fun onOpenAiModelChange(value: String) =
        _uiState.update { it.copy(openAiModelName = value, connectionResult = null) }

    fun onOpenAiApiKeyChange(value: String) =
        _uiState.update { it.copy(openAiApiKey = value, connectionResult = null) }

    fun onOpenAiThinkingLevelChange(level: ThinkingLevel) =
        _uiState.update { it.copy(openAiThinkingLevel = level, connectionResult = null) }

    fun toggleOpenAiApiKeyVisibility() =
        _uiState.update { it.copy(openAiApiKeyVisible = !it.openAiApiKeyVisible) }

    fun showDeleteDialog(show: Boolean) =
        _uiState.update { it.copy(showDeleteDialog = show) }

    // ----------------------------------------------------------------- Actions

    fun saveGemini() {
        val state = _uiState.value
        val apiKey = state.geminiApiKey.trim()
        val model = state.effectiveGeminiModel

        if (apiKey.isBlank()) {
            emitSnackbar("Gemini API key cannot be empty.")
            return
        }
        if (model.isBlank()) {
            emitSnackbar("Gemini model name cannot be empty.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, connectionResult = null) }
            try {
                repository.save(apiKey = apiKey, modelName = model)
                repository.setActiveProviderKind(ProviderKind.GEMINI)
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        isGeminiConfigured = true,
                        activeProvider = ProviderKind.GEMINI,
                        connectionResult = "Gemini configuration saved and set as the active provider."
                    )
                }
                emitSnackbar("Gemini configuration saved.")
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                emitSnackbar(e.message ?: "Failed to save Gemini configuration.")
            }
        }
    }

    fun saveOpenAi() {
        val state = _uiState.value
        val baseUrl = state.openAiBaseUrl.trim()
        val model = state.openAiModelName.trim()

        if (baseUrl.isBlank()) {
            emitSnackbar("Endpoint base URL cannot be empty.")
            return
        }
        if (model.isBlank()) {
            emitSnackbar("Model id cannot be empty.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, connectionResult = null) }
            try {
                repository.saveOpenAiConfig(
                    baseUrl = baseUrl,
                    modelName = model,
                    thinkingLevel = state.openAiThinkingLevel,
                    apiKey = state.openAiApiKey
                )
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        isOpenAiConfigured = true,
                        activeProvider = ProviderKind.OPENAI_COMPATIBLE,
                        connectionResult = "OpenAI-compatible configuration saved and set as the active provider."
                    )
                }
                emitSnackbar("Endpoint configuration saved.")
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                emitSnackbar(e.message ?: "Failed to save endpoint configuration.")
            }
        }
    }

    fun testGemini() {
        val state = _uiState.value
        val apiKey = state.geminiApiKey.trim()
        val model = state.effectiveGeminiModel

        if (apiKey.isBlank() || model.isBlank()) {
            emitSnackbar("Gemini API key and model are required.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isTesting = true, connectionResult = null) }
            try {
                // Test the values currently on screen, not the values already saved.
                val provider = GeminiAIProvider(apiKey = apiKey, modelName = model)
                val success = provider.test()
                _uiState.update {
                    it.copy(
                        isTesting = false,
                        connectionResult = if (success) "Gemini connection successful." else "Gemini connection failed."
                    )
                }
                emitSnackbar(if (success) "Gemini connection looks good." else "Gemini test failed.")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isTesting = false, connectionResult = e.message ?: "Connection failed.")
                }
                emitSnackbar(e.message ?: "Connection failed.")
            }
        }
    }

    fun testOpenAi() {
        val state = _uiState.value
        val baseUrl = state.openAiBaseUrl.trim()
        val model = state.openAiModelName.trim()

        if (baseUrl.isBlank() || model.isBlank()) {
            emitSnackbar("Endpoint URL and model id are required.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isTesting = true, connectionResult = null) }
            try {
                // Test the values currently on screen, not the values already saved.
                val provider = OpenAICompatibleProvider(
                    apiKey = state.openAiApiKey.trim(),
                    modelName = model,
                    rawBaseUrl = baseUrl,
                    thinkingLevel = state.openAiThinkingLevel
                )
                val success = provider.test()
                _uiState.update {
                    it.copy(
                        isTesting = false,
                        connectionResult = if (success) {
                            "Endpoint reachable at ${OpenAICompatibleProvider.normalizeBaseUrl(baseUrl)}."
                        } else {
                            "Endpoint test failed. Check the base URL and API key."
                        }
                    )
                }
                emitSnackbar(if (success) "Endpoint looks good." else "Endpoint test failed.")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isTesting = false, connectionResult = e.message ?: "Connection failed.")
                }
                emitSnackbar(e.message ?: "Connection failed.")
            }
        }
    }

    fun fetchOpenAiModels() {
        val state = _uiState.value
        val baseUrl = state.openAiBaseUrl.trim()

        if (baseUrl.isBlank()) {
            emitSnackbar("Enter an endpoint base URL first.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, connectionResult = null) }
            try {
                val provider = OpenAICompatibleProvider(
                    apiKey = state.openAiApiKey.trim(),
                    modelName = state.openAiModelName.trim(),
                    rawBaseUrl = baseUrl,
                    thinkingLevel = state.openAiThinkingLevel
                )
                val models = provider.fetchModels()
                _uiState.update {
                    it.copy(
                        isFetchingModels = false,
                        availableModels = models,
                        openAiModelName = if (it.openAiModelName.isBlank() && models.isNotEmpty()) models.first() else it.openAiModelName,
                        connectionResult = if (models.isEmpty()) {
                            "The endpoint returned an empty model list."
                        } else {
                            "Loaded ${models.size} model(s) from the endpoint."
                        }
                    )
                }
                emitSnackbar(if (models.isEmpty()) "No models returned by endpoint." else "Loaded ${models.size} model(s).")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isFetchingModels = false, connectionResult = e.message ?: "Could not fetch models.")
                }
                emitSnackbar(e.message ?: "Could not fetch models.")
            }
        }
    }

    fun deleteSelectedProvider() {
        val kind = _uiState.value.selectedProvider
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, showDeleteDialog = false, connectionResult = null) }
            try {
                when (kind) {
                    ProviderKind.GEMINI -> {
                        repository.clear()
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                isGeminiConfigured = false,
                                geminiApiKey = "",
                                geminiModelName = PresetGeminiModels.first(),
                                geminiCustomModelEnabled = false,
                                geminiCustomModelText = "",
                                connectionResult = "Gemini configuration deleted."
                            )
                        }
                    }

                    ProviderKind.OPENAI_COMPATIBLE -> {
                        repository.clearOpenAiConfig()
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                isOpenAiConfigured = false,
                                openAiApiKey = "",
                                openAiModelName = "",
                                availableModels = emptyList(),
                                connectionResult = "OpenAI-compatible configuration deleted."
                            )
                        }
                    }
                }
                // Deleting may have moved the active selection back to Gemini.
                val active = repository.getActiveProviderKind()
                _uiState.update { it.copy(activeProvider = active) }
                emitSnackbar("Configuration deleted.")
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                emitSnackbar(e.message ?: "Failed to delete configuration.")
            }
        }
    }

    private fun emitSnackbar(message: String) {
        viewModelScope.launch {
            _events.emit(ProviderSettingsEvent.Snackbar(message))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSettingsRoute(
    viewModel: ProviderSettingsViewModel = hiltViewModel(),
    onBackClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is ProviderSettingsEvent.Snackbar -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    ProviderSettingsScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBackClick = onBackClick,
        onSelectProvider = viewModel::selectProvider,
        onGeminiApiKeyChange = viewModel::onGeminiApiKeyChange,
        onGeminiModelChange = viewModel::onGeminiModelChange,
        onGeminiCustomModelEnabledChange = viewModel::onGeminiCustomModelEnabledChange,
        onGeminiCustomModelTextChange = viewModel::onGeminiCustomModelTextChange,
        onToggleGeminiApiKeyVisibility = viewModel::toggleGeminiApiKeyVisibility,
        onOpenAiBaseUrlChange = viewModel::onOpenAiBaseUrlChange,
        onOpenAiModelChange = viewModel::onOpenAiModelChange,
        onOpenAiApiKeyChange = viewModel::onOpenAiApiKeyChange,
        onOpenAiThinkingLevelChange = viewModel::onOpenAiThinkingLevelChange,
        onToggleOpenAiApiKeyVisibility = viewModel::toggleOpenAiApiKeyVisibility,
        onFetchModels = viewModel::fetchOpenAiModels,
        onSave = {
            if (uiState.selectedProvider == ProviderKind.GEMINI) viewModel.saveGemini() else viewModel.saveOpenAi()
        },
        onTest = {
            if (uiState.selectedProvider == ProviderKind.GEMINI) viewModel.testGemini() else viewModel.testOpenAi()
        },
        onDeleteClick = { viewModel.showDeleteDialog(true) },
        onConfirmDelete = viewModel::deleteSelectedProvider,
        onDismissDelete = { viewModel.showDeleteDialog(false) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSettingsScreen(
    uiState: ProviderSettingsUiState,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onSelectProvider: (ProviderKind) -> Unit,
    onGeminiApiKeyChange: (String) -> Unit,
    onGeminiModelChange: (String) -> Unit,
    onGeminiCustomModelEnabledChange: (Boolean) -> Unit,
    onGeminiCustomModelTextChange: (String) -> Unit,
    onToggleGeminiApiKeyVisibility: () -> Unit,
    onOpenAiBaseUrlChange: (String) -> Unit,
    onOpenAiModelChange: (String) -> Unit,
    onOpenAiApiKeyChange: (String) -> Unit,
    onOpenAiThinkingLevelChange: (ThinkingLevel) -> Unit,
    onToggleOpenAiApiKeyVisibility: () -> Unit,
    onFetchModels: () -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onDeleteClick: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    var geminiModelMenuExpanded by remember { mutableStateOf(false) }
    var openAiModelMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "AI provider",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Endpoints, models and thinking level",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .padding(padding)
        ) {
            if (uiState.isLoading) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Loading provider settings…")
                }
                return@Box
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SettingsHeroCard(uiState)

                ProviderSelectorCard(
                    uiState = uiState,
                    onSelectProvider = onSelectProvider
                )

                when (uiState.selectedProvider) {
                    ProviderKind.GEMINI -> {
                        GeminiApiKeyCard(
                            uiState = uiState,
                            clipboardManager = clipboardManager,
                            onApiKeyChange = onGeminiApiKeyChange,
                            onToggleVisibility = onToggleGeminiApiKeyVisibility
                        )
                        GeminiModelCard(
                            uiState = uiState,
                            menuExpanded = geminiModelMenuExpanded,
                            onMenuExpandedChange = { geminiModelMenuExpanded = it },
                            onModelChange = onGeminiModelChange,
                            onCustomModelEnabledChange = onGeminiCustomModelEnabledChange,
                            onCustomModelTextChange = onGeminiCustomModelTextChange
                        )
                    }

                    ProviderKind.OPENAI_COMPATIBLE -> {
                        OpenAiEndpointCard(
                            uiState = uiState,
                            clipboardManager = clipboardManager,
                            onBaseUrlChange = onOpenAiBaseUrlChange,
                            onApiKeyChange = onOpenAiApiKeyChange,
                            onToggleVisibility = onToggleOpenAiApiKeyVisibility
                        )
                        OpenAiModelCard(
                            uiState = uiState,
                            menuExpanded = openAiModelMenuExpanded,
                            onMenuExpandedChange = { openAiModelMenuExpanded = it },
                            onModelChange = onOpenAiModelChange,
                            onFetchModels = onFetchModels
                        )
                        OpenAiThinkingCard(
                            selected = uiState.openAiThinkingLevel,
                            onThinkingLevelChange = onOpenAiThinkingLevelChange
                        )
                    }
                }

                SettingsActionsCard(
                    uiState = uiState,
                    onTest = onTest,
                    onSave = onSave,
                    onDeleteClick = onDeleteClick
                )

                Spacer(modifier = Modifier.height(8.dp))
            }

            if (uiState.showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = onDismissDelete,
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    title = { Text("Delete ${providerDisplayName(uiState.selectedProvider)} configuration?") },
                    text = {
                        Text("This removes the saved settings and API key for this provider from this device.")
                    },
                    confirmButton = {
                        Button(
                            onClick = onConfirmDelete,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Delete")
                        }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = onDismissDelete) {
                            Text("Cancel")
                        }
                    }
                )
            }

            if (uiState.isSaving || uiState.isTesting || uiState.isFetchingModels) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsHeroCard(uiState: ProviderSettingsUiState) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                    )
                ),
                shape = RoundedCornerShape(28.dp)
            ),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Active provider",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = providerDisplayName(uiState.activeProvider),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AssistChip(
                    onClick = { },
                    label = { Text(if (uiState.isSelectedProviderConfigured) "Ready" else "Needs setup") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (uiState.isSelectedProviderConfigured) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null
                        )
                    }
                )
                AssistChip(
                    onClick = { },
                    label = {
                        Text(
                            text = uiState.connectionResult ?: "Not tested yet",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Science, contentDescription = null) }
                )
            }

            Text(
                text = "API keys are stored in the Android Keystore and stay hidden unless you reveal them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProviderSelectorCard(
    uiState: ProviderSettingsUiState,
    onSelectProvider: (ProviderKind) -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Outlined.Settings,
            title = "Provider",
            subtitle = "Pick the backend, then save it to make it active"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderKind.entries.forEach { kind ->
                FilterChip(
                    selected = uiState.selectedProvider == kind,
                    onClick = { onSelectProvider(kind) },
                    label = { Text(providerDisplayName(kind)) },
                    leadingIcon = {
                        if (uiState.activeProvider == kind) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Active provider")
                        }
                    }
                )
            }
        }

        Text(
            text = "The agent uses the active provider (the one you last saved) for planning and repair.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GeminiApiKeyCard(
    uiState: ProviderSettingsUiState,
    clipboardManager: ClipboardManager,
    onApiKeyChange: (String) -> Unit,
    onToggleVisibility: () -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Outlined.Lock,
            title = "Gemini API key",
            subtitle = "Kept locally on this device"
        )

        OutlinedTextField(
            value = uiState.geminiApiKey,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Gemini API key") },
            placeholder = { Text("Paste your API key") },
            singleLine = true,
            visualTransformation = if (uiState.geminiApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val clip = clipboardManager.getText()?.text.orEmpty()
                        if (clip.isNotBlank()) onApiKeyChange(clip)
                    }) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = "Paste")
                    }
                    IconButton(onClick = onToggleVisibility) {
                        Icon(
                            imageVector = if (uiState.geminiApiKeyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (uiState.geminiApiKeyVisible) "Hide API key" else "Show API key"
                        )
                    }
                }
            },
            shape = RoundedCornerShape(18.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeminiModelCard(
    uiState: ProviderSettingsUiState,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onModelChange: (String) -> Unit,
    onCustomModelEnabledChange: (Boolean) -> Unit,
    onCustomModelTextChange: (String) -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Outlined.Science,
            title = "Gemini model",
            subtitle = "Choose a preset or use a custom model id"
        )

        ExposedDropdownMenuBox(
            expanded = menuExpanded,
            onExpandedChange = { onMenuExpandedChange(!menuExpanded) }
        ) {
            OutlinedTextField(
                value = if (uiState.geminiCustomModelEnabled) uiState.geminiCustomModelText else uiState.geminiModelName,
                onValueChange = { },
                readOnly = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(),
                label = { Text("Gemini model") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuExpanded) },
                shape = RoundedCornerShape(18.dp)
            )

            ExposedDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { onMenuExpandedChange(false) }
            ) {
                PresetGeminiModels.forEach { model ->
                    DropdownMenuItem(
                        text = { Text(model) },
                        onClick = {
                            onMenuExpandedChange(false)
                            onCustomModelEnabledChange(false)
                            onModelChange(model)
                        }
                    )
                }

                DropdownMenuItem(
                    text = { Text("Use custom model…") },
                    onClick = {
                        onMenuExpandedChange(false)
                        onCustomModelEnabledChange(true)
                    }
                )
            }
        }

        AnimatedVisibility(visible = uiState.geminiCustomModelEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = uiState.geminiCustomModelText,
                    onValueChange = onCustomModelTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Custom Gemini model id") },
                    placeholder = { Text("e.g. gemini-3.5-pro-preview") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp)
                )
                Text(
                    text = "Great for preview models or private model ids.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OpenAiEndpointCard(
    uiState: ProviderSettingsUiState,
    clipboardManager: ClipboardManager,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onToggleVisibility: () -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Filled.Build,
            title = "Endpoint",
            subtitle = "Any server that speaks the OpenAI /chat/completions API"
        )

        OutlinedTextField(
            value = uiState.openAiBaseUrl,
            onValueChange = onBaseUrlChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            trailingIcon = {
                IconButton(onClick = {
                    val clip = clipboardManager.getText()?.text.orEmpty()
                    if (clip.isNotBlank()) onBaseUrlChange(clip)
                }) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = "Paste")
                }
            },
            shape = RoundedCornerShape(18.dp)
        )

        Text(
            text = OPENAI_BASE_URL_HINT,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "A trailing /v1 is added automatically when missing.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = uiState.openAiApiKey,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API key (optional)") },
            placeholder = { Text("sk-…") },
            singleLine = true,
            visualTransformation = if (uiState.openAiApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val clip = clipboardManager.getText()?.text.orEmpty()
                        if (clip.isNotBlank()) onApiKeyChange(clip)
                    }) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = "Paste")
                    }
                    IconButton(onClick = onToggleVisibility) {
                        Icon(
                            imageVector = if (uiState.openAiApiKeyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (uiState.openAiApiKeyVisible) "Hide API key" else "Show API key"
                        )
                    }
                }
            },
            shape = RoundedCornerShape(18.dp)
        )
        Text(
            text = "Leave blank for local servers that do not require a key.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun OpenAiModelCard(
    uiState: ProviderSettingsUiState,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onModelChange: (String) -> Unit,
    onFetchModels: () -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Outlined.Science,
            title = "Model",
            subtitle = "Type a model id, or fetch the list the endpoint advertises"
        )

        OutlinedTextField(
            value = uiState.openAiModelName,
            onValueChange = onModelChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model id") },
            placeholder = { Text("e.g. gpt-4o-mini, llama-3.1-70b, deepseek-r1") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            shape = RoundedCornerShape(18.dp)
        )

        OutlinedButton(
            onClick = onFetchModels,
            enabled = uiState.canFetchModels,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            if (uiState.isFetchingModels) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Fetching models…")
            } else {
                Text("Fetch models from endpoint")
            }
        }

        if (uiState.availableModels.isNotEmpty()) {
            Box {
                OutlinedButton(
                    onClick = { onMenuExpandedChange(true) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text("Choose from ${uiState.availableModels.size} discovered model(s)")
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) }
                ) {
                    uiState.availableModels.forEach { id ->
                        DropdownMenuItem(
                            text = { Text(id, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                onMenuExpandedChange(false)
                                onModelChange(id)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenAiThinkingCard(
    selected: ThinkingLevel,
    onThinkingLevelChange: (ThinkingLevel) -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Filled.Psychology,
            title = "Thinking level",
            subtitle = "How much reasoning budget the model may spend before answering"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ThinkingLevel.entries.forEach { level ->
                FilterChip(
                    selected = selected == level,
                    onClick = { onThinkingLevelChange(level) },
                    label = { Text(level.displayName) }
                )
            }
        }

        Text(
            text = "Sent to OpenAI-compatible endpoints as \"reasoning_effort\". Reasoning models " +
                "(o-series, gpt-5 family, DeepSeek-R1, …) honour it; other models ignore it. " +
                "\"Off\" omits the field completely.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = "Note: the Google Gemini client library pinned by this build does not expose a " +
                "thinking budget, so this setting only affects OpenAI-compatible endpoints.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsActionsCard(
    uiState: ProviderSettingsUiState,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onDeleteClick: () -> Unit
) {
    SettingsCard {
        SectionTitle(
            icon = Icons.Outlined.Bolt,
            title = "Actions",
            subtitle = "Validate, save, or remove this configuration"
        )

        uiState.connectionResult?.let { result ->
            val success = !result.contains("fail", ignoreCase = true) &&
                !result.contains("error", ignoreCase = true) &&
                !result.contains("could not", ignoreCase = true)
            StatusBanner(text = result, success = success)
        }

        Button(
            onClick = onTest,
            enabled = uiState.canTestSelected,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 14.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            if (uiState.isTesting) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Testing connection…")
            } else {
                Text("Test connection")
            }
        }

        Button(
            onClick = onSave,
            enabled = uiState.canSaveSelected,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 14.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors()
        ) {
            if (uiState.isSaving) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Saving…")
            } else {
                Icon(Icons.Outlined.Save, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save and make active")
            }
        }

        OutlinedButton(
            onClick = onDeleteClick,
            enabled = uiState.isSelectedProviderConfigured,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 14.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            Icon(Icons.Filled.DeleteOutline, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Delete this configuration")
        }
    }
}

@Composable
private fun SectionTitle(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusBanner(
    text: String,
    success: Boolean
) {
    val background = if (success) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer
    val foreground = if (success) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = background
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = foreground
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                color = foreground,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
