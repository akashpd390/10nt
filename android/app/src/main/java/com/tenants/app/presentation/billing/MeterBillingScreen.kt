/**
 * @file MeterBillingScreen.kt
 * @package com.tenants.app.presentation.billing
 * @description Pure UDF Jetpack Compose screen for monthly rent roll generation,
 * batch electricity meter updates, and exporting printable tear-off PDF slips or CSV sheets.
 */

package com.tenants.app.presentation.billing

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tenants.app.R
import com.tenants.app.data.remote.model.TenantBillingSummaryDto
import com.tenants.app.presentation.components.EmptyStateView
import com.tenants.app.presentation.components.TenantsSnackbarHost
import com.tenants.app.presentation.theme.*
import org.koin.androidx.compose.koinViewModel
import java.io.File
import java.io.FileOutputStream

@Composable
fun MeterBillingScreen(
    viewModel: MeterBillingViewModel = koinViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var isErrorBanner by remember { mutableStateOf(false) }

    LaunchedEffect(state.exportedCsvBytes) {
        state.exportedCsvBytes?.let { bytes ->
            val month = state.billingMonth.ifBlank { "current" }
            saveCsvToDownloads(context, bytes, "rent-roll-$month.csv")
            isErrorBanner = false
            snackbarHostState.showSnackbar(
                message = context.getString(R.string.csv_download_success),
                duration = SnackbarDuration.Short
            )
            viewModel.onEvent(MeterBillingEvent.ClearMessages)
        }
    }

    LaunchedEffect(state.successMessage) {
        state.successMessage?.let { msg ->
            isErrorBanner = false
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
            viewModel.onEvent(MeterBillingEvent.ClearMessages)
        }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { err ->
            isErrorBanner = true
            snackbarHostState.showSnackbar(message = err, duration = SnackbarDuration.Long)
            viewModel.onEvent(MeterBillingEvent.ClearMessages)
        }
    }

    MeterBillingContent(
        state = state,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onExportPdfClick = { viewModel.onEvent(MeterBillingEvent.ExportBillsPdf(context)) },
        snackbarHostState = snackbarHostState,
        isErrorBanner = isErrorBanner
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeterBillingContent(
    state: MeterBillingUiState,
    onEvent: (MeterBillingEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onExportPdfClick: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    isErrorBanner: Boolean = false
) {
    Scaffold(
        snackbarHost = {
            TenantsSnackbarHost(hostState = snackbarHostState, isError = isErrorBanner)
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.meter_readings_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (state.billingMonth.isNotBlank()) {
                            Text(
                                text = "Month: ${state.billingMonth}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Outline
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Primary)
                    }
                },
                actions = {
                    IconButton(onClick = onExportPdfClick, enabled = !state.isExportingPdf) {
                        if (state.isExportingPdf) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Primary)
                        } else {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = stringResource(R.string.export_bills_pdf),
                                tint = Primary
                            )
                        }
                    }
                    IconButton(onClick = { onEvent(MeterBillingEvent.ExportBillsCsv) }, enabled = !state.isExporting) {
                        if (state.isExporting) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Primary)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = stringResource(R.string.export_bills_csv),
                                tint = Primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Surface, titleContentColor = Primary)
            )
        },
        containerColor = Surface
    ) { paddingValues ->
        val pullRefreshState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = state.isPullRefreshing,
            onRefresh = { onEvent(MeterBillingEvent.PullRefresh) },
            state = pullRefreshState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullRefreshState,
                    isRefreshing = state.isPullRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = SurfaceContainerHigh,
                    color = Primary
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Action Banner for Idempotent Rent Generation
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceContainerHigh)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.monthly_rent_roll_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = Primary
                        )
                        Text(
                            text = stringResource(R.string.monthly_rent_roll_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = Outline
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onEvent(MeterBillingEvent.GenerateRentRoll) },
                        enabled = !state.isGeneratingRent,
                        shape = RoundedCornerShape(9999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Primary)
                    ) {
                        if (state.isGeneratingRent) {
                            CircularProgressIndicator(color = OnPrimary, modifier = Modifier.size(18.dp))
                        } else {
                            Text(stringResource(R.string.charge_rent_button), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Meter List Header & Save Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tenant_meter_readings_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Primary
                )
                Button(
                    onClick = { onEvent(MeterBillingEvent.SaveReadings) },
                    enabled = !state.isLoading && state.tenantMeters.isNotEmpty(),
                    shape = RoundedCornerShape(9999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary)
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(color = OnPrimary, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.save_all_button), fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Tenants Meter Readings List
            if (state.isLoading && state.tenantMeters.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Primary)
                }
            } else if (state.tenantMeters.isEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier.fillParentMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStateView(
                                icon = Icons.Default.Speed,
                                title = stringResource(R.string.no_active_tenants),
                                subtitle = stringResource(R.string.no_active_tenants_desc)
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.tenantMeters, key = { it.summary.tenantId }) { item ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceContainerLow),
                            border = BorderStroke(1.dp, OutlineVariant.copy(alpha = 0.45f)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.summary.tenantName, fontWeight = FontWeight.Bold, color = OnSurface)
                                        Text(
                                            text = "Room: ${item.summary.roomNo} • Base Rent: ₹${item.summary.allottedRent}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Outline
                                        )
                                    }
                                    if (item.summary.isBilledForMonth) {
                                        val statusText = when (item.summary.billStatus) {
                                            "PAID" -> stringResource(R.string.paid_badge)
                                            "PARTIALLY_PAID" -> stringResource(R.string.partial_badge)
                                            else -> stringResource(R.string.billed_badge)
                                        }
                                        Surface(
                                            color = SecondaryContainer,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = statusText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.prev_reading_label),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Outline
                                        )
                                        Text(
                                            text = "${item.summary.lastMeterReading.toInt()}",
                                            fontWeight = FontWeight.Bold,
                                            color = OnSurface
                                        )
                                    }

                                    OutlinedTextField(
                                        value = item.currentReadingInput,
                                        onValueChange = { onEvent(MeterBillingEvent.ReadingChanged(item.summary.tenantId, it)) },
                                        label = { Text(stringResource(R.string.curr_reading_label)) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        colors = emeraldOutlinedTextFieldColors(),
                                        modifier = Modifier.weight(1.3f),
                                        singleLine = true,
                                        shape = RoundedCornerShape(8.dp)
                                    )

                                    OutlinedTextField(
                                        value = item.unitRateInput,
                                        onValueChange = { onEvent(MeterBillingEvent.RateChanged(item.summary.tenantId, it)) },
                                        label = { Text(stringResource(R.string.rate_per_unit_short)) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        colors = emeraldOutlinedTextFieldColors(),
                                        modifier = Modifier.weight(1.1f),
                                        singleLine = true,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                }

                                HorizontalDivider(color = OutlineVariant.copy(alpha = 0.5f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Units: ${"%.1f".format(item.previewUnits)} (₹${"%.2f".format(item.previewElectricityAmount)})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Total Bill: ₹${"%.2f".format(item.previewTotalMonthBill)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

private fun saveCsvToDownloads(context: Context, bytes: ByteArray, fileName: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
        uri?.let {
            resolver.openOutputStream(it)?.use { stream ->
                stream.write(bytes)
            }
        }
    } else {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val file = File(downloads, fileName)
        FileOutputStream(file).use { it.write(bytes) }
    }
}

@Preview(showBackground = true)
@Composable
private fun MeterBillingPreview() {
    TenantsTheme {
        val sampleSummary = TenantBillingSummaryDto(
            tenantId = "t-1",
            tenantName = "Sajan Mandal",
            phone = "9876543210",
            roomNo = "7",
            roomId = "r-7",
            billNo = 11,
            billStatus = "UNPAID",
            allottedRent = 2700.0,
            electricityRatePerUnit = 8.0,
            lastMeterReading = 399.0,
            currentMeterReading = 509.0,
            unitsConsumed = 110.0,
            electricityAmount = 880.0,
            totalBillAmount = 3580.0,
            previousBalance = -3500.0,
            totalPayable = 7080.0,
            currentBalance = -7080.0,
            isBilledForMonth = true
        )
        MeterBillingContent(
            state = MeterBillingUiState(
                billingMonth = "2026-09",
                tenantMeters = listOf(
                    EditableTenantMeter(
                        summary = sampleSummary,
                        currentReadingInput = "509",
                        unitRateInput = "8",
                        previewUnits = 110.0,
                        previewElectricityAmount = 880.0,
                        previewTotalMonthBill = 3580.0
                    )
                )
            ),
            onEvent = {},
            onNavigateBack = {}
        )
    }
}
