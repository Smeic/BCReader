---
name: android-sheets-scanner
description: Guía de arquitectura y buenas prácticas para desarrollar una app Android en Kotlin con Jetpack Compose, Google Code Scanner (ML Kit) y Google Sheets API v4.
---

# Reglas de Desarrollo Android (Barcode to Google Sheets)

## Stack Técnico Obligatorio
- **Lenguaje y UI:** Kotlin, Jetpack Compose, Material 3 y Gradle con Kotlin DSL (`build.gradle.kts`).
- **Arquitectura:** MVVM simple (UiState con `StateFlow`, `ViewModel` y capa `Repository`).
- **Escáner:** Usar exclusivamente `com.google.android.gms:play-services-code-scanner` (`GmsBarcodeScanning`). NO implementar CameraX ni solicitar `Manifest.permission.CAMERA`.
- **Autenticación y Permisos:** Usar `Identity.getAuthorizationClient(context)` para obtener el `accessToken` de OAuth 2.0. Solicitar únicamente el scope `https://www.googleapis.com/auth/drive.file` (evitar scopes amplios de Drive). NO usar el obsoleto `GoogleSignInClient`.
- **Conexión con Google Sheets:** Usar **Retrofit + OkHttp + Gson/Moshi** contra la REST API v4 de Google Sheets (`https://sheets.googleapis.com/v4/spreadsheets`) pasando el `Authorization: Bearer <token>` en las cabeceras. NO usar la librería `google-api-services-sheets` de Java para evitar conflictos de dependencias (Guava/packaging) en Android.
- **Persistencia local:** Usar Jetpack Preferences DataStore para guardar el `spreadsheetId`, el nombre de la hoja y el historial reciente.

## Estándares de Código
- Gestionar siempre los errores de red y la expiración del token (HTTP 401), disparando de nuevo el flujo de autorización si caduca.
- Separar la lógica de red en un `SheetsRepository` y los DTOs en un paquete `data/model`.
- Incluir un archivo `SETUP_GOOGLE_CLOUD.md` en la raíz con instrucciones exactas para obtener el SHA-1 de debug, habilitar la Google Sheets API y crear el Client ID de Android en Google Cloud Console.