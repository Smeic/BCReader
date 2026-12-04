package com.example.serialsheets

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.serialsheets.data.SheetsRepository
import com.example.serialsheets.data.auth.AuthRequestResult
import com.example.serialsheets.data.auth.GoogleAuthManager
import com.example.serialsheets.data.local.UserPreferencesDataStore
import com.example.serialsheets.data.remote.RetrofitProvider
import com.example.serialsheets.data.scanner.BarcodeScannerManager
import com.example.serialsheets.data.scanner.ScanOutcome
import com.example.serialsheets.theme.SerialSheetsTheme
import com.example.serialsheets.ui.DeleteSheetConfirmDialog
import com.example.serialsheets.ui.ScannerScreen
import com.example.serialsheets.ui.SerialSheetsEvent
import com.example.serialsheets.ui.SerialSheetsViewModel
import com.example.serialsheets.ui.SettingsScreen
import com.example.serialsheets.ui.SetupScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val authManager by lazy { GoogleAuthManager() }
    private val scannerManager by lazy { BarcodeScannerManager() }
    private val sheetsRepository by lazy {
        SheetsRepository(
            api = RetrofitProvider.sheetsApi,
            preferences = UserPreferencesDataStore(applicationContext)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SerialSheetsTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val viewModel: SerialSheetsViewModel = viewModel(
                        factory = SerialSheetsViewModel.factory(sheetsRepository)
                    )
                    SerialSheetsApp(
                        viewModel = viewModel,
                        authManager = authManager,
                        scannerManager = scannerManager
                    )
                }
            }
        }
    }
}

@Composable
private fun SerialSheetsApp(
    viewModel: SerialSheetsViewModel,
    authManager: GoogleAuthManager,
    scannerManager: BarcodeScannerManager
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val authResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        when (val result = authManager.parseAuthorizationResult(context, activityResult.data)) {
            is AuthRequestResult.Authorized -> viewModel.onAuthSuccess(result.accessToken)
            is AuthRequestResult.Failed -> viewModel.onAuthFailure(result.message)
            is AuthRequestResult.NeedsResolution -> viewModel.onAuthFailure(
                "No se completó la autorización con Google."
            )
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SerialSheetsEvent.RequestGoogleAuth -> {
                    when (val result = authManager.authorize(context)) {
                        is AuthRequestResult.Authorized -> {
                            viewModel.onAuthSuccess(result.accessToken)
                        }

                        is AuthRequestResult.NeedsResolution -> {
                            if (event.allowResolution) {
                                val intentSenderRequest = IntentSenderRequest
                                    .Builder(result.pendingIntent.intentSender)
                                    .build()
                                authResolutionLauncher.launch(intentSenderRequest)
                            } else {
                                viewModel.onAuthFailure("", wasSilent = true)
                            }
                        }

                        is AuthRequestResult.Failed -> {
                            viewModel.onAuthFailure(
                                message = result.message,
                                wasSilent = !event.allowResolution
                            )
                        }
                    }
                }

                SerialSheetsEvent.LaunchBarcodeScanner -> {
                    when (val outcome = scannerManager.startScan(context)) {
                        is ScanOutcome.Success -> viewModel.onBarcodeScanned(outcome.barcode)
                        ScanOutcome.Cancelled -> Unit
                        is ScanOutcome.Error -> viewModel.onScanError(outcome.message)
                    }
                }

                is SerialSheetsEvent.ShowSnackbar -> {
                    launch {
                        snackbarHostState.showSnackbar(event.message)
                    }
                }
            }
        }
    }

    BackHandler(enabled = uiState.isSettingsOpen) {
        viewModel.onCloseSettings()
    }

    when {
        uiState.isInitializing -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        uiState.isReadyToScan && uiState.isSettingsOpen -> {
            SettingsScreen(
                uiState = uiState,
                snackbarHostState = snackbarHostState,
                onBackClick = viewModel::onCloseSettings,
                onToggleShowNoteDialog = viewModel::onToggleShowNoteDialog,
                onSelectSavedSheet = viewModel::onSelectSavedSheet,
                onDeleteSheetClick = viewModel::onRequestDeleteSheet,
                onCustomTitleChange = viewModel::onCustomSheetTitleChanged,
                onCustomHeadersChange = viewModel::onCustomSheetHeadersChanged,
                onExistingUrlChange = viewModel::onExistingSheetUrlChanged,
                onCreateCustomSheetClick = viewModel::onCreateSpreadsheetClick,
                onConnectExistingSheetClick = viewModel::onConnectExistingSpreadsheetClick,
                onDismissError = viewModel::onDismissError
            )
        }

        uiState.isReadyToScan -> {
            ScannerScreen(
                uiState = uiState,
                snackbarHostState = snackbarHostState,
                onOpenSheetClick = { url ->
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        context.startActivity(intent)
                    }.onFailure {
                        viewModel.onScanError("No se encontró ninguna app para abrir Google Sheets.")
                    }
                },
                onSelectColumn = viewModel::onSelectColumnIndex,
                onScanClick = viewModel::onScanFabClick,
                onNoteChange = viewModel::onNoteInputChanged,
                onConfirmSaveScan = viewModel::onConfirmSaveScan,
                onDismissScanDialog = viewModel::onDismissScanDialog,
                onRetryScan = viewModel::onRetryScan,
                onClearHistoryClick = viewModel::onClearHistoryClick,
                onOpenSettingsClick = viewModel::onOpenSettings
            )
        }

        else -> {
            SetupScreen(
                uiState = uiState,
                snackbarHostState = snackbarHostState,
                onAuthorizeClick = viewModel::onAuthorizeClick,
                onCustomTitleChange = viewModel::onCustomSheetTitleChanged,
                onCustomHeadersChange = viewModel::onCustomSheetHeadersChanged,
                onExistingUrlChange = viewModel::onExistingSheetUrlChanged,
                onCreateSpreadsheetClick = viewModel::onCreateSpreadsheetClick,
                onConnectExistingSpreadsheetClick = viewModel::onConnectExistingSpreadsheetClick,
                onSelectSavedSheet = viewModel::onSelectSavedSheet,
                onDeleteSheetClick = viewModel::onRequestDeleteSheet,
                onDismissError = viewModel::onDismissError
            )
        }
    }

    uiState.sheetPendingDeletion?.let { sheet ->
        DeleteSheetConfirmDialog(
            sheet = sheet,
            isDeleting = uiState.isDeletingSheet,
            onDeleteFromDriveAndApp = viewModel::onConfirmDeleteSheetFromDrive,
            onRemoveLocallyOnly = viewModel::onConfirmRemoveSheetLocally,
            onDismiss = viewModel::onDismissDeleteSheetDialog
        )
    }
}
