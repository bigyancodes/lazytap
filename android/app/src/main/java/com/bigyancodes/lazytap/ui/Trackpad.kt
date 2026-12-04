package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bigyancodes.lazytap.net.Remote
import kotlin.math.abs

/** Wheel units sent per pixel of two-finger movement. */
private const val SCROLL_FACTOR = 1.5f

/** Taps longer than this aren't treated as clicks. */
private const val TAP_MAX_MS = 280L

/**
 * Laptop-style trackpad.
 *
 * - 1 finger drag  → move cursor (faster swipes move further)
 * - 1 finger tap   → left click
 * - 2 finger drag  → scroll (natural direction, like a touchscreen)
 * - 2 finger tap   → right click
 */
@Composable
fun Trackpad(
    client: Remote,
    sensitivity: Float,
    invertScroll: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var showHint by rememberSaveable { mutableStateOf(true) }
    var touchPoint by remember { mutableStateOf<Offset?>(null) }

    val padBase = MaterialTheme.colorScheme.surface
    val padGlow = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(32.dp))
            .background(Brush.radialGradient(listOf(padGlow, padBase), radius = 800f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(32.dp))
            .semantics { contentDescription = "Trackpad. Move one finger to move the cursor. Use two fingers to scroll." }
            .pointerInput(sensitivity, invertScroll) {
                try {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touchPoint = down.position
                    showHint = false
                    val startedAt = System.currentTimeMillis()
                    var maxFingers = 1
                    var travelled = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) { touchPoint = null; break }
                        touchPoint = pressed.first().position
                        maxFingers = maxOf(maxFingers, pressed.size)

                        if (pressed.size == 1) {
                            val change = pressed.first()
                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                val distance = delta.getDistance()
                                travelled += distance
                                // Once a second finger has touched, don't move the cursor for the rest of the gesture.
                                if (maxFingers == 1) {
                                    val gain = sensitivity * (1f + (distance / 14f).coerceAtMost(2.5f))
                                    client.move(delta.x * gain, delta.y * gain)
                                }
                                change.consume()
                            }
                        } else {
                            val dy = pressed.map { it.positionChange().y }.average().toFloat()
                            if (dy != 0f) {
                                travelled += abs(dy)
                                client.scroll(dy * SCROLL_FACTOR * if (invertScroll) -1f else 1f)
                            }
                            pressed.forEach { it.consume() }
                        }
                    }

                    val duration = System.currentTimeMillis() - startedAt
                    if (travelled < touchSlop && duration < TAP_MAX_MS) {
                        client.command(if (maxFingers >= 2) "CLICK R" else "CLICK L")
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                } finally {
                    touchPoint = null
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            drawCircle(accent.copy(alpha = 0.045f), radius = minOf(size.width, size.height) * 0.34f, center = center, style = Stroke(1.dp.toPx()))
            touchPoint?.let { point ->
                drawCircle(accent.copy(alpha = 0.1f), radius = 28.dp.toPx(), center = point)
                drawCircle(accent.copy(alpha = 0.35f), radius = 7.dp.toPx(), center = point)
            }
        }
        AnimatedVisibility(visible = showHint, exit = fadeOut()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(24.dp)) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { LtIcon(LtSymbol.Pointer, size = 30.dp) }
                }
                Text("Where would you like to go?", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text("Move one finger · Scroll with two", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}
