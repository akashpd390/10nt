/**
 * @file TenantsSnackbar.kt
 * @package com.tenants.app.presentation.components
 * @description Unified Emerald & Parchment SnackbarHost replacing inconsistent system Toasts.
 */

package com.tenants.app.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tenants.app.presentation.theme.*

/**
 * Shared Emerald & Parchment snackbar host for uniform feedback banners across all screens.
 * Uses [PrimaryContainer] emerald styling for standard messages and [ErrorContainer] for errors.
 */
@Composable
fun TenantsSnackbarHost(
    hostState: SnackbarHostState,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val container = if (isError) ErrorContainer else PrimaryContainer
        val content = if (isError) OnErrorContainer else OnPrimary
        val border = if (isError) Error.copy(alpha = 0.35f) else SecondaryContainer.copy(alpha = 0.4f)

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = container,
            contentColor = content,
            border = BorderStroke(1.dp, border),
            shadowElevation = 4.dp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = if (isError) Error else SecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = content,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}
