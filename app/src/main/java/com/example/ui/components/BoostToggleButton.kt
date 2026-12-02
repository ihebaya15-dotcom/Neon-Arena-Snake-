package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.HudGlassSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Dynamic neon boost icon that appears directly beneath the player's second thumb
 * whenever they press anywhere on screen while steering, and disappears on release.
 */
@Composable
fun FloatingBoostThumbIndicator(
    visible: Boolean,
    touchPosition: Offset,
    isBoostActive: Boolean,
    canBoost: Boolean,
    showMinLengthWarning: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val badgeSize = 80.dp
    val badgeRadiusPx = with(LocalDensity.current) { (badgeSize / 2).toPx() }

    val infiniteTransition = rememberInfiniteTransition(label = "boost_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(480),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "boost_glow_alpha",
    )

    val scale by animateFloatAsState(
        targetValue = if (isBoostActive) 1.08f else 1.0f,
        animationSpec = spring(),
        label = "boost_scale",
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            showMinLengthWarning -> DangerCrimson
            isBoostActive -> accentColor
            canBoost -> accentColor.copy(alpha = 0.55f)
            else -> TextSecondary.copy(alpha = 0.35f)
        },
        label = "boost_border_color",
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            showMinLengthWarning -> DangerCrimson.copy(alpha = 0.28f)
            isBoostActive -> accentColor.copy(alpha = 0.30f)
            else -> HudGlassSurface
        },
        label = "boost_bg_color",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.7f, animationSpec = spring()),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.75f),
        modifier = modifier
            .absoluteOffset {
                IntOffset(
                    x = (touchPosition.x - badgeRadiusPx).roundToInt(),
                    y = (touchPosition.y - badgeRadiusPx).roundToInt(),
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(badgeSize)
                .scale(scale)
                .drawBehind {
                    if (isBoostActive) {
                        drawCircle(
                            color = accentColor.copy(alpha = pulseAlpha),
                            radius = size.minDimension * 0.72f,
                        )
                    } else if (showMinLengthWarning) {
                        drawCircle(
                            color = DangerCrimson.copy(alpha = 0.45f),
                            radius = size.minDimension * 0.68f,
                        )
                    }
                }
                .clip(CircleShape)
                .background(containerColor)
                .border(
                    width = if (isBoostActive) 2.5.dp else 1.5.dp,
                    color = borderColor,
                    shape = CircleShape,
                )
                .testTag("boost_toggle_button"),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (showMinLengthWarning) Icons.Rounded.WarningAmber else Icons.Rounded.Bolt,
                    contentDescription = stringResource(R.string.boost_label),
                    tint = when {
                        showMinLengthWarning -> DangerCrimson
                        isBoostActive -> Color.White
                        canBoost -> accentColor
                        else -> TextSecondary.copy(alpha = 0.65f)
                    },
                    modifier = Modifier.size(30.dp),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        showMinLengthWarning -> stringResource(R.string.boost_min_length_warning)
                        isBoostActive -> stringResource(R.string.boost_active_label)
                        else -> stringResource(R.string.boost_label)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        showMinLengthWarning -> TextPrimary
                        isBoostActive -> Color.White
                        canBoost -> TextPrimary
                        else -> TextSecondary.copy(alpha = 0.65f)
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
