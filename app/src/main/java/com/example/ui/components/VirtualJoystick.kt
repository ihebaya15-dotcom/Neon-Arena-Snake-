package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.TextSecondary
import kotlin.math.hypot

/**
 * Multi-touch arena control surface:
 * - First unconsumed finger spawns the floating Virtual Joystick anywhere on screen.
 * - While holding the joystick (or even after lifting the joystick finger while holding),
 *   a second finger placed anywhere on the screen activates continuous press-and-hold boost
 *   and dynamically renders the glowing Boost icon directly under the second thumb.
 */
@Composable
fun VirtualJoystick(
    accentColor: Color,
    isBoostActive: Boolean,
    canBoost: Boolean,
    showMinLengthWarning: Boolean,
    onVectorChanged: (x: Float, y: Float) -> Unit,
    onSecondFingerBoostChanged: (held: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxRadiusPx = with(LocalDensity.current) { 58.dp.toPx() }
    val currentOnVectorChanged by rememberUpdatedState(onVectorChanged)
    val currentOnSecondFingerBoostChanged by rememberUpdatedState(onSecondFingerBoostChanged)

    var isActive by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var hasUsedOnce by remember { mutableStateOf(false) }

    var isSecondFingerBoostActive by remember { mutableStateOf(false) }
    var boostTouchPosition by remember { mutableStateOf(Offset.Zero) }
    var hasBoostTouchPosition by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("virtual_joystick_area")
            .pointerInput(maxRadiusPx) {
                awaitPointerEventScope {
                    var joystickPointerId: PointerId? = null
                    var boostPointerId: PointerId? = null

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)

                            // 1. Track active joystick pointer
                            val activeJoyId = joystickPointerId
                            if (activeJoyId != null) {
                                val joyChange = event.changes.firstOrNull { it.id == activeJoyId }
                                if (joyChange == null || !joyChange.pressed) {
                                    joystickPointerId = null
                                    isActive = false
                                    knobOffset = Offset.Zero
                                    currentOnVectorChanged(0f, 0f)
                                } else {
                                    val delta = joyChange.position - origin
                                    val distance = hypot(delta.x, delta.y)
                                    val clampedDelta = if (distance > maxRadiusPx && distance > 0.001f) {
                                        delta * (maxRadiusPx / distance)
                                    } else {
                                        delta
                                    }
                                    knobOffset = clampedDelta
                                    val normX = (clampedDelta.x / maxRadiusPx).coerceIn(-1f, 1f)
                                    val normY = (clampedDelta.y / maxRadiusPx).coerceIn(-1f, 1f)
                                    currentOnVectorChanged(normX, normY)
                                    joyChange.consume()
                                }
                            }

                            // 2. Track active second-finger boost pointer independently
                            val activeBoostId = boostPointerId
                            if (activeBoostId != null) {
                                val boostChange = event.changes.firstOrNull { it.id == activeBoostId }
                                if (boostChange == null || !boostChange.pressed) {
                                    boostPointerId = null
                                    isSecondFingerBoostActive = false
                                    currentOnSecondFingerBoostChanged(false)
                                } else {
                                    boostTouchPosition = boostChange.position
                                    boostChange.consume()
                                }
                            }

                            // 3. Assign any newly pressed, unconsumed pointers
                            event.changes.forEach { change ->
                                if (change.changedToDown() && !change.isConsumed) {
                                    if (joystickPointerId == null) {
                                        joystickPointerId = change.id
                                        hasUsedOnce = true
                                        isActive = true
                                        origin = change.position
                                        knobOffset = Offset.Zero
                                        currentOnVectorChanged(0f, 0f)
                                        change.consume()
                                    } else if (boostPointerId == null) {
                                        boostPointerId = change.id
                                        hasUsedOnce = true
                                        boostTouchPosition = change.position
                                        hasBoostTouchPosition = true
                                        isSecondFingerBoostActive = true
                                        currentOnSecondFingerBoostChanged(true)
                                        change.consume()
                                    }
                                }
                            }
                        }
                    } finally {
                        isActive = false
                        knobOffset = Offset.Zero
                        isSecondFingerBoostActive = false
                        currentOnVectorChanged(0f, 0f)
                        currentOnSecondFingerBoostChanged(false)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!isActive) return@Canvas

            val knobCenter = origin + knobOffset

            // Outer glowing ring
            drawCircle(
                color = accentColor.copy(alpha = 0.12f),
                radius = maxRadiusPx + 10f,
                center = origin,
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.48f),
                radius = maxRadiusPx,
                center = origin,
                style = Stroke(width = 3.dp.toPx()),
            )

            // Center anchor dot
            drawCircle(
                color = accentColor.copy(alpha = 0.45f),
                radius = 5.dp.toPx(),
                center = origin,
            )

            // Tether line from origin to thumb knob
            if (knobOffset.getDistance() > 4f) {
                drawLine(
                    color = accentColor.copy(alpha = 0.65f),
                    start = origin,
                    end = knobCenter,
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Thumbstick glow + solid neon cap
            drawCircle(
                color = accentColor.copy(alpha = 0.35f),
                radius = 28.dp.toPx(),
                center = knobCenter,
            )
            drawCircle(
                color = accentColor,
                radius = 19.dp.toPx(),
                center = knobCenter,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = 8.dp.toPx(),
                center = knobCenter,
            )
        }

        // Dynamic Boost Icon that appears directly under the player's second thumb
        FloatingBoostThumbIndicator(
            visible = isSecondFingerBoostActive || (showMinLengthWarning && hasBoostTouchPosition),
            touchPosition = boostTouchPosition,
            isBoostActive = isBoostActive,
            canBoost = canBoost,
            showMinLengthWarning = showMinLengthWarning,
            accentColor = accentColor,
            modifier = Modifier.align(AbsoluteAlignment.TopLeft),
        )

        AnimatedVisibility(
            visible = !isActive && !hasUsedOnce,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp)
                .padding(bottom = 128.dp),
        ) {
            Text(
                text = stringResource(R.string.joystick_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
            )
        }
    }
}
