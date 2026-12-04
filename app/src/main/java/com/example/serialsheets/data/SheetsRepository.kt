package com.example.serialsheets.data

import com.example.serialsheets.data.local.PreferencesStorage
import com.example.serialsheets.data.model.CellData
import com.example.serialsheets.data.model.CellFormat
import com.example.serialsheets.data.model.CreateSpreadsheetRequest
import com.example.serialsheets.data.model.ExtendedValue
import com.example.serialsheets.data.model.GridData
import com.example.serialsheets.data.model.GridProperties
import com.example.serialsheets.data.model.RowData
import com.example.serialsheets.data.model.ScanRecord
import com.example.serialsheets.data.model.SheetConfig
import com.example.serialsheets.data.model.SheetProperties
import com.example.serialsheets.data.model.SheetRequest
import com.example.serialsheets.data.model.SpreadsheetProperties
import com.example.serialsheets.data.model.TextFormat
import com.example.serialsheets.data.model.TrashFileRequest
import com.example.serialsheets.data.model.UpdateValuesResponse
import com.example.serialsheets.data.model.ValueRangeRequest
import com.example.serialsheets.data.remote.GoogleSheetsApi
import kotlinx.coroutines.flow.Flow
import retrofit2.HttpException
import java.io.IOException

sealed interface SheetsResult<out T> {
    data class Success<T>(val data: T) : SheetsResult<T>
    data object Unauthorized : SheetsResult<Nothing>
    data class Error(val message: String, val isNetworkError: Boolean = false) : SheetsResult<Nothing>
}

