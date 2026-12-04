# Configuración de Google Cloud Console para SerialSheets

Sigue estos pasos para autorizar **SerialSheets** en tu dispositivo Android y probar la app hoy mismo sin necesidad de publicar en Google Play ni pasar verificación de OAuth.

> **Datos clave de este proyecto**
> - **Nombre del paquete (Application ID):** `com.example.serialsheets`
> - **Scope OAuth 2.0 utilizado:** `https://www.googleapis.com/auth/drive.file` (acceso de privilegio mínimo: la app solo puede ver y editar las hojas que ella misma crea)
> - **API utilizada:** Google Sheets API v4 (REST)

---

## Paso 1: Obtener la huella SHA-1 de tu certificado de Debug

Google Identity (`AuthorizationClient`) valida tu app Android comparando el **nombre de paquete** + la **huella SHA-1** con la que se firma el APK de debug en tu equipo.

### Opción A — Usando Gradle (recomendado, desde la raíz del proyecto)

Abre PowerShell en la carpeta del proyecto (`BCReader`) y ejecuta:

```powershell
.\gradlew.bat signingReport
```

Busca en la salida el bloque **`Variant: debug`** y copia el valor de **`SHA1:`** (tiene formato `AA:BB:CC:...:ZZ`, 20 pares hexadecimales).

### Opción B — Usando `keytool` directamente en Windows (PowerShell)

```powershell
keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
```

> **Nota:** Si el archivo `debug.keystore` todavía no existe en tu equipo, compila o ejecuta la app una primera vez (`.\gradlew.bat assembleDebug`) y Android lo generará automáticamente.

Copia el valor de **`SHA1`**.

---

## Paso 2: Crear o seleccionar un proyecto en Google Cloud Console

1. Entra en [Google Cloud Console](https://console.cloud.google.com/).
2. Arriba a la izquierda, haz clic en el selector de proyectos y pulsa **Proyecto nuevo** (New Project).
3. Ponle un nombre (por ejemplo, `SerialSheets`) y pulsa **Crear**.
4. Asegúrate de tener ese proyecto seleccionado en la barra superior.

---

## Paso 3: Habilitar la Google Sheets API

1. En el menú lateral ve a **APIs y servicios → Biblioteca** (*APIs & Services → Library*).
2. Busca **`Google Sheets API`**.
3. Haz clic en **Google Sheets API** y pulsa **Habilitar** (*Enable*).

> **Opcional (para borrar hojas en Google Drive desde la app):** si quieres que el botón de borrar hoja en **Ajustes** también mueva el archivo a la papelera de Google Drive, habilita también **`Google Drive API`** en la misma **Biblioteca**. Usa exactamente el mismo scope `drive.file`, sin cambios adicionales en OAuth.

---

## Paso 4: Configurar la pantalla de consentimiento OAuth (Google Auth Platform)

1. En el menú lateral ve a **APIs y servicios → Pantalla de consentimiento de OAuth** (*Google Auth Platform → Overview / Branding*).
2. Si te pide configurar por primera vez:
   - **Nombre de la aplicación:** `SerialSheets`
   - **Correo de asistencia al usuario:** tu correo de Google
   - **Tipo de usuario / Audiencia:** **Externo** (*External*)
   - **Información de contacto del desarrollador:** tu correo de Google
3. Ve a la sección **Público / Usuarios de prueba** (*Audience → Test users*):
   - Pulsa **+ Agregar usuarios** (*Add users*) y añade **la misma cuenta de Google que usas en tu móvil Android**.
   - **Importante:** Mientras la app esté en modo *Pruebas (Testing)*, solo los correos añadidos aquí podrán autorizar la app.
4. Ve a la sección **Acceso a datos / Permisos** (*Data Access → Add or remove scopes*):
   - Añade el scope:
     ```text
     https://www.googleapis.com/auth/drive.file
     ```
   - Guarda los cambios.

---

## Paso 5: Crear el ID de cliente OAuth 2.0 para Android

1. Ve a **APIs y servicios → Credenciales** (*Google Auth Platform → Clients*).
2. Pulsa **+ Crear credenciales → ID de cliente de OAuth** (*Create client*).
3. En **Tipo de aplicación**, selecciona **Android**.
4. Rellena los campos exactamente así:
   - **Nombre:** `SerialSheets Debug Android`
   - **Nombre del paquete:** `com.example.serialsheets`
   - **Huella digital del certificado SHA-1:** pega el **SHA-1** que obtuviste en el Paso 1.
5. Pulsa **Crear**.

> **Nota importante:** Con `Identity.getAuthorizationClient()` en Android **no necesitas copiar ningún Client ID ni secreto al código fuente de la app**. Google Play Services identifica automáticamente tu app mediante la pareja `(applicationId, SHA-1)` registrada en Google Cloud Console.
>
> Espera **2 a 5 minutos** tras pulsar Crear para que Google propague la configuración en sus servidores.

---

## Paso 6: Compilar e instalar en tu móvil

1. Activa **Depuración USB** en tu móvil Android y conéctalo al PC.
2. Compila e instala la versión de debug:
   ```powershell
   .\gradlew.bat installDebug
   ```
   O bien abre el proyecto en **Android Studio** y pulsa **Run ▶**.
3. Al abrir **SerialSheets** en el móvil:
   - Pulsa **"Iniciar sesión y autorizar con Google"** y acepta el permiso en la pantalla de Google (si ves el aviso *"Google no verificó esta app"*, pulsa **Configuración avanzada → Ir a SerialSheets**; es normal en modo pruebas).
   - Pulsa **"Crear nueva hoja de cálculo"**: se creará automáticamente la hoja **`Mis Escaneos`** en tu Google Drive con las cabeceras `Fecha`, `Código`, `Formato`, `Nota`.
   - Pulsa **"Escanear código"**, apunta a cualquier código de barras o QR, añade una nota opcional y pulsa **"Guardar"**.

---

## Solución de problemas frecuentes

| Error | Causa probable | Solución |
| :--- | :--- | :--- |
| **`DEVELOPER_ERROR` (código 10)** al pulsar autorizar | El SHA-1 o el nombre de paquete no coinciden, o faltan unos minutos de propagación. | Verifica que el paquete sea exactamente `com.example.serialsheets`, que el SHA-1 sea el de `.\gradlew.bat signingReport` (variante `debug`) y espera 5 minutos. |
| **Error 403: access_denied** en la pantalla de Google | Tu cuenta de Google del móvil no está en la lista de **Usuarios de prueba**. | Añade tu correo exacto en *Google Auth Platform → Audience → Test users*. |
| **HTTP 403** al crear la hoja o guardar filas | La **Google Sheets API** no está habilitada en el mismo proyecto donde creaste el cliente OAuth. | Habilita **Google Sheets API** en *APIs y servicios → Biblioteca* dentro del mismo proyecto. |
| **HTTP 401** al guardar un escaneo | El token de acceso OAuth caducó (duran ~1 hora). | La app detecta el `401` automáticamente y lanza de nuevo la renovación de autorización para reintentar el guardado. |
| El escáner tarda la primera vez | Google Play Services descarga el módulo de Google Code Scanner bajo demanda. | Asegúrate de tener conexión a internet y Google Play Services actualizado en el dispositivo. |
