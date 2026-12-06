package com.voicemobile.controller.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voicemobile.controller.data.AppThemeMode
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusGreen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisEmblem(
    size: Dp = 40.dp,
    animated: Boolean = true,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    val transition = rememberInfiniteTransition(label = "jarvis_emblem")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "emblem_spin"
    )
    val rotationDeg = if (animated) angle else 0f

    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        // Soft outer core glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    jarvisColors.cyanGlow.copy(alpha = 0.28f),
                    Color.Transparent
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )

        // Outer segmented arc ring
        rotate(degrees = rotationDeg, pivot = center) {
            val arcRadius = radius * 0.86f
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val stroke = Stroke(width = radius * 0.11f, cap = StrokeCap.Round)
            drawArc(
                color = jarvisColors.cyanGlow,
                startAngle = 0f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = stroke
            )
            drawArc(
                color = jarvisColors.electricAccent,
                startAngle = 120f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = stroke
            )
            drawArc(
                color = jarvisColors.cyanGlow,
                startAngle = 240f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = stroke
            )
        }

        // Inner hexagonal / triangular arc-reactor frame
        val triRadius = radius * 0.56f
        val path = Path()
        for (i in 0 until 3) {
            val rad = (-90.0 + i * 120.0) * PI / 180.0
            val px = center.x + (triRadius * cos(rad)).toFloat()
            val py = center.y + (triRadius * sin(rad)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(
            path = path,
            color = jarvisColors.electricAccent.copy(alpha = 0.9f),
            style = Stroke(width = radius * 0.08f)
        )

        // Glowing center core
        drawCircle(
            color = jarvisColors.cyanGlow,
            radius = radius * 0.20f,
            center = center
        )
    }
}

@Composable
fun JarvisBrandHeader(
    statusLabel: String,
    statusColor: Color = StatusGreen,
    themeMode: AppThemeMode,
    onCycleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val jarvisColors = JarvisTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JarvisEmblem(size = 42.dp, animated = true)
            Column {
                Text(
                    text = "J.A.R.V.I.S.",
                    style = MaterialTheme.typography.titleLarge.copy(
                        letterSpacing = 2.4.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "NEURAL VOICE CONTROLLER",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.4.sp
                    ),
                    color = jarvisColors.electricAccent
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SciFiStatusBadge(
                label = statusLabel,
                dotColor = statusColor
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(jarvisColors.glassSurface, CircleShape)
                    .border(1.dp, jarvisColors.glassBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                IconButton(
                    onClick = onCycleTheme,
                    modifier = Modifier.size(36.dp)
                ) {
                    val (icon, desc) = when (themeMode) {
                        AppThemeMode.DARK_SCI_FI -> Icons.Rounded.DarkMode to "Dark Sci-Fi theme"
                        AppThemeMode.LIGHT_HOLO -> Icons.Rounded.LightMode to "Light Holo theme"
                        AppThemeMode.SYSTEM -> Icons.Rounded.AutoAwesome to "System theme"
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = desc,
                        tint = jarvisColors.cyanGlow,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