class SheetsRepository(
    private val api: GoogleSheetsApi,
    private val preferences: PreferencesStorage
) {

    val sheetConfigFlow: Flow<SheetConfig?> = preferences.sheetConfigFlow
    val savedSheetsFlow: Flow<List<SheetConfig>> = preferences.savedSheetsFlow
    val recentScansFlow: Flow<List<ScanRecord>> = preferences.recentScansFlow
    val showNoteDialogFlow: Flow<Boolean> = preferences.showNoteDialogFlow
    val selectedColumnIndexFlow: Flow<Int> = preferences.selectedColumnIndexFlow

    suspend fun createCustomSpreadsheet(
        accessToken: String,
        title: String = DEFAULT_SPREADSHEET_TITLE,
        headers: List<String> = SheetConfig.DEFAULT_HEADERS
    ): SheetsResult<SheetConfig> {
        val cleanTitle = title.trim().ifBlank { DEFAULT_SPREADSHEET_TITLE }
        val cleanHeaders = headers.map { it.trim() }.filter { it.isNotEmpty() }

        val gridDataList = if (cleanHeaders.isNotEmpty()) {
            val headerCells = cleanHeaders.map { columnTitle ->
                CellData(
                    userEnteredValue = ExtendedValue(stringValue = columnTitle),
                    userEnteredFormat = CellFormat(
                        textFormat = TextFormat(bold = true)
                    )
                )
            }
            listOf(
                GridData(
                    startRow = 0,
                    startColumn = 0,
                    rowData = listOf(RowData(values = headerCells))
                )
            )
        } else {
            emptyList()
        }

        val request = CreateSpreadsheetRequest(
            properties = SpreadsheetProperties(title = cleanTitle),
            sheets = listOf(
                SheetRequest(
                    properties = SheetProperties(
                        title = DEFAULT_TAB_NAME,
                        gridProperties = if (cleanHeaders.isNotEmpty()) {
                            GridProperties(frozenRowCount = 1)
                        } else {
                            null
                        }
                    ),
                    data = gridDataList
                )
            )
        )

        return executeApiCall {
            val response = api.createSpreadsheet(
                authorization = "Bearer $accessToken",
                request = request
            )
            val config = SheetConfig(
                spreadsheetId = response.spreadsheetId,
                spreadsheetName = response.properties?.title ?: cleanTitle,
                spreadsheetUrl = response.spreadsheetUrl,
                headers = cleanHeaders
            )
            preferences.saveSheetConfig(config)
            config
        }
    }

    suspend fun connectExistingSpreadsheet(
        accessToken: String,
        urlOrId: String
    ): SheetsResult<SheetConfig> {
        val spreadsheetId = extractSpreadsheetId(urlOrId)
            ?: return SheetsResult.Error(
                "No se reconoció un enlace o ID válido de Google Sheets."
            )

        return executeApiCall(isConnectExisting = true) {
            val authHeader = "Bearer $accessToken"
            val metadata = api.getSpreadsheet(
                authorization = authHeader,
                spreadsheetId = spreadsheetId
            )
            val headerRow = runCatching {
                api.getValues(
                    authorization = authHeader,
                    spreadsheetId = spreadsheetId,
                    range = "1:1"
                ).values?.firstOrNull().orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
            }.getOrDefault(emptyList())

            val config = SheetConfig(
                spreadsheetId = metadata.spreadsheetId,
                spreadsheetName = metadata.properties?.title ?: DEFAULT_SPREADSHEET_TITLE,
                spreadsheetUrl = metadata.spreadsheetUrl,
                headers = headerRow
            )
            preferences.saveSheetConfig(config)
            config
        }
    }

    suspend fun selectSavedSheet(config: SheetConfig) {
        preferences.saveSheetConfig(config)
    }

    suspend fun removeSheetLocally(spreadsheetId: String) {
        preferences.removeSavedSheet(spreadsheetId)
    }

    suspend fun deleteSheetFromDriveAndApp(
        accessToken: String,
        spreadsheetId: String
    ): SheetsResult<Unit> {
        return try {
            val response = api.trashDriveFile(
                authorization = "Bearer $accessToken",
                fileId = spreadsheetId,
                body = TrashFileRequest(trashed = true)
            )
            when {
                response.isSuccessful || response.code() == 404 -> {
                    preferences.removeSavedSheet(spreadsheetId)
                    SheetsResult.Success(Unit)
                }
                response.code() == 401 -> SheetsResult.Unauthorized
                response.code() == 403 -> SheetsResult.Error(
                    "No se pudo borrar en Google Drive (HTTP 403). Asegúrate de habilitar \"Google Drive API\" en tu proyecto de Google Cloud Console, o elige \"Solo quitar de la app\"."
                )
                else -> SheetsResult.Error(
                    "Error al borrar en Google Drive (HTTP ${response.code()})."
                )
            }
        } catch (e: IOException) {
            SheetsResult.Error(
                message = "Sin conexión o error de red al borrar la hoja en Google Drive.",
                isNetworkError = true
            )
        } catch (e: Exception) {
            SheetsResult.Error(
                message = e.localizedMessage ?: "Error inesperado al borrar la hoja en Google Drive."
            )
        }
    }

    /**
     * Writes ONLY the scanned code (and optional note if provided) directly into the next empty row
     * of the selected column (e.g. B2, C2, ...).
     *
     * Uses GET on the single column + PUT on the exact cell coordinate instead of :append,
     * because Sheets :append expands adjacent header columns leftward into Column A.
     * Never writes timestamp or barcode format to the spreadsheet.
     */
    suspend fun appendScanRow(
        accessToken: String,
        spreadsheetId: String,
        scan: ScanRecord
    ): SheetsResult<UpdateValuesResponse> {
        val columnIndex = scan.targetColumnIndex.coerceAtLeast(0)
        val startCol = columnIndexToLetter(columnIndex)
        val hasNote = scan.note.isNotBlank()

        val rowValues = if (hasNote) {
            listOf(scan.code, scan.note)
        } else {
            listOf(scan.code)
        }

        val body = ValueRangeRequest(
            majorDimension = "ROWS",
            values = listOf(rowValues)
        )

        return executeApiCall {
            val authHeader = "Bearer $accessToken"
            val existingColumn = api.getValues(
                authorization = authHeader,
                spreadsheetId = spreadsheetId,
                range = "$startCol:$startCol"
            )
            val rows = existingColumn.values.orEmpty()
            val lastNonEmptyRow = rows.indexOfLast { row ->
                row.any { cell -> cell.isNotBlank() }
            } + 1
            val nextRow = lastNonEmptyRow + 1

            val targetRange = if (hasNote) {
                val endCol = columnIndexToLetter(columnIndex + 1)
                "$startCol$nextRow:$endCol$nextRow"
            } else {
                "$startCol$nextRow"
            }

            api.updateValues(
                authorization = authHeader,
                spreadsheetId = spreadsheetId,
                range = targetRange,
                body = body
            )
        }
    }

    suspend fun setShowNoteDialog(enabled: Boolean) {
        preferences.setShowNoteDialog(enabled)
    }

    suspend fun setSelectedColumnIndex(index: Int) {
        preferences.setSelectedColumnIndex(index)
    }

    suspend fun saveRecentScans(scans: List<ScanRecord>) {
        preferences.saveRecentScans(scans)
    }

    suspend fun clearRecentScans() {
        preferences.clearRecentScans()
    }

    suspend fun clearSheetConfig() {
        preferences.clearSheetConfig()
    }

    private suspend fun <T> executeApiCall(
        isConnectExisting: Boolean = false,
        block: suspend () -> T
    ): SheetsResult<T> {
        return try {
            SheetsResult.Success(block())
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> SheetsResult.Unauthorized
                403 -> SheetsResult.Error(
                    if (isConnectExisting) {
                        "Sin permiso sobre esa hoja (HTTP 403). Con el permiso seguro drive.file, Google solo permite acceder a hojas creadas desde SerialSheets. Crea tu hoja personalizada directamente desde aquí."
                    } else {
                        "Acceso denegado (HTTP 403). Verifica que Google Sheets API esté habilitada en Google Cloud Console y que tu cuenta esté autorizada."
                    }
                )
                404 -> SheetsResult.Error(
                    if (isConnectExisting) {
                        "No se encontró esa hoja o no fue creada por SerialSheets (HTTP 404). Con el permiso seguro drive.file, crea tu hoja personalizada desde la app."
                    } else {
                        "No se encontró la hoja de cálculo (HTTP 404). Es posible que haya sido eliminada en Google Drive."
                    }
                )
                429 -> SheetsResult.Error(
                    "Demasiadas peticiones a Google Sheets (HTTP 429). Espera unos segundos e inténtalo de nuevo."
                )
                else -> SheetsResult.Error(
                    "Error del servidor de Google Sheets (HTTP ${e.code()})."
                )
            }
        } catch (e: IOException) {
            SheetsResult.Error(
                message = "Sin conexión o error de red. Revisa tu conexión a internet e inténtalo de nuevo.",
                isNetworkError = true
            )
        } catch (e: Exception) {
            SheetsResult.Error(
                message = e.localizedMessage ?: "Error inesperado al comunicarse con Google Sheets."
            )
        }
    }

    companion object {
        const val DEFAULT_SPREADSHEET_TITLE = "Mis Escaneos"
        const val DEFAULT_TAB_NAME = "Escaneos"
        const val APPEND_RANGE = "A:Z"

        private val SPREADSHEET_URL_REGEX = Regex("/spreadsheets/d/([a-zA-Z0-9-_]+)")
        private val RAW_ID_REGEX = Regex("^[a-zA-Z0-9-_]{20,}$")

        fun extractSpreadsheetId(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            val urlMatch = SPREADSHEET_URL_REGEX.find(trimmed)
            if (urlMatch != null) {
                return urlMatch.groupValues[1]
            }
            return if (RAW_ID_REGEX.matches(trimmed)) trimmed else null
        }

        fun parseHeaders(rawHeaders: String): List<String> =
            rawHeaders.split(",", ";", "\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        fun columnIndexToLetter(index: Int): String {
            var n = index.coerceAtLeast(0)
            val sb = StringBuilder()
            do {
                sb.append(('A' + (n % 26)))
                n = (n / 26) - 1
            } while (n >= 0)
            return sb.reverse().toString()
        }
    }
}
