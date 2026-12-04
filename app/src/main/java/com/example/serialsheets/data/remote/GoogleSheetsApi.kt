package com.example.serialsheets.data.remote

import com.example.serialsheets.data.model.AppendValuesResponse
import com.example.serialsheets.data.model.CreateSpreadsheetRequest
import com.example.serialsheets.data.model.SpreadsheetResponse
import com.example.serialsheets.data.model.TrashFileRequest
import com.example.serialsheets.data.model.UpdateValuesResponse
import com.example.serialsheets.data.model.ValueRangeRequest
import com.example.serialsheets.data.model.ValueRangeResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface GoogleSheetsApi {

    @POST("v4/spreadsheets")
    suspend fun createSpreadsheet(
        @Header("Authorization") authorization: String,
        @Body request: CreateSpreadsheetRequest
    ): SpreadsheetResponse

    @GET("v4/spreadsheets/{spreadsheetId}")
    suspend fun getSpreadsheet(
        @Header("Authorization") authorization: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Query("fields") fields: String = "spreadsheetId,spreadsheetUrl,properties.title"
    ): SpreadsheetResponse

    @GET("v4/spreadsheets/{spreadsheetId}/values/{range}")
    suspend fun getValues(
        @Header("Authorization") authorization: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Path("range") range: String = "1:1"
    ): ValueRangeResponse

    @PUT("v4/spreadsheets/{spreadsheetId}/values/{range}")
    suspend fun updateValues(
        @Header("Authorization") authorization: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Path("range") range: String,
        @Query("valueInputOption") valueInputOption: String = "USER_ENTERED",
        @Body body: ValueRangeRequest
    ): UpdateValuesResponse

    @POST("v4/spreadsheets/{spreadsheetId}/values/{range}:append")
    suspend fun appendValues(
        @Header("Authorization") authorization: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Path("range") range: String = "A:A",
        @Query("valueInputOption") valueInputOption: String = "USER_ENTERED",
        @Query("insertDataOption") insertDataOption: String = "OVERWRITE",
        @Body body: ValueRangeRequest
    ): AppendValuesResponse

    @PATCH("https://www.googleapis.com/drive/v3/files/{fileId}")
    suspend fun trashDriveFile(
        @Header("Authorization") authorization: String,
        @Path("fileId") fileId: String,
        @Body body: TrashFileRequest = TrashFileRequest()
    ): Response<Unit>
}
