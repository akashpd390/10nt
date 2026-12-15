/**
 * @file SplashScreen.kt
 * @package com.tenants.app.presentation.splash
 * @description Animated launch splash screen styled in Emerald & Parchment design tokens.
 * Smoothly reveals the 10nts emblem, brand typography, and progress shimmer before routing.
 */

package com.tenants.app.presentation.splash

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as M3Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tenants.app.R
import com.tenants.app.presentation.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Stateful launch splash screen that plays the entrance animation and invokes [onFinished].
 */
@Composable
fun SplashScreen(
    onFinished: () -> Unit
) {
    val logoScale = remember { Animatable(0.65f) }
    val logoAlpha = remember { Animatable(0f) }
    val textOffsetY = remember { Animatable(18f) }
    val textAlpha = remember { Animatable(0f) }
    val progressFraction = remember { Animatable(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "splashPulse")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseRadius"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.24f,
        targetValue = 0.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        delay(220)
        launch {
            textAlpha.animateTo(1f, animationSpec = tween(durationMillis = 450))
        }
        launch {
            textOffsetY.animateTo(0f, animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing))
        }
        progressFraction.animateTo(1f, animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing))
        delay(120)
        onFinished()
    }

    SplashContent(
        logoScale = logoScale.value,
        logoAlpha = logoAlpha.value,
        textAlpha = textAlpha.value,
        textOffsetY = textOffsetY.value,
        progress = progressFraction.value,
        pulseScale = pulseRadius,
        pulseAlpha = pulseAlpha
    )
}

/**
 * Pure declarative Splash UI composable.
 */
@Composable
fun SplashContent(
    logoScale: Float,
    logoAlpha: Float,
    textAlpha: Float,
    textOffsetY: Float,
    progress: Float,
    pulseScale: Float,
    pulseAlpha: Float
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Surface, SurfaceContainerLow, SurfaceContainer)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(160.dp)
            ) {
                // Soft concentric pulse rings in Emerald & Gold-Sand
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val baseRadius = size.minDimension * 0.38f
                    drawCircle(
                        color = SecondaryContainer.copy(alpha = pulseAlpha * 1.6f),
                        radius = baseRadius * pulseScale * 1.18f
                    )
                    drawCircle(
                        color = PrimaryContainer.copy(alpha = pulseAlpha),
                        radius = baseRadius * pulseScale
                    )
                }

                M3Surface(
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 8.dp,
                    color = Primary,
                    modifier = Modifier
                        .size(100.dp)
                        .scale(logoScale)
                        .alpha(logoAlpha)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_app_logo),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset(y = textOffsetY.dp)
                    .alpha(textAlpha)
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = Primary,
                    letterSpacing = 0.5.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.splash_tagline),
                    style = MaterialTheme.typography.titleSmall,
                    color = Secondary,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp
                )
            }

            Spacer(modifier = Modifier.height(36.dp))

            // Minimal progress bar in Emerald & Parchment
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(9999.dp))
                    .background(SurfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(9999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Primary, TertiaryContainer, Secondary)
                            )
                        )
                )
            }
        }
    }
}

@Preview(name = "Animated Splash Preview", showBackground = true)
@Composable
private fun SplashPreview() {
    TenantsTheme {
        SplashContent(
            logoScale = 1f,
            logoAlpha = 1f,
            textAlpha = 1f,
            textOffsetY = 0f,
            progress = 0.72f,
            pulseScale = 1.08f,
            pulseAlpha = 0.16f
        )
    }
}
