package com.tenants.app.presentation.profile

import com.tenants.app.data.local.TokenManager
import com.tenants.app.data.remote.TenantsApiService
import com.tenants.app.data.remote.model.ProfileResponse
import com.tenants.app.data.remote.model.ProfileStatsDto
import com.tenants.app.data.remote.model.UserDto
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
class ProfileViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val apiService: TenantsApiService = mockk()
    private val tokenManager: TokenManager = mockk(relaxed = true)
    private lateinit var viewModel: ProfileViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { tokenManager.getUserEmail() } returns "sanjay-main@mail.com"
        every { tokenManager.getUserId() } returns "user-1"
        coEvery { apiService.getProfile() } returns Response.success(
            ProfileResponse(
                user = UserDto("user-1", "sanjay-main@mail.com", "2026-12-15T00:00:00Z"),
                stats = ProfileStatsDto(totalRooms = 4, occupiedRooms = 3, activeTenants = 3)
            )
        )
        viewModel = ProfileViewModel(apiService, tokenManager)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialLoadPopulatesProfileAndStats() = runTest {
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("sanjay-main@mail.com", state.user?.email)
        assertEquals(4, state.stats?.totalRooms)
        assertEquals(3, state.stats?.activeTenants)
    }

    @Test
    fun testUpdatePasswordValidatesLengthAndMismatch() = runTest {
        advanceUntilIdle()
        viewModel.onEvent(ProfileEvent.OldPasswordChanged("Sanjay123!"))
        viewModel.onEvent(ProfileEvent.NewPasswordChanged("short"))
        viewModel.onEvent(ProfileEvent.ConfirmPasswordChanged("short"))
        viewModel.onEvent(ProfileEvent.SubmitPasswordChange)

        assertEquals("New password must be at least 8 characters", viewModel.uiState.value.errorMessage)

        viewModel.onEvent(ProfileEvent.NewPasswordChanged("NewPass123!"))
        viewModel.onEvent(ProfileEvent.ConfirmPasswordChanged("Different123!"))
        viewModel.onEvent(ProfileEvent.SubmitPasswordChange)

        assertEquals("New passwords do not match", viewModel.uiState.value.errorMessage)
        coVerify(exactly = 0) { apiService.changePassword(any()) }
    }

    @Test
    fun testUpdatePasswordSuccessFlagsRelogin() = runTest {
        coEvery { apiService.changePassword(any()) } returns Response.success(
            "{}".toResponseBody("application/json".toMediaType())
        )
        advanceUntilIdle()

        viewModel.onEvent(ProfileEvent.OldPasswordChanged("Sanjay123!"))
        viewModel.onEvent(ProfileEvent.NewPasswordChanged("NewPass123!"))
        viewModel.onEvent(ProfileEvent.ConfirmPasswordChanged("NewPass123!"))
        viewModel.onEvent(ProfileEvent.SubmitPasswordChange)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.passwordChangedRequiresRelogin)
        assertEquals("", state.oldPassword)
        assertEquals("", state.newPassword)
    }
}
