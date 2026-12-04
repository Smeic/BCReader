package com.example.serialsheets

import com.example.serialsheets.data.SheetsRepository
import com.example.serialsheets.data.SheetsResult
import com.example.serialsheets.data.local.PreferencesStorage
import com.example.serialsheets.data.model.AppendValuesResponse
import com.example.serialsheets.data.model.CreateSpreadsheetRequest
import com.example.serialsheets.data.model.ScanRecord
import com.example.serialsheets.data.model.ScanStatus
import com.example.serialsheets.data.model.ScannedBarcode
import com.example.serialsheets.data.model.SheetConfig
import com.example.serialsheets.data.model.SpreadsheetProperties
import com.example.serialsheets.data.model.SpreadsheetResponse
import com.example.serialsheets.data.model.TrashFileRequest
import com.example.serialsheets.data.model.UpdateValuesResponse
import com.example.serialsheets.data.model.ValueRangeRequest
import com.example.serialsheets.data.model.ValueRangeResponse
import com.example.serialsheets.data.remote.GoogleSheetsApi
import com.example.serialsheets.ui.SerialSheetsEvent
import com.example.serialsheets.ui.SerialSheetsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class SerialSheetsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun createCustomSpreadsheet_persistsCustomTitleAndHeaders() = runTest {
        val fakeApi = FakeGoogleSheetsApi()
        val fakePrefs = FakePreferencesStorage()
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")
        viewModel.onCustomSheetTitleChanged("Inventario Almacén")
        viewModel.onCustomSheetHeadersChanged("SN, Nombre Inventario")
        viewModel.onCreateSpreadsheetClick()
        advanceUntilIdle()

        val request = fakeApi.lastCreateRequest
        assertNotNull(request)
        assertEquals("Inventario Almacén", request?.properties?.title)
        val headers = request?.sheets?.first()?.data?.first()?.rowData?.first()?.values
            ?.map { it.userEnteredValue.stringValue }
        assertEquals(listOf("SN", "Nombre Inventario"), headers)

        assertEquals("sheet-123", viewModel.uiState.value.sheetConfig?.spreadsheetId)
        assertEquals(listOf("SN", "Nombre Inventario"), viewModel.uiState.value.sheetConfig?.headers)
        assertTrue(viewModel.uiState.value.hasCustomHeaders)
        assertEquals("A · SN", viewModel.uiState.value.selectedColumnLabel)
        assertEquals("Nombre Inventario", viewModel.uiState.value.noteFieldLabel)
        assertTrue(viewModel.uiState.value.isReadyToScan)
    }

    @Test
    fun selectTargetColumn_writesExactCellInColumnBAndColumnC() = runTest {
        val fakeApi = FakeGoogleSheetsApi(
            columnData = mutableMapOf(
                "A:A" to mutableListOf(listOf("SN"), listOf("SN-001"), listOf("SN-002")),
                "B:B" to mutableListOf(listOf("Nombre Inventario")),
                "C:C" to mutableListOf(listOf("Ubicación"), listOf("Despacho 1"))
            )
        )
        val fakePrefs = FakePreferencesStorage(
            initialConfig = SheetConfig(
                spreadsheetId = "sheet-123",
                spreadsheetName = "Inventario",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-123",
                headers = listOf("SN", "Nombre Inventario", "Ubicación")
            ),
            initialShowNoteDialog = false
        )
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")

        // Select Column B -> must write to B2 (next empty cell in B, independent of A's 3 rows)
        viewModel.onSelectColumnIndex(1)
        advanceUntilIdle()
        assertEquals("B · Nombre Inventario", viewModel.uiState.value.selectedColumnLabel)

        viewModel.onBarcodeScanned(ScannedBarcode("INV-0042", "CODE_128"))
        advanceUntilIdle()

        assertEquals("B2", fakeApi.lastUpdateRange)
        assertEquals(listOf(listOf("INV-0042")), fakeApi.lastUpdateRequest?.values)
        assertEquals(ScanStatus.SAVED, viewModel.uiState.value.recentScans.first().status)

        // Second scan in Column B -> must write to B3
        viewModel.onBarcodeScanned(ScannedBarcode("INV-0043", "CODE_128"))
        advanceUntilIdle()
        assertEquals("B3", fakeApi.lastUpdateRange)
        assertEquals(listOf(listOf("INV-0043")), fakeApi.lastUpdateRequest?.values)

        // Switch to Column C -> already has 2 rows (C1, C2), so next must be C3
        viewModel.onSelectColumnIndex(2)
        advanceUntilIdle()
        viewModel.onBarcodeScanned(ScannedBarcode("SALA-2", "QR_CODE"))
        advanceUntilIdle()
        assertEquals("C3", fakeApi.lastUpdateRange)
        assertEquals(listOf(listOf("SALA-2")), fakeApi.lastUpdateRequest?.values)
    }

    @Test
    fun sheetWithoutHeaders_hidesColumnSelectorAndWritesColumnA() = runTest {
        val fakeApi = FakeGoogleSheetsApi()
        val fakePrefs = FakePreferencesStorage(
            initialConfig = SheetConfig(
                spreadsheetId = "sheet-no-headers",
                spreadsheetName = "Sin Cabeceras",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-no-headers",
                headers = emptyList()
            ),
            initialShowNoteDialog = false
        )
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")

        assertFalse(viewModel.uiState.value.hasCustomHeaders)
        assertNull(viewModel.uiState.value.selectedColumnLabel)

        viewModel.onBarcodeScanned(ScannedBarcode("ABC-123", "QR_CODE"))
        advanceUntilIdle()

        assertEquals("A1", fakeApi.lastUpdateRange)
        assertEquals(listOf(listOf("ABC-123")), fakeApi.lastUpdateRequest?.values)
    }

    @Test
    fun columnIndexToLetter_convertsCorrectly() {
        assertEquals("A", SheetsRepository.columnIndexToLetter(0))
        assertEquals("B", SheetsRepository.columnIndexToLetter(1))
        assertEquals("Z", SheetsRepository.columnIndexToLetter(25))
        assertEquals("AA", SheetsRepository.columnIndexToLetter(26))
    }

    @Test
    fun connectExistingSpreadsheet_extractsIdFromUrlAndReadsHeaders() = runTest {
        val fakeApi = FakeGoogleSheetsApi(
            existingHeaders = listOf("SN", "Nombre Inventario")
        )
        val fakePrefs = FakePreferencesStorage()
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")
        viewModel.onExistingSheetUrlChanged(
            "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz1234567890/edit#gid=0"
        )
        viewModel.onConnectExistingSpreadsheetClick()
        advanceUntilIdle()

        assertEquals("1AbCdEfGhIjKlMnOpQrStUvWxYz1234567890", viewModel.uiState.value.sheetConfig?.spreadsheetId)
        assertEquals(listOf("SN", "Nombre Inventario"), viewModel.uiState.value.sheetConfig?.headers)
    }

    @Test
    fun scanWithNoteDialogDisabled_savesOnlyCodeDirectlyWithoutPopup() = runTest {
        val fakeApi = FakeGoogleSheetsApi(
            columnData = mutableMapOf("A:A" to mutableListOf(listOf("SN")))
        )
        val fakePrefs = FakePreferencesStorage(
            initialConfig = SheetConfig(
                spreadsheetId = "sheet-123",
                spreadsheetName = "Inventario",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-123",
                headers = listOf("SN", "Nombre Inventario")
            ),
            initialShowNoteDialog = false
        )
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")
        viewModel.onBarcodeScanned(ScannedBarcode("SN-99887766", "CODE_128"))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingBarcode)
        assertEquals("A2", fakeApi.lastUpdateRange)
        assertEquals(listOf(listOf("SN-99887766")), fakeApi.lastUpdateRequest?.values)
        assertEquals(ScanStatus.SAVED, viewModel.uiState.value.recentScans.first().status)
    }

    @Test
    fun appendScan_onHttp401_triggersReAuthAndRetriesWithCodeAndOptionalNoteOnly() = runTest {
        val fakeApi = FakeGoogleSheetsApi(
            failFirstWriteWith401 = true,
            columnData = mutableMapOf("A:A" to mutableListOf(listOf("SN")))
        )
        val fakePrefs = FakePreferencesStorage(
            initialConfig = SheetConfig(
                spreadsheetId = "sheet-123",
                spreadsheetName = "Inventario",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-123",
                headers = listOf("SN", "Nombre Inventario")
            ),
            initialShowNoteDialog = true
        )
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        val emittedEvents = mutableListOf<SerialSheetsEvent>()
        val collectJob = launch {
            viewModel.events.collect { emittedEvents.add(it) }
        }

        advanceUntilIdle()
        viewModel.onAuthSuccess("expired-token")
        viewModel.onBarcodeScanned(ScannedBarcode("SN-DELL-001", "CODE_128"))
        viewModel.onNoteInputChanged("Monitor Dell")
        viewModel.onConfirmSaveScan()
        advanceUntilIdle()

        assertTrue(emittedEvents.any { it == SerialSheetsEvent.RequestGoogleAuth(allowResolution = true) })

        viewModel.onAuthSuccess("fresh-token")
        advanceUntilIdle()

        val savedScan = viewModel.uiState.value.recentScans.first()
        assertEquals(ScanStatus.SAVED, savedScan.status)
        assertEquals("A2:B2", fakeApi.lastUpdateRange)
        assertEquals(
            listOf("SN-DELL-001", "Monitor Dell"),
            fakeApi.lastUpdateRequest?.values?.first()
        )
        assertEquals("Bearer fresh-token", fakeApi.lastUpdateAuthHeader)

        collectJob.cancel()
    }

    @Test
    fun deleteSheetLocally_switchesToRemainingSheetOrClearsActive() = runTest {
        val sheet1 = SheetConfig(
            spreadsheetId = "sheet-1",
            spreadsheetName = "Hoja 1",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-1",
            headers = listOf("SN")
        )
        val sheet2 = SheetConfig(
            spreadsheetId = "sheet-2",
            spreadsheetName = "Hoja 2",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-2",
            headers = listOf("SN", "Nombre Inventario")
        )
        val fakeApi = FakeGoogleSheetsApi()
        val fakePrefs = FakePreferencesStorage(
            initialConfig = sheet1,
            initialSavedSheets = listOf(sheet1, sheet2)
        )
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")

        // Remove active sheet1 locally -> should fall back to sheet2
        viewModel.onRequestDeleteSheet(sheet1)
        viewModel.onConfirmRemoveSheetLocally()
        advanceUntilIdle()

        assertEquals("sheet-2", viewModel.uiState.value.sheetConfig?.spreadsheetId)
        assertEquals(listOf(sheet2), viewModel.uiState.value.savedSheets)
        assertNull(fakeApi.lastTrashedFileId)
    }

    @Test
    fun deleteSheetFromDrive_trashesFileAndRemovesFromApp() = runTest {
        val sheet = SheetConfig(
            spreadsheetId = "sheet-to-delete",
            spreadsheetName = "Hoja Temporal",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-to-delete",
            headers = listOf("SN")
        )
        val fakeApi = FakeGoogleSheetsApi()
        val fakePrefs = FakePreferencesStorage(
            initialConfig = sheet,
            initialSavedSheets = listOf(sheet)
        )
        val repository = SheetsRepository(fakeApi, fakePrefs)
        val viewModel = SerialSheetsViewModel(repository)

        advanceUntilIdle()
        viewModel.onAuthSuccess("valid-token")

        viewModel.onRequestDeleteSheet(sheet)
        viewModel.onConfirmDeleteSheetFromDrive()
        advanceUntilIdle()

        assertEquals("sheet-to-delete", fakeApi.lastTrashedFileId)
        assertNull(viewModel.uiState.value.sheetConfig)
        assertTrue(viewModel.uiState.value.savedSheets.isEmpty())
    }

    @Test
    fun repositoryReturnsUnauthorizedOnHttp401() = runTest {
        val fakeApi = FakeGoogleSheetsApi(failFirstWriteWith401 = true)
        val repository = SheetsRepository(fakeApi, FakePreferencesStorage())
        val scan = ScanRecord(code = "123456", note = "")

        val result = repository.appendScanRow("expired", "sheet-1", scan)
        assertEquals(SheetsResult.Unauthorized, result)
    }

    private class FakeGoogleSheetsApi(
        private var failFirstWriteWith401: Boolean = false,
        private val existingHeaders: List<String> = listOf("SN", "Nombre Inventario"),
        private val columnData: MutableMap<String, MutableList<List<String>>> = mutableMapOf()
    ) : GoogleSheetsApi {
        var lastCreateRequest: CreateSpreadsheetRequest? = null
        var lastUpdateRequest: ValueRangeRequest? = null
        var lastUpdateAuthHeader: String? = null
        var lastUpdateRange: String? = null
        var lastTrashedFileId: String? = null

        override suspend fun createSpreadsheet(
            authorization: String,
            request: CreateSpreadsheetRequest
        ): SpreadsheetResponse {
            lastCreateRequest = request
            return SpreadsheetResponse(
                spreadsheetId = "sheet-123",
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-123",
                properties = SpreadsheetProperties(request.properties.title)
            )
        }

        override suspend fun getSpreadsheet(
            authorization: String,
            spreadsheetId: String,
            fields: String
        ): SpreadsheetResponse {
            return SpreadsheetResponse(
                spreadsheetId = spreadsheetId,
                spreadsheetUrl = "https://docs.google.com/spreadsheets/d/$spreadsheetId",
                properties = SpreadsheetProperties("Hoja Existente")
            )
        }

        override suspend fun getValues(
            authorization: String,
            spreadsheetId: String,
            range: String
        ): ValueRangeResponse {
            if (range == "1:1") {
                return ValueRangeResponse(range = range, values = listOf(existingHeaders))
            }
            val rows = columnData[range]?.map { it.toList() } ?: emptyList()
            return ValueRangeResponse(range = range, values = rows)
        }

        override suspend fun updateValues(
            authorization: String,
            spreadsheetId: String,
            range: String,
            valueInputOption: String,
            body: ValueRangeRequest
        ): UpdateValuesResponse {
            lastUpdateAuthHeader = authorization
            lastUpdateRange = range
            lastUpdateRequest = body
            if (failFirstWriteWith401) {
                failFirstWriteWith401 = false
                val errorResponse = Response.error<UpdateValuesResponse>(
                    401,
                    """{"error":{"code":401,"message":"Invalid Credentials"}}"""
                        .toResponseBody("application/json".toMediaType())
                )
                throw HttpException(errorResponse)
            }
            // Persist written value in fake column storage so sequential scans advance rows
            val colLetters = range.takeWhile { it.isLetter() }
            val colKey = "$colLetters:$colLetters"
            val list = columnData.getOrPut(colKey) { mutableListOf() }
            list.add(listOf(body.values.firstOrNull()?.firstOrNull().orEmpty()))
            return UpdateValuesResponse(
                spreadsheetId = spreadsheetId,
                updatedRange = range,
                updatedRows = 1
            )
        }

        override suspend fun appendValues(
            authorization: String,
            spreadsheetId: String,
            range: String,
            valueInputOption: String,
            insertDataOption: String,
            body: ValueRangeRequest
        ): AppendValuesResponse {
            return AppendValuesResponse(spreadsheetId = spreadsheetId)
        }

        override suspend fun trashDriveFile(
            authorization: String,
            fileId: String,
            body: TrashFileRequest
        ): Response<Unit> {
            lastTrashedFileId = fileId
            return Response.success(Unit)
        }
    }

    private class FakePreferencesStorage(
        initialConfig: SheetConfig? = null,
        initialSavedSheets: List<SheetConfig> = listOfNotNull(initialConfig),
        initialShowNoteDialog: Boolean = true,
        initialSelectedColumnIndex: Int = 0
    ) : PreferencesStorage {
        private val configState = MutableStateFlow(initialConfig)
        private val savedSheetsState = MutableStateFlow(initialSavedSheets)
        private val scansState = MutableStateFlow<List<ScanRecord>>(emptyList())
        private val showNoteDialogState = MutableStateFlow(initialShowNoteDialog)
        private val selectedColumnIndexState = MutableStateFlow(initialSelectedColumnIndex)

        override val sheetConfigFlow: Flow<SheetConfig?> = configState
        override val savedSheetsFlow: Flow<List<SheetConfig>> = savedSheetsState
        override val recentScansFlow: Flow<List<ScanRecord>> = scansState
        override val showNoteDialogFlow: Flow<Boolean> = showNoteDialogState
        override val selectedColumnIndexFlow: Flow<Int> = selectedColumnIndexState

        override suspend fun saveSheetConfig(config: SheetConfig) {
            if (configState.value?.spreadsheetId != config.spreadsheetId) {
                selectedColumnIndexState.value = 0
            }
            configState.value = config
            savedSheetsState.value = listOf(config) +
                savedSheetsState.value.filterNot { it.spreadsheetId == config.spreadsheetId }
        }

        override suspend fun removeSavedSheet(spreadsheetId: String) {
            val remaining = savedSheetsState.value.filterNot { it.spreadsheetId == spreadsheetId }
            savedSheetsState.value = remaining
            if (configState.value?.spreadsheetId == spreadsheetId) {
                configState.value = remaining.firstOrNull()
                selectedColumnIndexState.value = 0
            }
        }

        override suspend fun clearSheetConfig() {
            configState.value = null
            selectedColumnIndexState.value = 0
        }

        override suspend fun saveRecentScans(scans: List<ScanRecord>) {
            scansState.value = scans
        }

        override suspend fun clearRecentScans() {
            scansState.value = emptyList()
        }

        override suspend fun setShowNoteDialog(enabled: Boolean) {
            showNoteDialogState.value = enabled
        }

        override suspend fun setSelectedColumnIndex(index: Int) {
            selectedColumnIndexState.value = index
        }
    }
}
