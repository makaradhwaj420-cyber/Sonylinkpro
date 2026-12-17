package com.thelensstory.sonylinkpro.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Apple Siri-Style Glowing Blue & Pink Animated Wake Overlay.
 * Features a glowing neon blue/pink/cyan screen-edge aura, floating fluid Siri orb
 * reacting live to microphone voice amplitude, and "How can I help you?" popup.
 */
@Composable
fun SiriWakeOverlay(
    visible: Boolean,
    promptText: String,
    heardText: String,
    amplitude: Float,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(220)) + scaleIn(initialScale = 0.88f, animationSpec = tween(260)),
        exit = fadeOut(animationSpec = tween(260)) + scaleOut(targetScale = 0.92f, animationSpec = tween(240))
    ) {
        val infinite = rememberInfiniteTransition(label = "siriOrb")
        val phase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        val pulse by infinite.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )

        val smoothAmp by animateFloatAsState(
            targetValue = amplitude.coerceIn(0.08f, 1f),
            animationSpec = tween(durationMillis = 90),
            label = "amp"
        )

        val siriBlue = Color(0xFF2563EB)
        val siriCyan = Color(0xFF38BDF8)
        val siriPink = Color(0xFFEC4899)
        val siriViolet = Color(0xFFA855F7)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x6604060D))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            // 1. Glowing Blue + Pink Screen-Edge Aura (Apple Intelligence / Siri Style!)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = (10f + smoothAmp * 14f).dp.toPx()
                val edgeBrush = Brush.sweepGradient(
                    colors = listOf(siriBlue, siriPink, siriCyan, siriViolet, siriPink, siriBlue),
                    center = Offset(size.width / 2f, size.height / 2f)
                )
                drawRect(
                    brush = edgeBrush,
                    style = Stroke(width = strokeW)
                )
                // Soft inner blue/pink glow at bottom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            siriBlue.copy(alpha = 0.34f + smoothAmp * 0.2f),
                            siriPink.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height * 0.84f),
                        radius = size.width * 0.72f
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width / 2f, size.height * 0.84f)
                )
            }

            // 2. Floating Glass Popup Card with Glowing Blue + Pink Animated Orb
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 72.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xEE0B1022))
                    .border(
                        width = 1.8.dp,
                        brush = Brush.linearGradient(listOf(siriCyan, siriBlue, siriPink, siriViolet)),
                        shape = RoundedCornerShape(28.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Animated Siri Orb Canvas (Blue core + Pink & Cyan swirling ribbons)
                Box(
                    modifier = Modifier.size(96.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val baseR = size.minDimension * 0.36f * pulse * (1f + smoothAmp * 0.18f)

                        // Outer neon halo (blue + pink)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    siriBlue.copy(alpha = 0.65f),
                                    siriPink.copy(alpha = 0.42f),
                                    Color.Transparent
                                ),
                                center = Offset(cx, cy),
                                radius = baseR * 1.65f
                            ),
                            radius = baseR * 1.65f,
                            center = Offset(cx, cy)
                        )

                        // Glowing electric blue inner sphere
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF93C5FD),
                                    siriBlue,
                                    Color(0xFF1E1B4B)
                                ),
                                center = Offset(cx - baseR * 0.2f, cy - baseR * 0.2f),
                                radius = baseR
                            ),
                            radius = baseR,
                            center = Offset(cx, cy)
                        )

                        // Flowing Pink & Cyan Siri Energy Ribbons inside the orb
                        val ribbonColors = listOf(siriPink, siriCyan, Color(0xFFF472B6))
                        ribbonColors.forEachIndexed { idx, color ->
                            val path = Path()
                            val shift = phase * (1.2f + idx * 0.45f) + idx * 1.9f
                            val waveAmp = baseR * (0.28f + smoothAmp * 0.34f)
                            val steps = 40
                            for (s in 0..steps) {
                                val t = s.toFloat() / steps
                                val x = cx - baseR * 0.85f + t * baseR * 1.7f
                                val envelope = sin(t * PI).toFloat()
                                val y = cy + sin(t * 2.6 * PI + shift).toFloat() * waveAmp * envelope
                                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(
                                path = path,
                                color = color.copy(alpha = 0.88f),
                                style = Stroke(width = (3.2f - idx * 0.5f).dp.toPx(), cap = StrokeCap.Round)
                            )
                        }

                        // Orbiting pink + cyan glowing rim ring
                        val ox = cx + cos(phase) * baseR * 0.92f
                        val oy = cy + sin(phase) * baseR * 0.92f
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(siriCyan, siriPink, siriBlue, siriViolet, siriCyan),
                                center = Offset(cx, cy)
                            ),
                            radius = baseR * 1.02f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.4.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = 3.5.dp.toPx(),
                            center = Offset(ox, oy)
                        )
                    }
                }

                // "HEY SONY AI" Pill Badge
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(listOf(siriBlue.copy(alpha = 0.35f), siriPink.copy(alpha = 0.35f)))
                        )
                        .border(1.dp, siriPink.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "HEY SONY AI",
                        color = Color(0xFFE0F2FE),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                }

                // Main Assistant Reply ("How can I help you?")
                Text(
                    text = promptText,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                // Live heard phrase or command hint
                Text(
                    text = if (heardText.startsWith("Hearing:") || heardText.startsWith("Heard:")) {
                        heardText
                    } else {
                        "Try: \"Click photo\" • \"Start video\" • \"Stop video\" • \"Zoom in\""
                    },
                    color = Color(0xFF93C5FD),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
