package com.example.serialsheets.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.serialsheets.data.model.ScanRecord
import com.example.serialsheets.data.model.SheetConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.serialSheetsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "serial_sheets_preferences"
)

interface PreferencesStorage {
    val sheetConfigFlow: Flow<SheetConfig?>
    val savedSheetsFlow: Flow<List<SheetConfig>>
    val recentScansFlow: Flow<List<ScanRecord>>
    val showNoteDialogFlow: Flow<Boolean>
    val selectedColumnIndexFlow: Flow<Int>
    suspend fun saveSheetConfig(config: SheetConfig)
    suspend fun removeSavedSheet(spreadsheetId: String)
    suspend fun clearSheetConfig()
    suspend fun saveRecentScans(scans: List<ScanRecord>)
    suspend fun clearRecentScans()
    suspend fun setShowNoteDialog(enabled: Boolean)
    suspend fun setSelectedColumnIndex(index: Int)
}

class UserPreferencesDataStore(
    private val context: Context,
    private val gson: Gson = Gson()
) : PreferencesStorage {

    private object Keys {
        val SPREADSHEET_ID = stringPreferencesKey("spreadsheet_id")
        val SPREADSHEET_NAME = stringPreferencesKey("spreadsheet_name")
        val SPREADSHEET_URL = stringPreferencesKey("spreadsheet_url")
        val SPREADSHEET_HEADERS_JSON = stringPreferencesKey("spreadsheet_headers_json")
        val SAVED_SHEETS_JSON = stringPreferencesKey("saved_sheets_json")
        val RECENT_SCANS_JSON = stringPreferencesKey("recent_scans_json")
        val SHOW_NOTE_DIALOG = booleanPreferencesKey("show_note_dialog")
        val SELECTED_COLUMN_INDEX = intPreferencesKey("selected_column_index")
    }

    private val stringListType = object : TypeToken<List<String>>() {}.type
    private val sheetListType = object : TypeToken<List<SheetConfig>>() {}.type
    private val scanListType = object : TypeToken<List<ScanRecord>>() {}.type

    override val sheetConfigFlow: Flow<SheetConfig?> = context.serialSheetsDataStore.data.map { prefs ->
        val id = prefs[Keys.SPREADSHEET_ID]
        val url = prefs[Keys.SPREADSHEET_URL]
        val name = prefs[Keys.SPREADSHEET_NAME]
        val headersJson = prefs[Keys.SPREADSHEET_HEADERS_JSON]
        if (!id.isNullOrBlank() && !url.isNullOrBlank()) {
            val headers = if (headersJson.isNullOrBlank()) {
                SheetConfig.DEFAULT_HEADERS
            } else {
                runCatching {
                    gson.fromJson<List<String>>(headersJson, stringListType).orEmpty()
                }.getOrDefault(SheetConfig.DEFAULT_HEADERS)
            }
            SheetConfig(
                spreadsheetId = id,
                spreadsheetName = name.orEmpty().ifBlank { DEFAULT_SHEET_NAME },
                spreadsheetUrl = url,
                headers = headers
            )
        } else {
            null
        }
    }

    override val savedSheetsFlow: Flow<List<SheetConfig>> = context.serialSheetsDataStore.data.map { prefs ->
        val rawJson = prefs[Keys.SAVED_SHEETS_JSON]
        if (rawJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                gson.fromJson<List<SheetConfig>>(rawJson, sheetListType).orEmpty()
            }.getOrDefault(emptyList())
        }
    }

    override val recentScansFlow: Flow<List<ScanRecord>> = context.serialSheetsDataStore.data.map { prefs ->
        val rawJson = prefs[Keys.RECENT_SCANS_JSON]
        if (rawJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                gson.fromJson<List<ScanRecord>>(rawJson, scanListType).orEmpty()
            }.getOrDefault(emptyList())
        }
    }

    override val showNoteDialogFlow: Flow<Boolean> = context.serialSheetsDataStore.data.map { prefs ->
        prefs[Keys.SHOW_NOTE_DIALOG] ?: true
    }

    override val selectedColumnIndexFlow: Flow<Int> = context.serialSheetsDataStore.data.map { prefs ->
        (prefs[Keys.SELECTED_COLUMN_INDEX] ?: 0).coerceAtLeast(0)
    }

    override suspend fun saveSheetConfig(config: SheetConfig) {
        context.serialSheetsDataStore.edit { prefs ->
            val previousId = prefs[Keys.SPREADSHEET_ID]
            prefs[Keys.SPREADSHEET_ID] = config.spreadsheetId
            prefs[Keys.SPREADSHEET_NAME] = config.spreadsheetName
            prefs[Keys.SPREADSHEET_URL] = config.spreadsheetUrl
            prefs[Keys.SPREADSHEET_HEADERS_JSON] = gson.toJson(config.headers)

            if (previousId != config.spreadsheetId) {
                prefs[Keys.SELECTED_COLUMN_INDEX] = 0
            }

            val existing = prefs[Keys.SAVED_SHEETS_JSON]?.let { raw ->
                runCatching {
                    gson.fromJson<List<SheetConfig>>(raw, sheetListType).orEmpty()
                }.getOrDefault(emptyList())
            }.orEmpty()

            val updatedList = (listOf(config) + existing.filterNot { it.spreadsheetId == config.spreadsheetId })
                .take(MAX_SAVED_SHEETS)
            prefs[Keys.SAVED_SHEETS_JSON] = gson.toJson(updatedList)
        }
    }

    override suspend fun removeSavedSheet(spreadsheetId: String) {
        context.serialSheetsDataStore.edit { prefs ->
            val existing = prefs[Keys.SAVED_SHEETS_JSON]?.let { raw ->
                runCatching {
                    gson.fromJson<List<SheetConfig>>(raw, sheetListType).orEmpty()
                }.getOrDefault(emptyList())
            }.orEmpty()

            val remaining = existing.filterNot { it.spreadsheetId == spreadsheetId }
            prefs[Keys.SAVED_SHEETS_JSON] = gson.toJson(remaining)

            if (prefs[Keys.SPREADSHEET_ID] == spreadsheetId) {
                val nextActive = remaining.firstOrNull()
                if (nextActive != null) {
                    prefs[Keys.SPREADSHEET_ID] = nextActive.spreadsheetId
                    prefs[Keys.SPREADSHEET_NAME] = nextActive.spreadsheetName
                    prefs[Keys.SPREADSHEET_URL] = nextActive.spreadsheetUrl
                    prefs[Keys.SPREADSHEET_HEADERS_JSON] = gson.toJson(nextActive.headers)
                    prefs[Keys.SELECTED_COLUMN_INDEX] = 0
                } else {
                    prefs.remove(Keys.SPREADSHEET_ID)
                    prefs.remove(Keys.SPREADSHEET_NAME)
                    prefs.remove(Keys.SPREADSHEET_URL)
                    prefs.remove(Keys.SPREADSHEET_HEADERS_JSON)
                    prefs.remove(Keys.SELECTED_COLUMN_INDEX)
                }
            }
        }
    }

    override suspend fun clearSheetConfig() {
        context.serialSheetsDataStore.edit { prefs ->
            prefs.remove(Keys.SPREADSHEET_ID)
            prefs.remove(Keys.SPREADSHEET_NAME)
            prefs.remove(Keys.SPREADSHEET_URL)
            prefs.remove(Keys.SPREADSHEET_HEADERS_JSON)
            prefs.remove(Keys.SELECTED_COLUMN_INDEX)
        }
    }

    override suspend fun saveRecentScans(scans: List<ScanRecord>) {
        val capped = scans.take(MAX_STORED_SCANS)
        context.serialSheetsDataStore.edit { prefs ->
            prefs[Keys.RECENT_SCANS_JSON] = gson.toJson(capped)
        }
    }

    override suspend fun clearRecentScans() {
        context.serialSheetsDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SCANS_JSON)
        }
    }

    override suspend fun setShowNoteDialog(enabled: Boolean) {
        context.serialSheetsDataStore.edit { prefs ->
            prefs[Keys.SHOW_NOTE_DIALOG] = enabled
        }
    }

    override suspend fun setSelectedColumnIndex(index: Int) {
        context.serialSheetsDataStore.edit { prefs ->
            prefs[Keys.SELECTED_COLUMN_INDEX] = index.coerceAtLeast(0)
        }
    }

    companion object {
        const val DEFAULT_SHEET_NAME = "Mis Escaneos"
        private const val MAX_STORED_SCANS = 50
        private const val MAX_SAVED_SHEETS = 15
    }
}
