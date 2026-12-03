package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CyberWhiteTextPrimary
import com.example.ui.theme.LocalIsWhiteHub
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.forHubContentOnFill
import com.example.ui.theme.forHubText

@Composable
fun SettingsOverlay(
    isSoundEnabled: Boolean,
    isHapticsEnabled: Boolean,
    isWhiteHubEnabled: Boolean,
    accentColor: Color,
    secondaryAccentColor: Color,
    onToggleSound: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleWhiteHub: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)

    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    val readableSecondary = secondaryAccentColor.forHubText(isWhiteHub)
    val scrimColor by animateColorAsState(
        targetValue = if (isWhiteHub) {
            CyberWhiteTextPrimary.copy(alpha = 0.36f)
        } else {
            SpaceObsidian.copy(alpha = 0.84f)
        },
        label = "settings_scrim",
    )
    val modalTopSurface by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        label = "settings_modal_top",
    )
    val modalBottomSurface by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surfaceVariant,
        label = "settings_modal_bottom",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(scrimColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("settings_overlay"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(modalTopSurface, modalBottomSurface),
                    ),
                )
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(accentColor.copy(alpha = 0.85f), secondaryAccentColor.copy(alpha = 0.65f)),
                    ),
                    shape = RoundedCornerShape(28.dp),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(accentColor.copy(alpha = 0.25f), secondaryAccentColor.copy(alpha = 0.18f)),
                                ),
                            )
                            .border(1.dp, accentColor.copy(alpha = 0.65f), CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = readableAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_overlay_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .testTag("close_settings_overlay_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.settings_overlay_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(18.dp))

            SettingsToggleCard(
                title = stringResource(R.string.settings_theme_title),
                description = stringResource(R.string.settings_theme_desc),
                statusLabel = stringResource(
                    if (isWhiteHubEnabled) R.string.settings_theme_white else R.string.settings_theme_dark,
                ),
                icon = if (isWhiteHubEnabled) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                checked = isWhiteHubEnabled,
                accentColor = accentColor,
                readableAccent = readableAccent,
                onToggle = onToggleWhiteHub,
                cardTag = "settings_theme_card",
                switchTag = "settings_theme_switch",
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingsToggleCard(
                title = stringResource(R.string.settings_sound_title),
                description = stringResource(R.string.settings_sound_desc),
                statusLabel = stringResource(
                    if (isSoundEnabled) R.string.settings_status_on else R.string.settings_status_off,
                ),
                icon = if (isSoundEnabled) {
                    Icons.AutoMirrored.Rounded.VolumeUp
                } else {
                    Icons.AutoMirrored.Rounded.VolumeOff
                },
                checked = isSoundEnabled,
                accentColor = accentColor,
                readableAccent = readableAccent,
                onToggle = onToggleSound,
                cardTag = "settings_sound_card",
                switchTag = "settings_sound_switch",
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingsToggleCard(
                title = stringResource(R.string.settings_haptics_title),
                description = stringResource(R.string.settings_haptics_desc),
                statusLabel = stringResource(
                    if (isHapticsEnabled) R.string.settings_status_on else R.string.settings_status_off,
                ),
                icon = Icons.Rounded.Vibration,
                checked = isHapticsEnabled,
                accentColor = secondaryAccentColor,
                readableAccent = readableSecondary,
                onToggle = onToggleHaptics,
                cardTag = "settings_haptics_card",
                switchTag = "settings_haptics_switch",
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = accentColor.forHubContentOnFill(),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_done_button),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleCard(
    title: String,
    description: String,
    statusLabel: String,
    icon: ImageVector,
    checked: Boolean,
    accentColor: Color,
    readableAccent: Color,
    onToggle: () -> Unit,
    cardTag: String,
    switchTag: String,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val scale by animateFloatAsState(
        targetValue = if (checked) 1.01f else 1.0f,
        animationSpec = spring(),
        label = "settings_card_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (checked) {
            accentColor.copy(alpha = if (isWhiteHub) 0.16f else 0.14f)
        } else {
            MaterialTheme.colorScheme.background.copy(alpha = if (isWhiteHub) 0.80f else 0.60f)
        },
        label = "settings_card_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.85f) else MaterialTheme.colorScheme.outline,
        label = "settings_card_border",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .border(width = if (checked) 1.6.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = accentColor),
                onClick = onToggle,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(cardTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        if (checked) accentColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .border(
                        1.dp,
                        if (checked) accentColor.copy(alpha = 0.70f) else MaterialTheme.colorScheme.outline,
                        CircleShape,
                    ),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                        color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (checked) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = accentColor.forHubContentOnFill(),
                checkedTrackColor = accentColor,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ),
            modifier = Modifier.testTag(switchTag),
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsOverlayWhitePreview() {
    NeonSnakeTheme(isWhiteHub = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            SettingsOverlay(
                isSoundEnabled = true,
                isHapticsEnabled = true,
                isWhiteHubEnabled = true,
                accentColor = NeonCyan,
                secondaryAccentColor = PlasmaMagenta,
                onToggleSound = {},
                onToggleHaptics = {},
                onToggleWhiteHub = {},
                onDismiss = {},
            )
        }
    }
}
