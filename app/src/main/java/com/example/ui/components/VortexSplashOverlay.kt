package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.DisneyBlue
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan

@Composable
fun VortexSplashOverlay(
    isTvDevice: Boolean = false,
    modifier: Modifier = Modifier
) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }

    val logoScale by animateFloatAsState(
        targetValue = if (started || isTvDevice) 1f else 0.86f,
        animationSpec = tween(durationMillis = if (isTvDevice) 180 else 400, easing = FastOutSlowInEasing),
        label = "splash_logo_scale"
    )
    val logoAlpha by animateFloatAsState(
        targetValue = if (started || isTvDevice) 1f else 0f,
        animationSpec = tween(durationMillis = if (isTvDevice) 160 else 300, easing = FastOutSlowInEasing),
        label = "splash_logo_alpha"
    )

    val glowAlpha = if (isTvDevice) {
        0.38f
    } else {
        val pulseTransition = rememberInfiniteTransition(label = "splash_pulse")
        val animatedGlow by pulseTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.52f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "splash_glow_alpha"
        )
        animatedGlow
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        DisneyBlue.copy(alpha = 0.30f),
                        MidnightNavy,
                        ObsidianBlack
                    )
                )
            )
            .testTag("vortex_splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient violet/cyan ring behind app icon (zero blur cost, fast on TV)
        Box(
            modifier = Modifier
                .size(210.dp)
                .scale(logoScale * 1.06f)
                .alpha(glowAlpha)
                .clip(RoundedCornerShape(56.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            ElectricBlue.copy(alpha = 0.55f),
                            PrimeCyan.copy(alpha = 0.45f),
                            CrimsonRed.copy(alpha = 0.40f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .scale(logoScale)
                .alpha(logoAlpha)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = ObsidianBlack,
                border = BorderStroke(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(ElectricBlue, PrimeCyan, CrimsonRed))
                ),
                modifier = Modifier.size(122.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_vortextv_icon),
                    contentDescription = "VortexTV",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "VortexTV",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                ),
                color = Color.White
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SplashMicroBadge(text = "HD · 4K", color = PrimeCyan)
                SplashMicroBadge(text = "EN VIVO", color = CrimsonRed)
                SplashMicroBadge(text = "CINE & SERIES", color = ElectricBlue)
            }

            Spacer(modifier = Modifier.height(28.dp))

            LinearProgressIndicator(
                color = PrimeCyan,
                trackColor = Color.White.copy(alpha = 0.14f),
                modifier = Modifier
                    .width(168.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(50))
            )
        }
    }
}

@Composable
private fun SplashMicroBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.18f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}
