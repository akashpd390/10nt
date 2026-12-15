/**
 * @file MeterBillingViewModel.kt
 * @package com.tenants.app.presentation.billing
 * @description Manages monthly rent roll generation, batch electricity meter readings,
 * tear-off CSV export, and printable 5-cards-per-page A4 PDF bill slips export.
 */

package com.tenants.app.presentation.billing

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tenants.app.data.local.DataSyncBus
import com.tenants.app.data.local.SyncTopic
import com.tenants.app.data.remote.TenantsApiService
import com.tenants.app.data.remote.model.BatchMeterUpdateRequest
import com.tenants.app.data.remote.model.GenerateRentRollRequest
import com.tenants.app.data.remote.model.MeterUpdateItem
import com.tenants.app.data.remote.model.TenantBillingSummaryDto
import com.tenants.app.utils.PdfDownloadHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Editable UI item pairing a tenant's billing summary with current input values
 * and precomputed live totals.
 */
data class EditableTenantMeter(
    val summary: TenantBillingSummaryDto,
    val currentReadingInput: String,
    val unitRateInput: String,
    val previewUnits: Double = summary.unitsConsumed,
    val previewElectricityAmount: Double = summary.electricityAmount,
    val previewTotalMonthBill: Double = summary.totalBillAmount
)

data class MeterBillingUiState(
    val isLoading: Boolean = false,
    val isPullRefreshing: Boolean = false,
    val isGeneratingRent: Boolean = false,
    val isExporting: Boolean = false,
    val isExportingPdf: Boolean = false,
    val billingMonth: String = "",
    val tenantMeters: List<EditableTenantMeter> = emptyList(),
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val exportedCsvBytes: ByteArray? = null
)

sealed interface MeterBillingEvent {
    data object Refresh : MeterBillingEvent
    data object PullRefresh : MeterBillingEvent
    data object GenerateRentRoll : MeterBillingEvent
    data class ReadingChanged(val tenantId: String, val newReading: String) : MeterBillingEvent
    data class RateChanged(val tenantId: String, val newRate: String) : MeterBillingEvent
    data object SaveReadings : MeterBillingEvent
    data object ExportBillsCsv : MeterBillingEvent
    data class ExportBillsPdf(val context: Context) : MeterBillingEvent
    data object ClearMessages : MeterBillingEvent
}

