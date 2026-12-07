package com.voicemobile.controller.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.voicemobile.controller.ui.theme.JarvisElectricBlue
import com.voicemobile.controller.ui.theme.JarvisIndigo
import com.voicemobile.controller.ui.theme.JarvisNeonCyan
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.StatusAmber
import com.voicemobile.controller.ui.theme.StatusGreen
import com.voicemobile.controller.voice.ListenerState
import kotlin.math.PI
import kotlin.math.sin

enum class JarvisVisualState {
    IDLE,
    LISTENING,
    THINKING,
    PROCESSING,
    SPEAKING
}

fun resolveJarvisVisualState(
    listenerState: ListenerState,
    isThinking: Boolean,
    isSpeaking: Boolean
): JarvisVisualState {
    return when {
        listenerState == ListenerState.LISTENING -> JarvisVisualState.LISTENING
        isThinking -> JarvisVisualState.THINKING
        listenerState == ListenerState.PROCESSING -> JarvisVisualState.PROCESSING
        isSpeaking -> JarvisVisualState.SPEAKING
        else -> JarvisVisualState.IDLE
    }
}

@Composable
fun JarvisVoiceVisualizer(
    visualState: JarvisVisualState,
    rmsDb: Float,
    partialTranscript: String,
    hasMicPermission: Boolean,
    onToggleListening: () -> Unit,
    modifier: Modifier = Modifier,
    ringSize: Dp = 212.dp
) {
    val jarvisColors = JarvisTheme.colors
    val targetAccent = when (visualState) {
        JarvisVisualState.IDLE -> jarvisColors.electricAccent
        JarvisVisualState.LISTENING -> JarvisNeonCyan
        JarvisVisualState.THINKING -> JarvisIndigo
        JarvisVisualState.PROCESSING -> StatusAmber
        JarvisVisualState.SPEAKING -> StatusGreen
    }
    val accentColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 360),
        label = "visualizer_accent"
    )

    val rmsFactor by animateFloatAsState(
        targetValue = if (visualState == JarvisVisualState.LISTENING) {
            ((rmsDb.coerceIn(0f, 12f)) / 12f)
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 90),
        label = "rms_factor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb")
    val outerAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (visualState) {
                    JarvisVisualState.LISTENING -> 4200
                    JarvisVisualState.THINKING, JarvisVisualState.PROCESSING -> 2600
                    JarvisVisualState.SPEAKING -> 5000
                    JarvisVisualState.IDLE -> 11000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_orbit"
    )
    val innerAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (visualState) {
                    JarvisVisualState.THINKING -> 2000
                    JarvisVisualState.LISTENING -> 3200
                    else -> 8000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_orbit"
    )
    val breathePulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (visualState) {
                    JarvisVisualState.SPEAKING -> 700
                    JarvisVisualState.THINKING -> 900
                    JarvisVisualState.LISTENING -> 1100
                    else -> 2400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe_pulse"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleListening
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val minDim = size.minDimension
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = minDim / 2f

                // Outer radial energy aura
                val auraAlpha = when (visualState) {
                    JarvisVisualState.IDLE -> 0.16f
                    JarvisVisualState.LISTENING -> 0.28f + rmsFactor * 0.20f
                    JarvisVisualState.THINKING, JarvisVisualState.PROCESSING -> 0.30f
                    JarvisVisualState.SPEAKING -> 0.32f
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = auraAlpha),
                            JarvisElectricBlue.copy(alpha = auraAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR
                    ),
                    radius = maxR,
                    center = center
                )

                // Outer orbital segmented arcs
                rotate(degrees = outerAngle, pivot = center) {
                    val r1 = maxR * (0.86f + rmsFactor * 0.05f)
                    val tl1 = Offset(center.x - r1, center.y - r1)
                    val sz1 = Size(r1 * 2f, r1 * 2f)
                    val stroke1 = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    for (i in 0 until 4) {
                        drawArc(
                            color = accentColor.copy(alpha = 0.85f),
                            startAngle = i * 90f + 8f,
                            sweepAngle = 56f,
                            useCenter = false,
                            topLeft = tl1,
                            size = sz1,
                            style = stroke1
                        )
                    }
                }

                // Counter-rotating mid orbital dash ring
                rotate(degrees = innerAngle, pivot = center) {
                    val r2 = maxR * 0.72f
                    val tl2 = Offset(center.x - r2, center.y - r2)
                    val sz2 = Size(r2 * 2f, r2 * 2f)
                    val stroke2 = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    for (i in 0 until 6) {
                        drawArc(
                            color = jarvisColors.electricAccent.copy(alpha = 0.65f),
                            startAngle = i * 60f + 6f,
                            sweepAngle = 30f,
                            useCenter = false,
                            topLeft = tl2,
                            size = sz2,
                            style = stroke2
                        )
                    }
                }

                // Reactive inner shockwave ring
                val pulseScale = breathePulse + rmsFactor * 0.14f
                val r3 = (maxR * 0.54f * pulseScale).coerceAtMost(maxR * 0.68f)
                drawCircle(
                    color = accentColor.copy(alpha = 0.48f),
                    radius = r3,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Inner Core Button
            val coreSize = ringSize * 0.45f
            Box(
                modifier = Modifier
                    .size(coreSize)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.95f),
                                JarvisElectricBlue.copy(alpha = 0.90f)
                            )
                        ),
                        shape = CircleShape
                    )
                    .border(
                        width = 2.dp,
                        color = Color.White.copy(alpha = 0.55f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                val coreIcon = when (visualState) {
                    JarvisVisualState.LISTENING -> Icons.Rounded.Stop
                    JarvisVisualState.THINKING -> Icons.Rounded.Psychology
                    JarvisVisualState.PROCESSING -> Icons.Rounded.GraphicEq
                    JarvisVisualState.SPEAKING -> Icons.AutoMirrored.Rounded.VolumeUp
                    JarvisVisualState.IDLE -> Icons.Rounded.Mic
                }
                Icon(
                    imageVector = coreIcon,
                    contentDescription = "JARVIS Core Microphone",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Animated status label + subtitle (quick exit-before-enter prevents overlapping labels)
        AnimatedContent(
            targetState = visualState,
            contentAlignment = Alignment.Center,
            transitionSpec = { fadeIn(tween(130, delayMillis = 70)) togetherWith fadeOut(tween(65)) },
            label = "visual_state_badge"
        ) { state ->
            val (badgeText, hintText) = when (state) {
                JarvisVisualState.LISTENING ->
                    "LISTENING" to "Boliye Sir... (Hindi / English / Hinglish)"
                JarvisVisualState.THINKING ->
                    "THINKING" to "AI intent & context analyze ho raha hai..."
                JarvisVisualState.PROCESSING ->
                    "PROCESSING" to "Command execute aur verify ho raha hai..."
                JarvisVisualState.SPEAKING ->
                    "SPEAKING" to "JARVIS jawab de raha hai..."
                JarvisVisualState.IDLE -> if (hasMicPermission) {
                    "STANDBY • TAP CORE" to "Tap the core to speak in Hindi, English or Hinglish"
                } else {
                    "MIC PERMISSION NEEDED" to "Tap core to grant microphone access"
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SciFiStatusBadge(
                    label = badgeText,
                    dotColor = accentColor,
                    textColor = MaterialTheme.colorScheme.onBackground
                )
                val showTranscript = (state == JarvisVisualState.LISTENING ||
                    state == JarvisVisualState.PROCESSING ||
                    state == JarvisVisualState.THINKING) && partialTranscript.isNotBlank()
                Text(
                    text = if (showTranscript) {
                        "\"$partialTranscript\""
                    } else {
                        hintText
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (showTranscript) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (showTranscript) {
                        accentColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
    }
}

@Composable
fun LiveWaveformVisualizer(
    visualState: JarvisVisualState,
    rmsDb: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 28
) {
    val jarvisColors = JarvisTheme.colors
    val infiniteTransition = rememberInfiniteTransition(label = "live_waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (visualState) {
                    JarvisVisualState.LISTENING -> 900
                    JarvisVisualState.SPEAKING -> 1050
                    JarvisVisualState.THINKING, JarvisVisualState.PROCESSING -> 1300
                    JarvisVisualState.IDLE -> 3200
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val rmsNormalized by animateFloatAsState(
        targetValue = when (visualState) {
            JarvisVisualState.LISTENING -> ((rmsDb.coerceIn(0f, 12f)) / 12f).coerceAtLeast(0.24f)
            JarvisVisualState.SPEAKING -> 0.65f
            JarvisVisualState.THINKING, JarvisVisualState.PROCESSING -> 0.52f
            JarvisVisualState.IDLE -> 0.14f
        },
        animationSpec = tween(durationMillis = 120),
        label = "wave_amp"
    )

    val waveColor = when (visualState) {
        JarvisVisualState.LISTENING -> JarvisNeonCyan
        JarvisVisualState.SPEAKING -> StatusGreen
        JarvisVisualState.THINKING -> JarvisIndigo
        JarvisVisualState.PROCESSING -> StatusAmber
        JarvisVisualState.IDLE -> jarvisColors.electricAccent
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(jarvisColors.glassSurface)
            .border(1.dp, jarvisColors.glassBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(38.dp)) {
            val slotWidth = size.width / barCount
            val barWidth = (slotWidth * 0.52f).coerceAtLeast(3.dp.toPx())
            val centerY = size.height / 2f
            val midIdx = (barCount - 1) / 2f

            for (i in 0 until barCount) {
                val distFromCenter = kotlin.math.abs(i - midIdx) / midIdx.coerceAtLeast(1f)
                val envelope = (1f - distFromCenter * 0.55f).coerceIn(0.25f, 1f)
                val harmonic = (sin(phase + i * 0.55f) + 1f) * 0.5f
                val amplitude = (0.14f + rmsNormalized * envelope * (0.35f + 0.65f * harmonic))
                    .coerceIn(0.12f, 1f)
                val barHeight = size.height * amplitude
                val x = i * slotWidth + (slotWidth - barWidth) / 2f
                drawRoundRect(
                    color = waveColor.copy(alpha = 0.55f + 0.45f * amplitude),
                    topLeft = Offset(x, centerY - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}
