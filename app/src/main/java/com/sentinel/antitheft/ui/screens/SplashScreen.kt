package com.sentinel.antitheft.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.antitheft.R
import com.sentinel.antitheft.ui.theme.SentinelCyan
import com.sentinel.antitheft.ui.theme.SentinelObsidian
import com.sentinel.antitheft.ui.theme.SentinelSurfaceElevated
import com.sentinel.antitheft.ui.theme.SentinelTextMuted
import com.sentinel.antitheft.ui.theme.SentinelTextPrimary
import com.sentinel.antitheft.ui.theme.SentinelTextSecondary
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onFinished: () -> Unit
) {
    val scaleAnim = remember { Animatable(0.84f) }
    val alphaAnim = remember { Animatable(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_radar")
    val radarScale = infiniteTransition.animateFloat(
        initialValue = 0.75f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_scale"
    )
    val radarAlpha = infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_alpha"
    )

    LaunchedEffect(Unit) {
        scaleAnim.animateTo(1f, animationSpec = tween(550, easing = FastOutSlowInEasing))
        alphaAnim.animateTo(1f, animationSpec = tween(450))
        delay(950)
        onFinished()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SentinelObsidian,
                        Color(0xFF0B1526),
                        SentinelObsidian
                    )
                )
            )
            .systemBarsPadding()
            .testTag("splash_screen")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(180.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = SentinelCyan.copy(alpha = radarAlpha.value),
                        radius = (size.minDimension / 2f) * radarScale.value,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = SentinelCyan.copy(alpha = 0.14f),
                        radius = size.minDimension * 0.44f,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

                Image(
                    painter = painterResource(id = R.drawable.img_sentinel_icon),
                    contentDescription = "SENTINEL emblem",
                    modifier = Modifier
                        .size(104.dp)
                        .scale(scaleAnim.value)
                        .clip(CircleShape)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "SENTINEL",
                style = MaterialTheme.typography.displayLarge,
                color = SentinelTextPrimary,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "DEVICE ANTI-THEFT & INTRUDER SHIELD",
                style = MaterialTheme.typography.labelMedium,
                color = SentinelCyan,
                modifier = Modifier.alpha(alphaAnim.value)
            )

            Spacer(modifier = Modifier.height(36.dp))

            LinearProgressIndicator(
                color = SentinelCyan,
                trackColor = SentinelSurfaceElevated,
                modifier = Modifier
                    .size(width = 160.dp, height = 3.dp)
                    .clip(CircleShape)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Initializing Keystore & Security Telemetry",
                style = MaterialTheme.typography.bodyMedium,
                color = SentinelTextSecondary
            )
        }

        Text(
            text = "HARDWARE-BACKED LOCAL PROTECTION",
            style = MaterialTheme.typography.labelSmall,
            color = SentinelTextMuted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
        )
    }
}
