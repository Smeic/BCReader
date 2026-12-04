package com.example.serialsheets.data.model

import com.google.gson.annotations.SerializedName

/**
 * DTOs for Google Sheets REST API v4.
 * https://developers.google.com/sheets/api/reference/rest/v4/spreadsheets
 */
data class CreateSpreadsheetRequest(
    @SerializedName("properties")
    val properties: SpreadsheetProperties,
    @SerializedName("sheets")
    val sheets: List<SheetRequest>
)

data class SpreadsheetProperties(
    @SerializedName("title")
    val title: String
)

data class SheetRequest(
    @SerializedName("properties")
    val properties: SheetProperties,
    @SerializedName("data")
    val data: List<GridData> = emptyList()
)

data class SheetProperties(
    @SerializedName("title")
    val title: String,
    @SerializedName("gridProperties")
    val gridProperties: GridProperties? = null
)

data class GridProperties(
    @SerializedName("frozenRowCount")
    val frozenRowCount: Int
)

data class GridData(
    @SerializedName("startRow")
    val startRow: Int = 0,
    @SerializedName("startColumn")
    val startColumn: Int = 0,
    @SerializedName("rowData")
    val rowData: List<RowData>
)

data class RowData(
    @SerializedName("values")
    val values: List<CellData>
)

data class CellData(
    @SerializedName("userEnteredValue")
    val userEnteredValue: ExtendedValue,
    @SerializedName("userEnteredFormat")
    val userEnteredFormat: CellFormat? = null
)

data class ExtendedValue(
    @SerializedName("stringValue")
    val stringValue: String
)

data class CellFormat(
    @SerializedName("textFormat")
    val textFormat: TextFormat
)

data class TextFormat(
    @SerializedName("bold")
    val bold: Boolean
)

data class SpreadsheetResponse(
    @SerializedName("spreadsheetId")
    val spreadsheetId: String,
    @SerializedName("spreadsheetUrl")
    val spreadsheetUrl: String,
    @SerializedName("properties")
    val properties: SpreadsheetProperties? = null
)

/**
 * DTOs for spreadsheets.values.get and spreadsheets.values.append
 */
data class ValueRangeRequest(
    @SerializedName("majorDimension")
    val majorDimension: String = "ROWS",
    @SerializedName("values")
    val values: List<List<String>>
)

data class ValueRangeResponse(
    @SerializedName("range")
    val range: String? = null,
    @SerializedName("majorDimension")
    val majorDimension: String? = null,
    @SerializedName("values")
    val values: List<List<String>>? = null
)

data class AppendValuesResponse(
    @SerializedName("spreadsheetId")
    val spreadsheetId: String? = null,
    @SerializedName("tableRange")
    val tableRange: String? = null,
    @SerializedName("updates")
    val updates: UpdateValuesResponse? = null
)

data class UpdateValuesResponse(
    @SerializedName("spreadsheetId")
    val spreadsheetId: String? = null,
    @SerializedName("updatedRange")
    val updatedRange: String? = null,
    @SerializedName("updatedRows")
    val updatedRows: Int? = null,
    @SerializedName("updatedColumns")
    val updatedColumns: Int? = null,
    @SerializedName("updatedCells")
    val updatedCells: Int? = null
)

/**
 * DTO for Google Drive API v3 files.update (move spreadsheet to Trash).
 */
data class TrashFileRequest(
    @SerializedName("trashed")
    val trashed: Boolean = true
)
