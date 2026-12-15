package com.tenants.app.presentation.payments

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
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
import com.tenants.app.data.remote.model.PaymentSummaryDto
import com.tenants.app.data.remote.model.RoomDto
import com.tenants.app.data.remote.model.TenantDto
import com.tenants.app.presentation.components.EmptyStateView
import com.tenants.app.presentation.components.TenantsSnackbarHost
import com.tenants.app.presentation.theme.*
import com.tenants.app.utils.SmsSender
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * Top-level Stateful Route for Manual Payment Entry.
 */
@Composable
fun PaymentScreen(
    viewModel: PaymentViewModel = koinViewModel(),
    smsSender: SmsSender = koinInject()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    PaymentContent(
        state = state,
        onEvent = viewModel::onEvent,
        onSendSms = { summary ->
            smsSender.sendSms(context, summary.tenantPhone, summary.smsTemplate)
            viewModel.onEvent(PaymentEvent.DismissSuccessDialog)
        }
    )
}

/**
 * Stateless Payment Composable implementing Unidirectional Data Flow (UDF).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentContent(
    state: PaymentUiState,
    onEvent: (PaymentEvent) -> Unit,
    onSendSms: (PaymentSummaryDto) -> Unit = {}
) {
    var isDropdownExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { err ->
            snackbarHostState.showSnackbar(message = err, duration = SnackbarDuration.Long)
            onEvent(PaymentEvent.ClearError)
        }
    }

    Scaffold(
        snackbarHost = {
            TenantsSnackbarHost(hostState = snackbarHostState, isError = true)
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.record_payment_title), fontWeight = FontWeight.SemiBold) },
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
            onRefresh = { onEvent(PaymentEvent.PullRefresh) },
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
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            if (!state.isLoading && state.tenants.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStateView(
                        icon = Icons.Default.Person,
                        title = stringResource(R.string.empty_payment_tenants_title),
                        subtitle = stringResource(R.string.empty_payment_tenants_desc)
                    )
                }
            } else {
            // Tenant Selector Dropdown
            Text(
                text = stringResource(R.string.select_tenant),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Primary
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isDropdownExpanded = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = SurfaceContainerLow),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = if (state.selectedTenant != null) Primary else OutlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = Primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = state.selectedTenant?.let { "${it.name} (Room ${it.room?.roomNo ?: "N/A"})" }
                                    ?: stringResource(R.string.tap_to_choose_tenant),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (state.selectedTenant != null) FontWeight.SemiBold else FontWeight.Normal,
                                color = OnSurface
                            )
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Primary)
                    }
                }

                DropdownMenu(
                    expanded = isDropdownExpanded,
                    onDismissRequest = { isDropdownExpanded = false },
                    containerColor = SurfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(0.9f)
                ) {
                    // Search Filter Field inside dropdown
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { onEvent(PaymentEvent.SearchQueryChanged(it)) },
                        placeholder = { Text(stringResource(R.string.search_tenant_hint), color = Outline) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Primary) },
                        trailingIcon = if (state.searchQuery.isNotBlank()) {
                            {
                                IconButton(onClick = { onEvent(PaymentEvent.SearchQueryChanged("")) }) {
                                    Icon(Icons.Default.Clear, contentDescription = null, tint = Outline)
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = emeraldOutlinedTextFieldColors()
                    )

                    if (state.filteredTenants.isEmpty()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.no_matching_tenants),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Outline
                                )
                            },
                            enabled = false,
                            onClick = {}
                        )
                    } else {
                        state.filteredTenants.forEach { tenant ->
                        val isSelected = tenant.id == state.selectedTenant?.id
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = tenant.name,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isSelected) Primary else OnSurface
                                    )
                                    Text(
                                        text = "Room: ${tenant.room?.roomNo ?: "N/A"} • Rent: ₹${tenant.allottedPrice}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Outline
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = if (isSelected) Primary else Outline
                                )
                            },
                            onClick = {
                                onEvent(PaymentEvent.TenantSelected(tenant))
                                isDropdownExpanded = false
                            }
                        )
                    }
                    }
                }
            }

            // Selected Tenant Quick Stats & Real-time Live Calculations
            state.selectedTenant?.let { tenant ->
                val prevBal = tenant.currentBalance.toDoubleOrNull() ?: 0.0
                val prevReading = tenant.lastMeterReading.toDoubleOrNull() ?: 0.0
                val currReading = state.currentElectricityReading.toDoubleOrNull() ?: prevReading
                val elecRate = tenant.electricityRatePerUnit.toDoubleOrNull() ?: 8.0
                val unitsDiff = if (currReading > prevReading) currReading - prevReading else 0.0
                val elecCharge = unitsDiff * elecRate
                val amountPaidNum = state.amountPaid.toDoubleOrNull() ?: 0.0

                // Net balance preview: starting balance - new electricity charge + amount paid
                val previewBalance = prevBal - elecCharge + amountPaidNum
                val totalDueBeforePayment = prevBal - elecCharge

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceContainerHigh)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.current_balance_label), style = MaterialTheme.typography.labelSmall, color = Outline)
                                Text(
                                    text = if (prevBal < 0) "Due: ₹${"%.2f".format(kotlin.math.abs(prevBal))}"
                                    else if (prevBal > 0) "Advance: ₹${"%.2f".format(prevBal)}"
                                    else "Settled (₹0.00)",
                                    color = if (prevBal < 0) Error else Primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.last_meter_reading_label), style = MaterialTheme.typography.labelSmall, color = Outline)
                                Text("${prevReading.toInt()} units", fontWeight = FontWeight.Bold, color = OnSurface)
                            }
                        }

                        if (unitsDiff > 0) {
                            HorizontalDivider(color = OutlineVariant.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("New Power: ${"%.1f".format(unitsDiff)} units (@ ₹$elecRate)", style = MaterialTheme.typography.bodySmall, color = Primary)
                                Text("+ ₹${"%.2f".format(elecCharge)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = Error)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Total Payable Due:", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = OnSurface)
                                Text(
                                    "₹${"%.2f".format(kotlin.math.abs(totalDueBeforePayment))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Error
                                )
                            }
                        }

                        HorizontalDivider(color = OutlineVariant.copy(alpha = 0.5f))

                        // Real-time Balance After Payment Preview
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Balance After Payment:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Outline)
                            Text(
                                text = if (previewBalance < 0) "Due ₹${"%.2f".format(kotlin.math.abs(previewBalance))}"
                                else if (previewBalance > 0) "Advance ₹${"%.2f".format(previewBalance)}"
                                else "All Cleared (₹0.00)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (previewBalance < 0) Error else Primary
                            )
                        }
                    }
                }
            }

            // Amount Paid Input
            OutlinedTextField(
                value = state.amountPaid,
                onValueChange = { onEvent(PaymentEvent.AmountPaidChanged(it)) },
                label = { Text(stringResource(R.string.amount_paid_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                colors = emeraldOutlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            // Current Electricity Meter Reading Input (Optional)
            OutlinedTextField(
                value = state.currentElectricityReading,
                onValueChange = { onEvent(PaymentEvent.ElectricityReadingChanged(it)) },
                label = { Text(stringResource(R.string.current_electricity_reading_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                colors = emeraldOutlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            // Payment Mode Selector (Cash / UPI / Bank Transfer)
            Text(
                text = stringResource(R.string.payment_mode_label),
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("UPI", "CASH", "BANK_TRANSFER").forEach { mode ->
                    FilterChip(
                        selected = state.paymentMode == mode,
                        onClick = { onEvent(PaymentEvent.PaymentModeChanged(mode)) },
                        label = { Text(mode) },
                        shape = RoundedCornerShape(9999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Primary,
                            selectedLabelColor = OnPrimary,
                            containerColor = SurfaceContainerLow,
                            labelColor = OnSurface
                        )
                    )
                }
            }

            // Notes / Remarks
            OutlinedTextField(
                value = state.notes,
                onValueChange = { onEvent(PaymentEvent.NotesChanged(it)) },
                label = { Text(stringResource(R.string.notes_hint)) },
                shape = RoundedCornerShape(12.dp),
                colors = emeraldOutlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Submit Button
            Button(
                onClick = { onEvent(PaymentEvent.SubmitPayment) },
                enabled = !state.isLoading && state.selectedTenant != null && state.amountPaid.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(9999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Primary)
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(color = OnPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Text(stringResource(R.string.save_payment_button), fontWeight = FontWeight.Bold)
                }
            }
            }
        }
        }

        // SMS Receipt Prompt Modal Dialog
        state.paymentSuccessSummary?.let { summary ->
            AlertDialog(
                onDismissRequest = { onEvent(PaymentEvent.DismissSuccessDialog) },
                shape = RoundedCornerShape(28.dp),
                containerColor = SurfaceContainerHigh,
                icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Primary) },
                title = {
                    Text(
                        text = stringResource(R.string.sms_receipt_prompt),
                        color = Primary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column {
                        Text("Payment of ₹${summary.amountPaid} recorded successfully!", color = OnSurface)
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceContainerLowest),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = summary.smsTemplate,
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onSendSms(summary) },
                        shape = RoundedCornerShape(9999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Primary)
                    ) {
                        Text(stringResource(R.string.send_sms_button), color = OnPrimary)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { onEvent(PaymentEvent.DismissSuccessDialog) },
                        colors = ButtonDefaults.textButtonColors(contentColor = Secondary)
                    ) {
                        Text(stringResource(R.string.skip_button), fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    }
}

@Preview(name = "Payment Screen Preview", showBackground = true)
@Composable
private fun PaymentContentPreview() {
    TenantsTheme {
        PaymentContent(
            state = PaymentUiState(
                isLoading = false,
                tenants = listOf(
                    TenantDto(
                        id = "1",
                        name = "Rahul Sharma",
                        phone = "9876543210",
                        familyMembersCount = 2,
                        roomId = "1",
                        allottedPrice = "5500.00",
                        electricityRatePerUnit = "8.00",
                        lastMeterReading = "140.00",
                        currentBalance = "-5500.00",
                        isActive = true,
                        room = RoomDto("1", "101", "1BHK", 1, "5500.00", true)
                    )
                ),
                selectedTenant = TenantDto(
                    id = "1",
                    name = "Rahul Sharma",
                    phone = "9876543210",
                    familyMembersCount = 2,
                    roomId = "1",
                    allottedPrice = "5500.00",
                    electricityRatePerUnit = "8.00",
                    lastMeterReading = "140.00",
                    currentBalance = "-5500.00",
                    isActive = true,
                    room = RoomDto("1", "101", "1BHK", 1, "5500.00", true)
                ),
                amountPaid = "5500",
                paymentMode = "UPI",
                currentElectricityReading = "190"
            ),
            onEvent = {}
        )
    }
}