class MeterBillingViewModel(
    private val apiService: TenantsApiService,
    private val pdfHelper: PdfDownloadHelper = PdfDownloadHelper()
) : ViewModel() {

    private val _uiState = MutableStateFlow(MeterBillingUiState(isLoading = true))
    val uiState: StateFlow<MeterBillingUiState> = _uiState.asStateFlow()

    init {
        loadSummary()
    }

    fun onEvent(event: MeterBillingEvent) {
        when (event) {
            is MeterBillingEvent.Refresh -> loadSummary()
            is MeterBillingEvent.PullRefresh -> loadSummary(isPullRefresh = true)
            is MeterBillingEvent.GenerateRentRoll -> generateRentRoll()
            is MeterBillingEvent.ReadingChanged -> updateMeterItem(event.tenantId, newReading = event.newReading)
            is MeterBillingEvent.RateChanged -> updateMeterItem(event.tenantId, newRate = event.newRate)
            is MeterBillingEvent.SaveReadings -> saveBatchReadings()
            is MeterBillingEvent.ExportBillsCsv -> exportBillsCsv()
            is MeterBillingEvent.ExportBillsPdf -> exportBillsPdf(event.context)
            is MeterBillingEvent.ClearMessages -> _uiState.update {
                it.copy(errorMessage = null, successMessage = null, exportedCsvBytes = null)
            }
        }
    }

    private fun updateMeterItem(
        tenantId: String,
        newReading: String? = null,
        newRate: String? = null
    ) {
        _uiState.update { state ->
            val updated = state.tenantMeters.map { item ->
                if (item.summary.tenantId != tenantId) {
                    item
                } else {
                    val readingStr = newReading ?: item.currentReadingInput
                    val rateStr = newRate ?: item.unitRateInput
                    computePreviewFields(item.summary, readingStr, rateStr)
                }
            }
            state.copy(tenantMeters = updated)
        }
    }

    private fun computePreviewFields(
        summary: TenantBillingSummaryDto,
        readingInput: String,
        rateInput: String
    ): EditableTenantMeter {
        val prev = summary.lastMeterReading
        val curr = readingInput.toDoubleOrNull() ?: prev
        val rate = rateInput.toDoubleOrNull() ?: summary.electricityRatePerUnit
        val units = if (curr >= prev) curr - prev else 0.0
        val elecAmount = units * rate
        val totalMonth = summary.allottedRent + elecAmount
        return EditableTenantMeter(
            summary = summary,
            currentReadingInput = readingInput,
            unitRateInput = rateInput,
            previewUnits = units,
            previewElectricityAmount = elecAmount,
            previewTotalMonthBill = totalMonth
        )
    }

    private fun loadSummary(isPullRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isPullRefresh && it.tenantMeters.isEmpty(),
                    isPullRefreshing = isPullRefresh,
                    errorMessage = null
                )
            }
            try {
                val response = apiService.getMonthlyBillingSummary()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    val meters = body.tenants.map { summary ->
                        computePreviewFields(
                            summary = summary,
                            readingInput = summary.currentMeterReading.toString(),
                            rateInput = summary.electricityRatePerUnit.toString()
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPullRefreshing = false,
                            billingMonth = body.billingMonth,
                            tenantMeters = meters
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPullRefreshing = false,
                            errorMessage = "Failed to load billing summary"
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isPullRefreshing = false,
                        errorMessage = e.localizedMessage ?: "Network error"
                    )
                }
            }
        }
    }

    private fun generateRentRoll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingRent = true, errorMessage = null) }
            try {
                val response = apiService.generateRentRoll(GenerateRentRollRequest())
                if (response.isSuccessful && response.body() != null) {
                    val res = response.body()!!
                    DataSyncBus.emitChange(SyncTopic.TENANTS)
                    DataSyncBus.emitChange(SyncTopic.DASHBOARD)
                    _uiState.update {
                        it.copy(
                            isGeneratingRent = false,
                            successMessage = "Rent roll generated: ${res.generatedCount} charged, ${res.skippedCount} skipped"
                        )
                    }
                    loadSummary()
                } else {
                    _uiState.update { it.copy(isGeneratingRent = false, errorMessage = "Failed to generate rent roll") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isGeneratingRent = false, errorMessage = e.localizedMessage ?: "Failed to generate rent") }
            }
        }
    }

    private fun saveBatchReadings() {
        val state = _uiState.value
        val items = mutableListOf<MeterUpdateItem>()

        for (item in state.tenantMeters) {
            val reading = item.currentReadingInput.toDoubleOrNull()
            if (reading == null || reading < item.summary.lastMeterReading) {
                _uiState.update {
                    it.copy(errorMessage = "Reading for ${item.summary.tenantName} cannot be less than previous (${item.summary.lastMeterReading})")
                }
                return
            }
            val rate = item.unitRateInput.toDoubleOrNull() ?: item.summary.electricityRatePerUnit
            items.add(
                MeterUpdateItem(
                    tenantId = item.summary.tenantId,
                    currentMeterReading = reading,
                    electricityRatePerUnit = rate
                )
            )
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val response = apiService.updateMeterReadings(
                    BatchMeterUpdateRequest(
                        billingMonth = state.billingMonth.ifBlank { null },
                        updates = items
                    )
                )
                if (response.isSuccessful) {
                    DataSyncBus.emitChange(SyncTopic.TENANTS)
                    DataSyncBus.emitChange(SyncTopic.DASHBOARD)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            successMessage = "Meter readings and balances updated successfully!"
                        )
                    }
                    loadSummary()
                } else {
                    _uiState.update { it.copy(isLoading = false, errorMessage = "Failed to update meter readings") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.localizedMessage ?: "Error saving readings") }
            }
        }
    }

    private fun exportBillsCsv() {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null) }
            try {
                val month = _uiState.value.billingMonth.ifBlank { null }
                val response = apiService.downloadMonthlyBillsCsv(month = month)
                if (response.isSuccessful && response.body() != null) {
                    val bytes = response.body()!!.bytes()
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            exportedCsvBytes = bytes,
                            successMessage = "Rent roll CSV generated successfully!"
                        )
                    }
                } else {
                    _uiState.update { it.copy(isExporting = false, errorMessage = "Failed to export CSV") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isExporting = false, errorMessage = e.localizedMessage ?: "CSV export failed") }
            }
        }
    }

    private fun exportBillsPdf(context: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingPdf = true, errorMessage = null) }
            try {
                val month = _uiState.value.billingMonth.ifBlank { "current" }
                val response = apiService.downloadMonthlyBillsPdf(
                    month = _uiState.value.billingMonth.ifBlank { null }
                )
                if (response.isSuccessful && response.body() != null) {
                    val bytes = response.body()!!.bytes()
                    pdfHelper.saveAndSharePdf(context, bytes, "rent-slips-$month.pdf")
                    _uiState.update {
                        it.copy(
                            isExportingPdf = false,
                            successMessage = "Printable bill slips PDF ready"
                        )
                    }
                } else {
                    _uiState.update { it.copy(isExportingPdf = false, errorMessage = "Failed to generate bill slips PDF") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isExportingPdf = false, errorMessage = e.localizedMessage ?: "PDF export failed") }
            }
        }
    }
}
