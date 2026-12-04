package com.example.serialsheets.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.serialsheets.data.SheetsRepository
import com.example.serialsheets.data.SheetsResult
import com.example.serialsheets.data.model.ScanRecord
import com.example.serialsheets.data.model.ScanStatus
import com.example.serialsheets.data.model.ScannedBarcode
import com.example.serialsheets.data.model.SheetConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SerialSheetsViewModel(
    private val repository: SheetsRepository
) : ViewModel() {

    private sealed interface PendingAction {
        data class CreateSpreadsheet(val title: String, val headers: List<String>) : PendingAction
        data class ConnectExistingSpreadsheet(val urlOrId: String) : PendingAction
        data class DeleteSpreadsheetFromDrive(val sheet: SheetConfig) : PendingAction
        data class AppendScan(val record: ScanRecord) : PendingAction
    }

    private val _uiState = MutableStateFlow(SerialSheetsUiState())
    val uiState: StateFlow<SerialSheetsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SerialSheetsEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SerialSheetsEvent> = _events.asSharedFlow()

    private var accessToken: String? = null
    private var pendingAction: PendingAction? = null
    private var hasAttemptedSilentAuth = false

    init {
        observePersistedData()
    }

    private fun observePersistedData() {
        viewModelScope.launch {
            combine(
                repository.sheetConfigFlow,
                repository.savedSheetsFlow,
                repository.recentScansFlow,
                repository.showNoteDialogFlow,
                repository.selectedColumnIndexFlow
            ) { sheetConfig, savedSheets, recentScans, showNoteDialog, selectedColumnIndex ->
                PersistedSnapshot(
                    sheetConfig = sheetConfig,
                    savedSheets = savedSheets,
                    recentScans = recentScans,
                    showNoteDialog = showNoteDialog,
                    selectedColumnIndex = selectedColumnIndex
                )
            }.collect { snapshot ->
                _uiState.update { current ->
                    val scans = if (current.isInitializing) snapshot.recentScans else current.recentScans
                    val headers = snapshot.sheetConfig?.headers.orEmpty()
                    val clampedIndex = if (headers.isEmpty()) {
                        0
                    } else {
                        snapshot.selectedColumnIndex.coerceIn(0, headers.lastIndex)
                    }
                    current.copy(
                        isInitializing = false,
                        sheetConfig = snapshot.sheetConfig,
                        savedSheets = snapshot.savedSheets,
                        recentScans = scans,
                        showNoteDialog = snapshot.showNoteDialog,
                        selectedColumnIndex = clampedIndex
                    )
                }

                // If a sheet was previously configured, attempt silent re-authorization once
                if (!hasAttemptedSilentAuth && snapshot.sheetConfig != null && accessToken == null) {
                    hasAttemptedSilentAuth = true
                    _events.tryEmit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = false))
                }
            }
        }
    }

    fun onAuthorizeClick() {
        _uiState.update { it.copy(isAuthorizing = true, errorMessage = null) }
        _events.tryEmit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = true))
    }

    fun onAuthSuccess(token: String) {
        accessToken = token
        _uiState.update {
            it.copy(
                isAuthorized = true,
                isAuthorizing = false,
                errorMessage = null
            )
        }

        val actionToResume = pendingAction
        pendingAction = null
        when (actionToResume) {
            is PendingAction.CreateSpreadsheet -> createSpreadsheetInternal(
                title = actionToResume.title,
                headers = actionToResume.headers,
                isRetryAfter401 = true
            )
            is PendingAction.ConnectExistingSpreadsheet -> connectExistingSpreadsheetInternal(
                urlOrId = actionToResume.urlOrId,
                isRetryAfter401 = true
            )
            is PendingAction.DeleteSpreadsheetFromDrive -> deleteSpreadsheetFromDriveInternal(
                sheet = actionToResume.sheet,
                isRetryAfter401 = true
            )
            is PendingAction.AppendScan -> appendScanInternal(
                record = actionToResume.record,
                isRetryAfter401 = true
            )
            null -> Unit
        }
    }

    fun onAuthFailure(message: String, wasSilent: Boolean = false) {
        val failedAction = pendingAction
        pendingAction = null

        _uiState.update { state ->
            val updatedScans = if (failedAction is PendingAction.AppendScan) {
                state.recentScans.map { item ->
                    if (item.id == failedAction.record.id) {
                        item.copy(status = ScanStatus.ERROR, errorMessage = message)
                    } else {
                        item
                    }
                }
            } else {
                state.recentScans
            }

            state.copy(
                isAuthorizing = false,
                isCreatingSheet = false,
                isConnectingSheet = false,
                isDeletingSheet = false,
                recentScans = updatedScans,
                errorMessage = if (wasSilent) state.errorMessage else message
            )
        }

        if (failedAction is PendingAction.AppendScan) {
            persistCurrentScans()
        }
    }

    fun onCustomSheetTitleChanged(value: String) {
        _uiState.update { it.copy(customSheetTitleInput = value, errorMessage = null) }
    }

    fun onCustomSheetHeadersChanged(value: String) {
        _uiState.update { it.copy(customSheetHeadersInput = value, errorMessage = null) }
    }

    fun onExistingSheetUrlChanged(value: String) {
        _uiState.update { it.copy(existingSheetUrlInput = value, errorMessage = null) }
    }

    fun onCreateSpreadsheetClick() {
        val state = _uiState.value
        if (state.isCreatingSheet || state.isConnectingSheet) return
        val title = state.customSheetTitleInput.trim().ifBlank { SheetsRepository.DEFAULT_SPREADSHEET_TITLE }
        val headers = SheetsRepository.parseHeaders(state.customSheetHeadersInput)
        createSpreadsheetInternal(title = title, headers = headers, isRetryAfter401 = false)
    }

    private fun createSpreadsheetInternal(
        title: String,
        headers: List<String>,
        isRetryAfter401: Boolean
    ) {
        val token = accessToken
        if (token.isNullOrBlank()) {
            pendingAction = PendingAction.CreateSpreadsheet(title, headers)
            _uiState.update { it.copy(isAuthorizing = true, errorMessage = null) }
            _events.tryEmit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = true))
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingSheet = true, errorMessage = null) }

            when (val result = repository.createCustomSpreadsheet(token, title, headers)) {
                is SheetsResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isCreatingSheet = false,
                            sheetConfig = result.data,
                            isSettingsOpen = false,
                            errorMessage = null
                        )
                    }
                    _events.emit(
                        SerialSheetsEvent.ShowSnackbar(
                            "Hoja \"${result.data.spreadsheetName}\" creada y conectada."
                        )
                    )
                }

                SheetsResult.Unauthorized -> {
                    if (!isRetryAfter401) {
                        handleTokenExpired(PendingAction.CreateSpreadsheet(title, headers))
                    } else {
                        _uiState.update {
                            it.copy(
                                isCreatingSheet = false,
                                isAuthorized = false,
                                errorMessage = "No se pudo renovar el token de acceso (HTTP 401). Vuelve a autorizar tu cuenta."
                            )
                        }
                    }
                }

                is SheetsResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCreatingSheet = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun onConnectExistingSpreadsheetClick() {
        val state = _uiState.value
        if (state.isConnectingSheet || state.isCreatingSheet) return
        val urlOrId = state.existingSheetUrlInput.trim()
        if (urlOrId.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Pega la URL o el ID de una hoja de Google Sheets.") }
            return
        }
        connectExistingSpreadsheetInternal(urlOrId = urlOrId, isRetryAfter401 = false)
    }

    private fun connectExistingSpreadsheetInternal(
        urlOrId: String,
        isRetryAfter401: Boolean
    ) {
        val token = accessToken
        if (token.isNullOrBlank()) {
            pendingAction = PendingAction.ConnectExistingSpreadsheet(urlOrId)
            _uiState.update { it.copy(isAuthorizing = true, errorMessage = null) }
            _events.tryEmit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = true))
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isConnectingSheet = true, errorMessage = null) }

            when (val result = repository.connectExistingSpreadsheet(token, urlOrId)) {
                is SheetsResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isConnectingSheet = false,
                            sheetConfig = result.data,
                            existingSheetUrlInput = "",
                            isSettingsOpen = false,
                            errorMessage = null
                        )
                    }
                    _events.emit(
                        SerialSheetsEvent.ShowSnackbar(
                            "Conectado a \"${result.data.spreadsheetName}\"."
                        )
                    )
                }

                SheetsResult.Unauthorized -> {
                    if (!isRetryAfter401) {
                        handleTokenExpired(PendingAction.ConnectExistingSpreadsheet(urlOrId))
                    } else {
                        _uiState.update {
                            it.copy(
                                isConnectingSheet = false,
                                isAuthorized = false,
                                errorMessage = "No se pudo renovar el token de acceso (HTTP 401). Vuelve a autorizar tu cuenta."
                            )
                        }
                    }
                }

                is SheetsResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isConnectingSheet = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun onSelectSavedSheet(config: SheetConfig) {
        viewModelScope.launch {
            repository.selectSavedSheet(config)
            _uiState.update {
                it.copy(
                    sheetConfig = config,
                    isSettingsOpen = false,
                    errorMessage = null
                )
            }
            _events.emit(
                SerialSheetsEvent.ShowSnackbar("Hoja activa: \"${config.spreadsheetName}\".")
            )
        }
    }

    fun onRequestDeleteSheet(sheet: SheetConfig) {
        _uiState.update { it.copy(sheetPendingDeletion = sheet, errorMessage = null) }
    }

    fun onDismissDeleteSheetDialog() {
        if (_uiState.value.isDeletingSheet) return
        _uiState.update { it.copy(sheetPendingDeletion = null) }
    }

    fun onConfirmRemoveSheetLocally() {
        val sheet = _uiState.value.sheetPendingDeletion ?: return
        viewModelScope.launch {
            repository.removeSheetLocally(sheet.spreadsheetId)
            _uiState.update {
                it.copy(
                    sheetPendingDeletion = null,
                    errorMessage = null
                )
            }
            _events.emit(
                SerialSheetsEvent.ShowSnackbar("Hoja \"${sheet.spreadsheetName}\" quitada de la app.")
            )
        }
    }

    fun onConfirmDeleteSheetFromDrive() {
        val sheet = _uiState.value.sheetPendingDeletion ?: return
        if (_uiState.value.isDeletingSheet) return
        deleteSpreadsheetFromDriveInternal(sheet = sheet, isRetryAfter401 = false)
    }

    private fun deleteSpreadsheetFromDriveInternal(
        sheet: SheetConfig,
        isRetryAfter401: Boolean
    ) {
        val token = accessToken
        if (token.isNullOrBlank()) {
            pendingAction = PendingAction.DeleteSpreadsheetFromDrive(sheet)
            _uiState.update { it.copy(isAuthorizing = true, errorMessage = null) }
            _events.tryEmit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = true))
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingSheet = true, errorMessage = null) }

            when (val result = repository.deleteSheetFromDriveAndApp(token, sheet.spreadsheetId)) {
                is SheetsResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isDeletingSheet = false,
                            sheetPendingDeletion = null,
                            errorMessage = null
                        )
                    }
                    _events.emit(
                        SerialSheetsEvent.ShowSnackbar(
                            "Hoja \"${sheet.spreadsheetName}\" movida a la papelera de Drive y eliminada."
                        )
                    )
                }

                SheetsResult.Unauthorized -> {
                    if (!isRetryAfter401) {
                        handleTokenExpired(PendingAction.DeleteSpreadsheetFromDrive(sheet))
                    } else {
                        _uiState.update {
                            it.copy(
                                isDeletingSheet = false,
                                sheetPendingDeletion = null,
                                isAuthorized = false,
                                errorMessage = "No se pudo renovar el token de acceso (HTTP 401). Vuelve a autorizar tu cuenta."
                            )
                        }
                    }
                }

                is SheetsResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isDeletingSheet = false,
                            sheetPendingDeletion = null,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun onOpenSettings() {
        _uiState.update { it.copy(isSettingsOpen = true, errorMessage = null) }
    }

    fun onCloseSettings() {
        _uiState.update { it.copy(isSettingsOpen = false, errorMessage = null) }
    }

    fun onToggleShowNoteDialog(enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(showNoteDialog = enabled) }
            repository.setShowNoteDialog(enabled)
        }
    }

    fun onSelectColumnIndex(index: Int) {
        val headers = _uiState.value.sheetConfig?.headers.orEmpty()
        val clamped = if (headers.isEmpty()) 0 else index.coerceIn(0, headers.lastIndex)
        _uiState.update { it.copy(selectedColumnIndex = clamped) }
        viewModelScope.launch {
            repository.setSelectedColumnIndex(clamped)
        }
    }

    fun onScanFabClick() {
        _events.tryEmit(SerialSheetsEvent.LaunchBarcodeScanner)
    }

    fun onBarcodeScanned(barcode: ScannedBarcode) {
        if (_uiState.value.showNoteDialog) {
            _uiState.update {
                it.copy(
                    pendingBarcode = barcode,
                    noteInput = "",
                    errorMessage = null
                )
            }
        } else {
            // Fast scan mode: save only the code directly without showing the popup
            saveAndAppendScan(code = barcode.rawValue, note = "")
        }
    }

    fun onScanError(message: String) {
        _events.tryEmit(SerialSheetsEvent.ShowSnackbar(message))
    }

    fun onNoteInputChanged(value: String) {
        _uiState.update { it.copy(noteInput = value) }
    }

    fun onDismissScanDialog() {
        _uiState.update { it.copy(pendingBarcode = null, noteInput = "") }
    }

    fun onConfirmSaveScan() {
        val barcode = _uiState.value.pendingBarcode ?: return
        val note = _uiState.value.noteInput.trim()

        _uiState.update { it.copy(pendingBarcode = null, noteInput = "") }
        saveAndAppendScan(code = barcode.rawValue, note = note)
    }

    private fun saveAndAppendScan(code: String, note: String) {
        val currentState = _uiState.value
        val record = ScanRecord(
            code = code,
            note = note,
            targetColumnIndex = currentState.effectiveColumnIndex,
            targetColumnLabel = currentState.selectedColumnLabel,
            status = ScanStatus.SAVING
        )

        _uiState.update { state ->
            state.copy(recentScans = listOf(record) + state.recentScans)
        }
        persistCurrentScans()

        appendScanInternal(record = record, isRetryAfter401 = false)
    }

    fun onRetryScan(record: ScanRecord) {
        val retryingRecord = record.copy(status = ScanStatus.SAVING, errorMessage = null)
        updateScanRecord(retryingRecord)
        appendScanInternal(record = retryingRecord, isRetryAfter401 = false)
    }

    private fun appendScanInternal(record: ScanRecord, isRetryAfter401: Boolean) {
        val sheetId = _uiState.value.sheetConfig?.spreadsheetId
        if (sheetId.isNullOrBlank()) {
            updateScanRecord(
                record.copy(
                    status = ScanStatus.ERROR,
                    errorMessage = "No hay ninguna hoja de cálculo configurada."
                )
            )
            return
        }

        val token = accessToken
        if (token.isNullOrBlank()) {
            pendingAction = PendingAction.AppendScan(record)
            _uiState.update { it.copy(isAuthorizing = true) }
            _events.tryEmit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = true))
            return
        }

        viewModelScope.launch {
            when (val result = repository.appendScanRow(token, sheetId, record)) {
                is SheetsResult.Success -> {
                    updateScanRecord(record.copy(status = ScanStatus.SAVED, errorMessage = null))
                    val updatedCell = result.data.updatedRange?.substringAfter('!')
                    val targetSuffix = when {
                        !updatedCell.isNullOrBlank() && !record.targetColumnLabel.isNullOrBlank() ->
                            " en $updatedCell (${record.targetColumnLabel})"
                        !updatedCell.isNullOrBlank() -> " en $updatedCell"
                        !record.targetColumnLabel.isNullOrBlank() -> " en ${record.targetColumnLabel}"
                        else -> ""
                    }
                    _events.emit(
                        SerialSheetsEvent.ShowSnackbar("Código guardado$targetSuffix.")
                    )
                }

                SheetsResult.Unauthorized -> {
                    if (!isRetryAfter401) {
                        handleTokenExpired(PendingAction.AppendScan(record))
                    } else {
                        val msg = "Token expirado (HTTP 401). Autoriza nuevamente para reintentar."
                        updateScanRecord(record.copy(status = ScanStatus.ERROR, errorMessage = msg))
                        _uiState.update { it.copy(isAuthorized = false) }
                        _events.emit(SerialSheetsEvent.ShowSnackbar(msg))
                    }
                }

                is SheetsResult.Error -> {
                    updateScanRecord(
                        record.copy(status = ScanStatus.ERROR, errorMessage = result.message)
                    )
                    _events.emit(SerialSheetsEvent.ShowSnackbar(result.message))
                }
            }
        }
    }

    private suspend fun handleTokenExpired(action: PendingAction) {
        accessToken = null
        pendingAction = action
        _uiState.update {
            it.copy(
                isAuthorizing = true,
                isCreatingSheet = false,
                isConnectingSheet = false,
                isDeletingSheet = false
            )
        }
        _events.emit(
            SerialSheetsEvent.ShowSnackbar("Sesión de Google caducada. Renovando autorización...")
        )
        _events.emit(SerialSheetsEvent.RequestGoogleAuth(allowResolution = true))
    }

    fun onClearHistoryClick() {
        viewModelScope.launch {
            _uiState.update { it.copy(recentScans = emptyList()) }
            repository.clearRecentScans()
            _events.emit(SerialSheetsEvent.ShowSnackbar("Historial local limpiado."))
        }
    }

    fun onDisconnectSheetClick() {
        viewModelScope.launch {
            repository.clearSheetConfig()
            _uiState.update {
                it.copy(
                    sheetConfig = null,
                    isSettingsOpen = false,
                    errorMessage = null
                )
            }
            _events.emit(
                SerialSheetsEvent.ShowSnackbar("Hoja desconectada. Configura o crea una nueva hoja.")
            )
        }
    }

    fun onDismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun updateScanRecord(updated: ScanRecord) {
        _uiState.update { state ->
            state.copy(
                recentScans = state.recentScans.map { item ->
                    if (item.id == updated.id) updated else item
                }
            )
        }
        persistCurrentScans()
    }

    private fun persistCurrentScans() {
        val snapshot = _uiState.value.recentScans
        viewModelScope.launch {
            repository.saveRecentScans(snapshot)
        }
    }

    private data class PersistedSnapshot(
        val sheetConfig: SheetConfig?,
        val savedSheets: List<SheetConfig>,
        val recentScans: List<ScanRecord>,
        val showNoteDialog: Boolean,
        val selectedColumnIndex: Int
    )

    companion object {
        fun factory(repository: SheetsRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SerialSheetsViewModel(repository) as T
                }
            }
    }
}
