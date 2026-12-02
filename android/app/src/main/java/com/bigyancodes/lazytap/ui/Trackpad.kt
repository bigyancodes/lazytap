package com.bigyancodes.lazytap.ui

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

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(sensitivity, invertScroll) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val startedAt = System.currentTimeMillis()
                    var maxFingers = 1
                    var travelled = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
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
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Trackpad\n\nTap = click · Two-finger tap = right click\nTwo-finger drag = scroll",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
    }
}
