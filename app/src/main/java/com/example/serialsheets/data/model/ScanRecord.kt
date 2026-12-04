package com.example.serialsheets.data.model

import java.util.UUID

data class SheetConfig(
    val spreadsheetId: String,
    val spreadsheetName: String,
    val spreadsheetUrl: String,
    val headers: List<String> = DEFAULT_HEADERS
) {
    companion object {
        val DEFAULT_HEADERS = listOf("SN", "Nombre Inventario")
    }
}

enum class ScanStatus {
    SAVING,
    SAVED,
    ERROR
}

data class ScanRecord(
    val id: String = UUID.randomUUID().toString(),
    val code: String,
    val note: String = "",
    val targetColumnIndex: Int = 0,
    val targetColumnLabel: String? = null,
    val status: ScanStatus = ScanStatus.SAVING,
    val errorMessage: String? = null
)

data class ScannedBarcode(
    val rawValue: String,
    val format: String
)
