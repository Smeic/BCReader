package com.example.serialsheets.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.serialsheets.data.model.SheetConfig
import com.example.serialsheets.theme.SerialSheetsTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SerialSheetsUiState,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onToggleShowNoteDialog: (Boolean) -> Unit,
    onSelectSavedSheet: (SheetConfig) -> Unit,
    onDeleteSheetClick: (SheetConfig) -> Unit,
    onCustomTitleChange: (String) -> Unit,
    onCustomHeadersChange: (String) -> Unit,
    onExistingUrlChange: (String) -> Unit,
    onCreateCustomSheetClick: () -> Unit,
    onConnectExistingSheetClick: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Ajustes",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ErrorBanner(
                errorMessage = uiState.errorMessage,
                onDismiss = onDismissError
            )

            // Scanner Behavior Settings
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Escáner",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Mostrar popup para añadir nota",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (uiState.showNoteDialog) {
                                    "Al escanear te preguntará una nota opcional (columna B) antes de guardar."
                                } else {
                                    "Desactivado: guarda directamente solo el código escaneado sin mostrar ningún diálogo."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Switch(
                            checked = uiState.showNoteDialog,
                            onCheckedChange = onToggleShowNoteDialog
                        )
                    }
                }
            }

            // Saved sheets switcher
            SavedSheetsSection(
                savedSheets = uiState.savedSheets,
                activeSheetId = uiState.sheetConfig?.spreadsheetId,
                onSelectSheet = onSelectSavedSheet,
                onDeleteSheetClick = onDeleteSheetClick
            )

            // Create / Connect custom spreadsheet
            CustomSheetConfiguratorCard(
                sectionTitle = "Nueva hoja personalizada",
                titleInput = uiState.customSheetTitleInput,
                headersInput = uiState.customSheetHeadersInput,
                parsedHeaders = uiState.parsedCustomHeaders,
                existingUrlInput = uiState.existingSheetUrlInput,
                isCreatingSheet = uiState.isCreatingSheet,
                isConnectingSheet = uiState.isConnectingSheet,
                onTitleChange = onCustomTitleChange,
                onHeadersChange = onCustomHeadersChange,
                onExistingUrlChange = onExistingUrlChange,
                onCreateClick = onCreateCustomSheetClick,
                onConnectExistingClick = onConnectExistingSheetClick
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    SerialSheetsTheme {
        SettingsScreen(
            uiState = SerialSheetsUiState(
                isInitializing = false,
                isAuthorized = true,
                showNoteDialog = false,
                sheetConfig = SheetConfig(
                    spreadsheetId = "1",
                    spreadsheetName = "Inventario Oficina",
                    spreadsheetUrl = "https://docs.google.com/spreadsheets/d/1",
                    headers = listOf("SN", "Nombre Inventario")
                ),
                savedSheets = listOf(
                    SheetConfig(
                        spreadsheetId = "1",
                        spreadsheetName = "Inventario Oficina",
                        spreadsheetUrl = "https://docs.google.com/spreadsheets/d/1",
                        headers = listOf("SN", "Nombre Inventario")
                    )
                )
            ),
            snackbarHostState = SnackbarHostState(),
            onBackClick = {},
            onToggleShowNoteDialog = {},
            onSelectSavedSheet = {},
            onDeleteSheetClick = {},
            onCustomTitleChange = {},
            onCustomHeadersChange = {},
            onExistingUrlChange = {},
            onCreateCustomSheetClick = {},
            onConnectExistingSheetClick = {},
            onDismissError = {}
        )
    }
}
