package com.example.serialsheets.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.serialsheets.data.model.SheetConfig
import com.example.serialsheets.theme.SerialSheetsTheme
import com.example.serialsheets.theme.StatusSavedContainer
import com.example.serialsheets.theme.StatusSavedGreen

@Composable
fun SetupScreen(
    uiState: SerialSheetsUiState,
    snackbarHostState: SnackbarHostState,
    onAuthorizeClick: () -> Unit,
    onCustomTitleChange: (String) -> Unit,
    onCustomHeadersChange: (String) -> Unit,
    onExistingUrlChange: (String) -> Unit,
    onCreateSpreadsheetClick: () -> Unit,
    onConnectExistingSpreadsheetClick: () -> Unit,
    onSelectSavedSheet: (SheetConfig) -> Unit,
    onDeleteSheetClick: (SheetConfig) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // App Brand Header
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(42.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "SerialSheets",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Escanea números de serie y códigos QR y guárdalos directamente en tu hoja de Google Sheets.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            ErrorBanner(
                errorMessage = uiState.errorMessage,
                onDismiss = onDismissError
            )

            // Step 1: Google OAuth Authorization Card
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.isAuthorized) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.AccountCircle
                            },
                            contentDescription = null,
                            tint = if (uiState.isAuthorized) {
                                StatusSavedGreen
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                        Text(
                            text = "1. Conectar cuenta de Google",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (uiState.isAuthorized) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(StatusSavedContainer)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Acceso autorizado con permiso seguro drive.file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusSavedGreen,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                        Text(
                            text = "Autoriza a SerialSheets con el permiso mínimo (drive.file) para crear y actualizar únicamente las hojas que genere esta app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (uiState.sheetConfig != null) {
                            Text(
                                text = "Hoja guardada encontrada: \"${uiState.sheetConfig.spreadsheetName}\"",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Button(
                            onClick = onAuthorizeClick,
                            enabled = !uiState.isAuthorizing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (uiState.isAuthorizing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Autorizando...")
                            } else {
                                Text("Iniciar sesión y autorizar con Google")
                            }
                        }
                    }
                }
            }

            // Step 2: Configure custom spreadsheet (once authorized and no sheet active)
            AnimatedVisibility(visible = uiState.isAuthorized && uiState.sheetConfig == null) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SavedSheetsSection(
                        savedSheets = uiState.savedSheets,
                        activeSheetId = null,
                        onSelectSheet = onSelectSavedSheet,
                        onDeleteSheetClick = onDeleteSheetClick
                    )

                    CustomSheetConfiguratorCard(
                        sectionTitle = "2. Configurar hoja de cálculo",
                        titleInput = uiState.customSheetTitleInput,
                        headersInput = uiState.customSheetHeadersInput,
                        parsedHeaders = uiState.parsedCustomHeaders,
                        existingUrlInput = uiState.existingSheetUrlInput,
                        isCreatingSheet = uiState.isCreatingSheet,
                        isConnectingSheet = uiState.isConnectingSheet,
                        onTitleChange = onCustomTitleChange,
                        onHeadersChange = onCustomHeadersChange,
                        onExistingUrlChange = onExistingUrlChange,
                        onCreateClick = onCreateSpreadsheetClick,
                        onConnectExistingClick = onConnectExistingSpreadsheetClick
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SetupScreenAuthorizedPreview() {
    SerialSheetsTheme {
        SetupScreen(
            uiState = SerialSheetsUiState(isInitializing = false, isAuthorized = true),
            snackbarHostState = SnackbarHostState(),
            onAuthorizeClick = {},
            onCustomTitleChange = {},
            onCustomHeadersChange = {},
            onExistingUrlChange = {},
            onCreateSpreadsheetClick = {},
            onConnectExistingSpreadsheetClick = {},
            onSelectSavedSheet = {},
            onDeleteSheetClick = {},
            onDismissError = {}
        )
    }
}
