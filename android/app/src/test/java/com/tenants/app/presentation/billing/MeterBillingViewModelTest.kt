package com.tenants.app.presentation.billing

import android.content.Context
import com.tenants.app.data.remote.TenantsApiService
import com.tenants.app.data.remote.model.BatchMeterUpdateRequest
import com.tenants.app.data.remote.model.GenerateRentRollResponse
import com.tenants.app.data.remote.model.MonthlyBillingSummaryResponse
import com.tenants.app.data.remote.model.TenantBillingSummaryDto
import com.tenants.app.utils.PdfDownloadHelper
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class MeterBillingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val apiService: TenantsApiService = mockk()
    private val pdfHelper: PdfDownloadHelper = mockk(relaxed = true)
    private val context: Context = mockk(relaxed = true)
    private lateinit var viewModel: MeterBillingViewModel

    private val sampleSummary = TenantBillingSummaryDto(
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
        currentMeterReading = 399.0,
        unitsConsumed = 0.0,
        electricityAmount = 0.0,
        totalBillAmount = 2700.0,
        previousBalance = -3500.0,
        totalPayable = 6200.0,
        currentBalance = -6200.0,
        isBilledForMonth = true
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { apiService.getMonthlyBillingSummary(any()) } returns Response.success(
            MonthlyBillingSummaryResponse(
                billingMonth = "2026-09",
                tenants = listOf(sampleSummary)
            )
        )
        viewModel = MeterBillingViewModel(apiService, pdfHelper)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialLoadPopulatesTenantMeters() = runTest {
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("2026-09", state.billingMonth)
        assertEquals(1, state.tenantMeters.size)
        assertEquals("Sajan Mandal", state.tenantMeters.first().summary.tenantName)
    }

    @Test
    fun testReadingChangedUpdatesLivePreviewCalculation() = runTest {
        advanceUntilIdle()
        viewModel.onEvent(MeterBillingEvent.ReadingChanged("t-1", "509"))

        val item = viewModel.uiState.value.tenantMeters.first()
        assertEquals(110.0, item.previewUnits, 0.01)
        assertEquals(880.0, item.previewElectricityAmount, 0.01)
        assertEquals(3580.0, item.previewTotalMonthBill, 0.01)
    }

    @Test
    fun testSaveReadingsRejectsLowerThanPreviousReading() = runTest {
        advanceUntilIdle()
        viewModel.onEvent(MeterBillingEvent.ReadingChanged("t-1", "350"))
        viewModel.onEvent(MeterBillingEvent.SaveReadings)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("cannot be less than previous"))
        coVerify(exactly = 0) { apiService.updateMeterReadings(any()) }
    }

    @Test
    fun testSaveReadingsSubmitsBatchRequest() = runTest {
        coEvery { apiService.updateMeterReadings(any()) } returns Response.success(
            "{}".toResponseBody("application/json".toMediaType())
        )
        advanceUntilIdle()

        viewModel.onEvent(MeterBillingEvent.ReadingChanged("t-1", "509"))
        viewModel.onEvent(MeterBillingEvent.SaveReadings)
        advanceUntilIdle()

        coVerify(exactly = 1) {
            apiService.updateMeterReadings(
                match<BatchMeterUpdateRequest> {
                    it.billingMonth == "2026-09" &&
                        it.updates.size == 1 &&
                        it.updates.first().currentMeterReading == 509.0
                }
            )
        }
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun testGenerateRentRollUpdatesSuccessMessage() = runTest {
        coEvery { apiService.generateRentRoll(any()) } returns Response.success(
            GenerateRentRollResponse(
                message = "Rent roll processed",
                billingMonth = "2026-09",
                generatedCount = 1,
                skippedCount = 0
            )
        )
        advanceUntilIdle()

        viewModel.onEvent(MeterBillingEvent.GenerateRentRoll)
        advanceUntilIdle()

        assertEquals("Rent roll generated: 1 charged, 0 skipped", viewModel.uiState.value.successMessage)
    }

    @Test
    fun testExportBillsPdfInvokesPdfHelper() = runTest {
        val fakePdf = "%PDF-1.4 sample slips".toByteArray()
        coEvery { apiService.downloadMonthlyBillsPdf("2026-09") } returns Response.success(
            fakePdf.toResponseBody("application/pdf".toMediaType())
        )
        advanceUntilIdle()

        viewModel.onEvent(MeterBillingEvent.ExportBillsPdf(context))
        advanceUntilIdle()

        verify(exactly = 1) {
            pdfHelper.saveAndSharePdf(context, match { it.contentEquals(fakePdf) }, "rent-slips-2026-09.pdf")
        }
        assertEquals("Printable bill slips PDF ready", viewModel.uiState.value.successMessage)
    }
}
