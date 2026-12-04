package com.example.serialsheets.data.scanner

import android.content.Context
import com.example.serialsheets.data.model.ScannedBarcode
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface ScanOutcome {
    data class Success(val barcode: ScannedBarcode) : ScanOutcome
    data object Cancelled : ScanOutcome
    data class Error(val message: String) : ScanOutcome
}

/**
 * Launches the system-managed Google Code Scanner UI via Google Play Services.
 * Requires no CAMERA permission and no CameraX setup.
 */
class BarcodeScannerManager {

    suspend fun startScan(context: Context): ScanOutcome = suspendCancellableCoroutine { continuation ->
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .enableAutoZoom()
            .build()

        val scanner = GmsBarcodeScanning.getClient(context, options)

        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val rawValue = barcode.rawValue?.trim().orEmpty()
                if (rawValue.isNotEmpty()) {
                    if (continuation.isActive) {
                        continuation.resume(
                            ScanOutcome.Success(
                                ScannedBarcode(
                                    rawValue = rawValue,
                                    format = formatName(barcode.format)
                                )
                            )
                        )
                    }
                } else {
                    if (continuation.isActive) {
                        continuation.resume(
                            ScanOutcome.Error("El código detectado no contiene texto legible.")
                        )
                    }
                }
            }
            .addOnCanceledListener {
                if (continuation.isActive) {
                    continuation.resume(ScanOutcome.Cancelled)
                }
            }
            .addOnFailureListener { exception ->
                if (continuation.isActive) {
                    continuation.resume(
                        ScanOutcome.Error(
                            exception.localizedMessage
                                ?: "No se pudo abrir Google Code Scanner. Comprueba que Google Play Services esté actualizado."
                        )
                    )
                }
            }
    }

    companion object {
        fun formatName(format: Int): String = when (format) {
            Barcode.FORMAT_QR_CODE -> "QR_CODE"
            Barcode.FORMAT_EAN_13 -> "EAN_13"
            Barcode.FORMAT_EAN_8 -> "EAN_8"
            Barcode.FORMAT_CODE_128 -> "CODE_128"
            Barcode.FORMAT_CODE_39 -> "CODE_39"
            Barcode.FORMAT_CODE_93 -> "CODE_93"
            Barcode.FORMAT_UPC_A -> "UPC_A"
            Barcode.FORMAT_UPC_E -> "UPC_E"
            Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
            Barcode.FORMAT_PDF417 -> "PDF417"
            Barcode.FORMAT_AZTEC -> "AZTEC"
            Barcode.FORMAT_ITF -> "ITF"
            Barcode.FORMAT_CODABAR -> "CODABAR"
            else -> "OTRO"
        }
    }
}
