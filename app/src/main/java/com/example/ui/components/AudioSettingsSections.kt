package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.audio.AudioCategory
import com.example.game.audio.AudioScene
import com.example.game.audio.MusicTrack
import com.example.ui.theme.LocalIsWhiteHub
import kotlin.math.roundToInt

@Composable
internal fun MusicLibrarySection(
    hubMusicTrack: MusicTrack,
    arenaMusicTrack: MusicTrack,
    playlistTrackIds: Set<String>,
    isPlaylistAutoAdvance: Boolean,
    isMusicEnabled: Boolean,
    accentColor: Color,
    secondaryAccentColor: Color,
    readableAccent: Color,
    readableSecondary: Color,
    onSelectHubTrack: (MusicTrack) -> Unit,
    onSelectArenaTrack: (MusicTrack) -> Unit,
    onToggleTrackInPlaylist: (MusicTrack) -> Unit,
    onTogglePlaylistAutoAdvance: () -> Unit,
    onSkipToNextTrack: (AudioScene) -> Unit,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    var editingScene by rememberSaveable { mutableStateOf(AudioScene.HUB) }
    val activeSelectedTrack = if (editingScene == AudioScene.HUB) hubMusicTrack else arenaMusicTrack
    val containerBg = MaterialTheme.colorScheme.background.copy(alpha = if (isWhiteHub) 0.84f else 0.54f)
    val containerBorder = if (isMusicEnabled) {
        secondaryAccentColor.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outline
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(containerBg)
            .border(1.dp, containerBorder, RoundedCornerShape(20.dp))
            .padding(14.dp)
            .testTag("settings_music_library_card"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(secondaryAccentColor.copy(alpha = 0.18f))
                    .border(1.dp, secondaryAccentColor.copy(alpha = 0.55f), CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = readableSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_music_library_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_music_library_hint),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Hub / Arena cross-fade target selector
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SceneTargetChip(
                label = stringResource(R.string.music_target_hub),
                selected = editingScene == AudioScene.HUB,
                accentColor = accentColor,
                readableAccent = readableAccent,
                onClick = { editingScene = AudioScene.HUB },
                tag = "settings_music_tab_hub",
                modifier = Modifier.weight(1f),
            )
            SceneTargetChip(
                label = stringResource(R.string.music_target_arena),
                selected = editingScene == AudioScene.ARENA,
                accentColor = secondaryAccentColor,
                readableAccent = readableSecondary,
                onClick = { editingScene = AudioScene.ARENA },
                tag = "settings_music_tab_arena",
                modifier = Modifier.weight(1f),
            )
        }

        // Playlist auto-advance & skip controls
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isPlaylistAutoAdvance) {
                            secondaryAccentColor.copy(alpha = if (isWhiteHub) 0.16f else 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                        },
                    )
                    .border(
                        1.dp,
                        if (isPlaylistAutoAdvance) secondaryAccentColor.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, color = secondaryAccentColor),
                        onClick = onTogglePlaylistAutoAdvance,
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("settings_playlist_auto_advance_chip"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = if (isPlaylistAutoAdvance) readableSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.music_playlist_auto_advance, playlistTrackIds.size),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                    color = if (isPlaylistAutoAdvance) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = if (isWhiteHub) 0.15f else 0.14f))
                    .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, color = accentColor),
                        onClick = { onSkipToNextTrack(editingScene) },
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("settings_playlist_next_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = readableAccent,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = stringResource(R.string.music_playlist_next),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                    color = readableAccent,
                )
            }
        }

        MusicTrack.entries.forEach { track ->
            val isSelectedForEditingScene = track == activeSelectedTrack
            val isHubTrack = track == hubMusicTrack
            val isArenaTrack = track == arenaMusicTrack
            val isInPlaylist = track.id in playlistTrackIds
            val isActivelyPlaying = isHubTrack && isMusicEnabled
            val rowAccent = if (editingScene == AudioScene.HUB) accentColor else secondaryAccentColor
            val readableRowAccent = if (editingScene == AudioScene.HUB) readableAccent else readableSecondary

            val rowBg by animateColorAsState(
                targetValue = if (isSelectedForEditingScene) {
                    rowAccent.copy(alpha = if (isWhiteHub) 0.16f else 0.15f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = if (isWhiteHub) 0.72f else 0.45f)
                },
                label = "music_track_bg_${track.id}",
            )
            val rowBorder by animateColorAsState(
                targetValue = if (isSelectedForEditingScene) {
                    rowAccent.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.70f)
                },
                label = "music_track_border_${track.id}",
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(rowBg)
                    .border(
                        width = if (isSelectedForEditingScene) 1.5.dp else 1.dp,
                        color = rowBorder,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, color = rowAccent),
                        onClick = {
                            if (editingScene == AudioScene.HUB) {
                                onSelectHubTrack(track)
                            } else {
                                onSelectArenaTrack(track)
                            }
                        },
                    )
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                    .testTag("settings_music_track_${track.id}"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelectedForEditingScene) {
                                rowAccent.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .border(
                            1.dp,
                            if (isSelectedForEditingScene) rowAccent.copy(alpha = 0.72f) else MaterialTheme.colorScheme.outline,
                            CircleShape,
                        ),
                ) {
                    Icon(
                        imageVector = if (isActivelyPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = if (isSelectedForEditingScene) readableRowAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = stringResource(track.titleResId),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelectedForEditingScene) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = if (isSelectedForEditingScene) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.bpmLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = if (isSelectedForEditingScene) readableRowAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelectedForEditingScene) {
                                        rowAccent.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                                    },
                                )
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }

                    Text(
                        text = stringResource(track.subtitleResId),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (isHubTrack || isArenaTrack) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isHubTrack) {
                                SceneAssignmentTag(
                                    label = stringResource(R.string.music_badge_hub),
                                    color = accentColor,
                                    readableColor = readableAccent,
                                )
                            }
                            if (isArenaTrack) {
                                SceneAssignmentTag(
                                    label = stringResource(R.string.music_badge_arena),
                                    color = secondaryAccentColor,
                                    readableColor = readableSecondary,
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = { onToggleTrackInPlaylist(track) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_playlist_toggle_${track.id}"),
                ) {
                    Icon(
                        imageVector = if (isInPlaylist) {
                            Icons.AutoMirrored.Rounded.PlaylistAddCheck
                        } else {
                            Icons.AutoMirrored.Rounded.PlaylistAdd
                        },
                        contentDescription = stringResource(R.string.music_cd_toggle_playlist),
                        tint = if (isInPlaylist) readableSecondary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp),
                    )
                }

                Icon(
                    imageVector = if (isSelectedForEditingScene) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelectedForEditingScene) readableRowAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SceneTargetChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    readableAccent: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val bg by animateColorAsState(
        targetValue = if (selected) {
            accentColor.copy(alpha = if (isWhiteHub) 0.18f else 0.20f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
        },
        label = "scene_target_bg_$tag",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accentColor.copy(alpha = 0.85f) else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = accentColor),
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(tag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SceneAssignmentTag(
    label: String,
    color: Color,
    readableColor: Color,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
        color = readableColor,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun AudioMixerSection(
    isSoundEnabled: Boolean,
    isMusicEnabled: Boolean,
    uiClicksVolume: Float,
    gameEventsVolume: Float,
    backgroundMusicVolume: Float,
    accentColor: Color,
    secondaryAccentColor: Color,
    readableAccent: Color,
    readableSecondary: Color,
    onVolumeChange: (AudioCategory, Float) -> Unit,
    onVolumeCommit: (AudioCategory) -> Unit,
    onResetVolumes: () -> Unit,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val containerBg = MaterialTheme.colorScheme.background.copy(alpha = if (isWhiteHub) 0.84f else 0.54f)
    val isCustomVolume =
        uiClicksVolume < 0.99f || gameEventsVolume < 0.99f || backgroundMusicVolume < 0.99f

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(containerBg)
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(14.dp)
            .testTag("settings_audio_mixer_card"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.18f))
                    .border(1.dp, accentColor.copy(alpha = 0.55f), CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Equalizer,
                    contentDescription = null,
                    tint = readableAccent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_audio_mixer_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_audio_mixer_hint),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = onResetVolumes,
                enabled = isCustomVolume,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("settings_audio_reset_button"),
            ) {
                Text(
                    text = stringResource(R.string.settings_audio_reset),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isCustomVolume) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                )
            }
        }

        AudioCategorySliderRow(
            label = stringResource(R.string.settings_volume_ui_clicks),
            icon = Icons.Rounded.TouchApp,
            volume = uiClicksVolume,
            isCategoryActive = isSoundEnabled,
            accentColor = accentColor,
            readableAccent = readableAccent,
            onValueChange = { onVolumeChange(AudioCategory.UI_CLICKS, it) },
            onValueChangeFinished = { onVolumeCommit(AudioCategory.UI_CLICKS) },
            sliderTag = "settings_slider_ui_clicks",
            percentTag = "settings_volume_percent_ui_clicks",
        )

        AudioCategorySliderRow(
            label = stringResource(R.string.settings_volume_game_events),
            icon = Icons.Rounded.SportsEsports,
            volume = gameEventsVolume,
            isCategoryActive = isSoundEnabled,
            accentColor = accentColor,
            readableAccent = readableAccent,
            onValueChange = { onVolumeChange(AudioCategory.GAME_EVENTS, it) },
            onValueChangeFinished = { onVolumeCommit(AudioCategory.GAME_EVENTS) },
            sliderTag = "settings_slider_game_events",
            percentTag = "settings_volume_percent_game_events",
        )

        AudioCategorySliderRow(
            label = stringResource(R.string.settings_volume_background_music),
            icon = Icons.Rounded.MusicNote,
            volume = backgroundMusicVolume,
            isCategoryActive = isMusicEnabled,
            accentColor = secondaryAccentColor,
            readableAccent = readableSecondary,
            onValueChange = { onVolumeChange(AudioCategory.BACKGROUND_MUSIC, it) },
            onValueChangeFinished = { onVolumeCommit(AudioCategory.BACKGROUND_MUSIC) },
            sliderTag = "settings_slider_background_music",
            percentTag = "settings_volume_percent_background_music",
        )
    }
}

@Composable
private fun AudioCategorySliderRow(
    label: String,
    icon: ImageVector,
    volume: Float,
    isCategoryActive: Boolean,
    accentColor: Color,
    readableAccent: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    sliderTag: String,
    percentTag: String,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val percent = (volume.coerceIn(0f, 1f) * 100f).roundToInt()
    val effectiveAccent = if (isCategoryActive) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val effectiveReadable = if (isCategoryActive) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                MaterialTheme.colorScheme.surface.copy(alpha = if (isWhiteHub) 0.72f else 0.42f),
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp),
            )
            .alpha(if (isCategoryActive) 1f else 0.68f)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = effectiveReadable,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(R.string.settings_volume_percent, percent),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = effectiveReadable,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(effectiveAccent.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag(percentTag),
            )
        }

        Slider(
            value = volume.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = effectiveAccent,
                activeTrackColor = effectiveAccent,
                inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag(sliderTag),
        )
    }
}
