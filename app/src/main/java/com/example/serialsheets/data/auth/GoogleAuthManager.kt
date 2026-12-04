package com.example.serialsheets.data.auth

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

sealed interface AuthRequestResult {
    data class Authorized(val accessToken: String) : AuthRequestResult
    data class NeedsResolution(val pendingIntent: PendingIntent) : AuthRequestResult
    data class Failed(val message: String) : AuthRequestResult
}

/**
 * Handles Google OAuth 2.0 authorization exclusively via Identity.getAuthorizationClient()
 * with the least-privilege drive.file scope.
 */
class GoogleAuthManager {

    private val requestedScopes = listOf(Scope(DRIVE_FILE_SCOPE))

    suspend fun authorize(context: Context): AuthRequestResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(requestedScopes)
            .build()

        return try {
            val result = Identity.getAuthorizationClient(context)
                .authorize(request)
                .await()

            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                if (pendingIntent != null) {
                    AuthRequestResult.NeedsResolution(pendingIntent)
                } else {
                    AuthRequestResult.Failed("No se pudo iniciar la pantalla de consentimiento de Google.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    AuthRequestResult.Authorized(token)
                } else {
                    AuthRequestResult.Failed("Google no devolvió un token de acceso válido.")
                }
            }
        } catch (e: ApiException) {
            AuthRequestResult.Failed(mapApiException(e))
        } catch (e: Exception) {
            AuthRequestResult.Failed(
                e.localizedMessage ?: "Error al solicitar autorización con Google."
            )
        }
    }

    fun parseAuthorizationResult(context: Context, data: Intent?): AuthRequestResult {
        if (data == null) {
            return AuthRequestResult.Failed("Autorización cancelada por el usuario.")
        }

        return try {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                AuthRequestResult.Authorized(token)
            } else {
                AuthRequestResult.Failed("No se recibió un token de acceso tras el consentimiento.")
            }
        } catch (e: ApiException) {
            AuthRequestResult.Failed(mapApiException(e))
        } catch (e: Exception) {
            AuthRequestResult.Failed(
                e.localizedMessage ?: "Error al procesar la respuesta de Google."
            )
        }
    }

    private fun mapApiException(e: ApiException): String {
        return when (e.statusCode) {
            10 -> "Error de configuración OAuth (DEVELOPER_ERROR / código 10). Verifica el SHA-1 y el nombre de paquete en Google Cloud Console (ver SETUP_GOOGLE_CLOUD.md)."
            16 -> "Autorización cancelada."
            7 -> "Sin conexión a internet. Verifica tu red e inténtalo de nuevo."
            else -> "Error de Google Identity (código ${e.statusCode}): ${e.localizedMessage ?: "desconocido"}."
        }
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
