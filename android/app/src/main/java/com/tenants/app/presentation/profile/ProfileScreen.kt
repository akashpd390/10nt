/**
 * @file ProfileScreen.kt
 * @package com.tenants.app.presentation.profile
 * @description Pure UDF Landlord Profile screen showing account identity, property stats,
 * password update form, sign-out button, and pull-to-refresh.
 */

package com.tenants.app.presentation.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tenants.app.R
import com.tenants.app.data.remote.model.ProfileStatsDto
import com.tenants.app.data.remote.model.UserDto
import com.tenants.app.presentation.components.TenantsSnackbarHost
import com.tenants.app.presentation.theme.*
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel = koinViewModel(),
    onNavigateBack: () -> Unit = {},
    onLogoutClick: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var isErrorBanner by remember { mutableStateOf(false) }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { err ->
            isErrorBanner = true
            snackbarHostState.showSnackbar(message = err, duration = SnackbarDuration.Long)
            viewModel.onEvent(ProfileEvent.ClearMessages)
        }
    }

    LaunchedEffect(state.successMessage) {
        state.successMessage?.let { msg ->
            isErrorBanner = false
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
            viewModel.onEvent(ProfileEvent.ClearMessages)
        }
    }

    LaunchedEffect(state.passwordChangedRequiresRelogin) {
        if (state.passwordChangedRequiresRelogin) {
            delay(800)
            onLogoutClick()
        }
    }

    ProfileContent(
        state = state,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onLogoutClick = onLogoutClick,
        snackbarHostState = snackbarHostState,
        isErrorBanner = isErrorBanner
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileContent(
    state: ProfileUiState,
    onEvent: (ProfileEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onLogoutClick: () -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    isErrorBanner: Boolean = false
) {
    var oldVisible by remember { mutableStateOf(false) }
    var newVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = {
            TenantsSnackbarHost(hostState = snackbarHostState, isError = isErrorBanner)
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.profile_title),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Primary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Surface,
                    titleContentColor = Primary
                )
            )
        },
        containerColor = Surface
    ) { paddingValues ->
        val pullRefreshState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = state.isPullRefreshing,
            onRefresh = { onEvent(ProfileEvent.PullRefresh) },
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
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Landlord Identity Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
                    border = BorderStroke(1.dp, OutlineVariant.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val emailText = state.user?.email ?: "..."
                        val initial = emailText.firstOrNull()?.uppercaseChar()?.toString() ?: "L"

                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .background(color = Primary, shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = OnPrimary
                            )
                        }

                        Text(
                            text = emailText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnSurface
                        )

                        Surface(
                            color = SecondaryContainer,
                            shape = RoundedCornerShape(9999.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.landlord_account_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }

                        state.user?.createdAt?.takeIf { it.length >= 10 }?.let { rawDate ->
                            Text(
                                text = "${stringResource(R.string.member_since_label)}: ${rawDate.substring(0, 10)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Outline
                            )
                        }
                    }
                }

                // Scoped Property Stats Row
                state.stats?.let { stats ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProfileStatChip(
                            label = "Rooms",
                            value = "${stats.totalRooms}",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatChip(
                            label = "Occupied",
                            value = "${stats.occupiedRooms}",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatChip(
                            label = "Tenants",
                            value = "${stats.activeTenants}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Security & Update Password Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceContainerLow),
                    border = BorderStroke(1.dp, OutlineVariant.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = Primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.security_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Primary
                            )
                        }

                        OutlinedTextField(
                            value = state.oldPassword,
                            onValueChange = { onEvent(ProfileEvent.OldPasswordChanged(it)) },
                            label = { Text(stringResource(R.string.old_password_hint)) },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = Primary) },
                            trailingIcon = {
                                IconButton(onClick = { oldVisible = !oldVisible }) {
                                    Icon(
                                        if (oldVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = null,
                                        tint = Outline
                                    )
                                }
                            },
                            visualTransformation = if (oldVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = emeraldOutlinedTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = state.newPassword,
                            onValueChange = { onEvent(ProfileEvent.NewPasswordChanged(it)) },
                            label = { Text(stringResource(R.string.new_password_hint)) },
                            leadingIcon = { Icon(Icons.Default.VpnKey, contentDescription = null, tint = Primary) },
                            trailingIcon = {
                                IconButton(onClick = { newVisible = !newVisible }) {
                                    Icon(
                                        if (newVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = null,
                                        tint = Outline
                                    )
                                }
                            },
                            visualTransformation = if (newVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = emeraldOutlinedTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = state.confirmPassword,
                            onValueChange = { onEvent(ProfileEvent.ConfirmPasswordChanged(it)) },
                            label = { Text(stringResource(R.string.confirm_password_hint)) },
                            leadingIcon = { Icon(Icons.Default.CheckCircleOutline, contentDescription = null, tint = Primary) },
                            trailingIcon = {
                                IconButton(onClick = { confirmVisible = !confirmVisible }) {
                                    Icon(
                                        if (confirmVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = null,
                                        tint = Outline
                                    )
                                }
                            },
                            visualTransformation = if (confirmVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = emeraldOutlinedTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = { onEvent(ProfileEvent.SubmitPasswordChange) },
                            enabled = !state.isUpdatingPassword && state.oldPassword.isNotBlank() && state.newPassword.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(9999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Primary)
                        ) {
                            if (state.isUpdatingPassword) {
                                CircularProgressIndicator(color = OnPrimary, modifier = Modifier.size(20.dp))
                            } else {
                                Text(
                                    text = stringResource(R.string.update_password_button),
                                    fontWeight = FontWeight.Bold,
                                    color = OnPrimary
                                )
                            }
                        }
                    }
                }

                // Sign Out Button
                OutlinedButton(
                    onClick = onLogoutClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(9999.dp),
                    border = BorderStroke(1.dp, Error.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ErrorContainer.copy(alpha = 0.35f),
                        contentColor = Error
                    )
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = Error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.sign_out_button),
                        fontWeight = FontWeight.Bold,
                        color = Error
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainerLow),
        border = BorderStroke(1.dp, OutlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Outline
            )
        }
    }
}

@Preview(name = "Landlord Profile Preview", showBackground = true)
@Composable
private fun ProfilePreview() {
    TenantsTheme {
        ProfileContent(
            state = ProfileUiState(
                user = UserDto(
                    id = "u-1",
                    email = "sanjay-main@mail.com",
                    createdAt = "2026-12-15T10:00:00Z"
                ),
                stats = ProfileStatsDto(
                    totalRooms = 6,
                    occupiedRooms = 5,
                    activeTenants = 5
                )
            ),
            onEvent = {},
            onNavigateBack = {},
            onLogoutClick = {}
        )
    }
}
