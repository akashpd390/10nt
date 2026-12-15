/**
 * @file ProfileViewModel.kt
 * @package com.tenants.app.presentation.profile
 * @description Manages Landlord Profile state, property summary stats, pull-to-refresh,
 * and password update via POST /api/auth/change-password.
 */

package com.tenants.app.presentation.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tenants.app.data.local.TokenManager
import com.tenants.app.data.remote.TenantsApiService
import com.tenants.app.data.remote.model.ChangePasswordRequest
import com.tenants.app.data.remote.model.ProfileStatsDto
import com.tenants.app.data.remote.model.UserDto
import com.tenants.app.data.remote.model.parseApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isLoading: Boolean = false,
    val isPullRefreshing: Boolean = false,
    val isUpdatingPassword: Boolean = false,
    val user: UserDto? = null,
    val stats: ProfileStatsDto? = null,
    val oldPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val passwordChangedRequiresRelogin: Boolean = false
)

sealed interface ProfileEvent {
    data object PullRefresh : ProfileEvent
    data class OldPasswordChanged(val value: String) : ProfileEvent
    data class NewPasswordChanged(val value: String) : ProfileEvent
    data class ConfirmPasswordChanged(val value: String) : ProfileEvent
    data object SubmitPasswordChange : ProfileEvent
    data object ClearMessages : ProfileEvent
}

class ProfileViewModel(
    private val apiService: TenantsApiService,
    private val tokenManager: TokenManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ProfileUiState(
            isLoading = true,
            user = tokenManager.getUserEmail()?.let { email ->
                UserDto(id = tokenManager.getUserId() ?: "", email = email)
            }
        )
    )
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        loadProfile()
    }

    fun onEvent(event: ProfileEvent) {
        when (event) {
            is ProfileEvent.PullRefresh -> loadProfile(isPullRefresh = true)
            is ProfileEvent.OldPasswordChanged -> _uiState.update { it.copy(oldPassword = event.value, errorMessage = null) }
            is ProfileEvent.NewPasswordChanged -> _uiState.update { it.copy(newPassword = event.value, errorMessage = null) }
            is ProfileEvent.ConfirmPasswordChanged -> _uiState.update { it.copy(confirmPassword = event.value, errorMessage = null) }
            is ProfileEvent.SubmitPasswordChange -> updatePassword()
            is ProfileEvent.ClearMessages -> _uiState.update { it.copy(errorMessage = null, successMessage = null) }
        }
    }

    private fun loadProfile(isPullRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isPullRefresh && it.user == null,
                    isPullRefreshing = isPullRefresh,
                    errorMessage = null
                )
            }
            try {
                val response = apiService.getProfile()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    tokenManager.saveUserInfo(body.user.id, body.user.email)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPullRefreshing = false,
                            user = body.user,
                            stats = body.stats
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPullRefreshing = false,
                            errorMessage = parseApiError(response)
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

    private fun updatePassword() {
        val state = _uiState.value
        if (state.oldPassword.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Current password is required") }
            return
        }
        if (state.newPassword.length < 8) {
            _uiState.update { it.copy(errorMessage = "New password must be at least 8 characters") }
            return
        }
        if (state.newPassword != state.confirmPassword) {
            _uiState.update { it.copy(errorMessage = "New passwords do not match") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingPassword = true, errorMessage = null) }
            try {
                val response = apiService.changePassword(
                    ChangePasswordRequest(
                        oldPassword = state.oldPassword,
                        newPassword = state.newPassword
                    )
                )
                if (response.isSuccessful) {
                    _uiState.update {
                        it.copy(
                            isUpdatingPassword = false,
                            oldPassword = "",
                            newPassword = "",
                            confirmPassword = "",
                            successMessage = "Password updated! Please sign in again.",
                            passwordChangedRequiresRelogin = true
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isUpdatingPassword = false,
                            errorMessage = parseApiError(response)
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isUpdatingPassword = false,
                        errorMessage = e.localizedMessage ?: "Failed to update password"
                    )
                }
            }
        }
    }
}
