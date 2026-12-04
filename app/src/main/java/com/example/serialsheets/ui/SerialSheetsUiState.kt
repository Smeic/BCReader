package com.example.serialsheets.ui

import com.example.serialsheets.data.SheetsRepository
import com.example.serialsheets.data.model.ScanRecord
import com.example.serialsheets.data.model.ScannedBarcode
import com.example.serialsheets.data.model.SheetConfig

data class SerialSheetsUiState(
    val isInitializing: Boolean = true,
    val isAuthorized: Boolean = false,
    val isAuthorizing: Boolean = false,
    val isCreatingSheet: Boolean = false,
    val isConnectingSheet: Boolean = false,
    val isDeletingSheet: Boolean = false,
    val sheetConfig: SheetConfig? = null,
    val savedSheets: List<SheetConfig> = emptyList(),
    val sheetPendingDeletion: SheetConfig? = null,
    val recentScans: List<ScanRecord> = emptyList(),
    val showNoteDialog: Boolean = true,
    val selectedColumnIndex: Int = 0,
    val isSettingsOpen: Boolean = false,
    val customSheetTitleInput: String = DEFAULT_TITLE_INPUT,
    val customSheetHeadersInput: String = DEFAULT_HEADERS_INPUT,
    val existingSheetUrlInput: String = "",
    val pendingBarcode: ScannedBarcode? = null,
    val noteInput: String = "",
    val errorMessage: String? = null
) {
    /**
     * Show the Scanner screen once Google OAuth is authorized AND a spreadsheet is configured.
     */
    val isReadyToScan: Boolean
        get() = isAuthorized && sheetConfig != null

    val hasCustomHeaders: Boolean
        get() = !sheetConfig?.headers.isNullOrEmpty()

    val effectiveColumnIndex: Int
        get() {
            val headers = sheetConfig?.headers.orEmpty()
            return if (headers.isEmpty()) 0 else selectedColumnIndex.coerceIn(0, headers.lastIndex)
        }

    val selectedColumnLabel: String?
        get() {
            val headers = sheetConfig?.headers.orEmpty()
            if (headers.isEmpty()) return null
            val idx = effectiveColumnIndex
            return "${SheetsRepository.columnIndexToLetter(idx)} · ${headers[idx]}"
        }

    val parsedCustomHeaders: List<String>
        get() = SheetsRepository.parseHeaders(customSheetHeadersInput)

    /**
     * Uses the column immediately after the selected scan column as the optional note label when present.
     */
    val noteFieldLabel: String
        get() = sheetConfig?.headers?.getOrNull(effectiveColumnIndex + 1)?.takeIf { it.isNotBlank() }
            ?: "Nota"

    companion object {
        const val DEFAULT_TITLE_INPUT = "Inventario"
        const val DEFAULT_HEADERS_INPUT = "SN, Nombre Inventario"
    }
}

sealed interface SerialSheetsEvent {
    data class RequestGoogleAuth(val allowResolution: Boolean) : SerialSheetsEvent
    data object LaunchBarcodeScanner : SerialSheetsEvent
    data class ShowSnackbar(val message: String) : SerialSheetsEvent
}
