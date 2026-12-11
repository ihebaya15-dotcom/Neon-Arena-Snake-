package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.model.ActiveBoosterState
import com.example.game.model.ArenaBoosterType
import com.example.game.model.ArenaHudSnapshot
import com.example.game.model.BotMapBlip
import com.example.game.model.LeaderboardEntry
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.HudBorderStroke
import com.example.ui.theme.HudGlassSurface
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarGold
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ToxicLime
import kotlin.math.ceil
import kotlinx.coroutines.delay

internal fun resolvePlayerRank(snapshot: ArenaHudSnapshot): Int? =
    snapshot.topThree.firstOrNull { it.isPlayer }?.rank ?: snapshot.playerRankEntry?.rank

internal fun computeRankDelta(previousRank: Int?, currentRank: Int?): Int =
    if (previousRank != null && currentRank != null && previousRank > 0 && currentRank > 0) {
        previousRank - currentRank
    } else {
        0
    }

@Composable
fun GameHud(
    snapshot: ArenaHudSnapshot,
    accentColor: Color,
    onPauseGame: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hudTransition = rememberInfiniteTransition(label = "hud_glow_pulse")
    val glowPulse by hudTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hud_glow_pulse_value",
    )

    val scoreBorderAlpha by animateFloatAsState(
        targetValue = if (snapshot.isBoostActive) 0.78f else 0.40f,
        animationSpec = tween(durationMillis = 240),
        label = "hud_score_border_alpha",
    )
    val scoreBorderColor by animateColorAsState(
        targetValue = accentColor.copy(alpha = scoreBorderAlpha * glowPulse),
        animationSpec = tween(durationMillis = 220),
        label = "hud_score_border_color",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onPauseGame,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(HudGlassSurface)
                            .border(
                                width = 1.dp,
                                color = accentColor.copy(alpha = 0.28f + 0.22f * glowPulse),
                                shape = CircleShape,
                            )
                            .testTag("pause_game_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = stringResource(R.string.cd_pause_game),
                            tint = TextPrimary,
                        )
                    }

                    // Compact Score, Length & Eliminations Card with boost-responsive pulsing glow
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        accentColor.copy(
                                            alpha = if (snapshot.isBoostActive) 0.16f * glowPulse else 0.08f * glowPulse,
                                        ),
                                        HudGlassSurface,
                                    ),
                                ),
                            )
                            .border(
                                width = if (snapshot.isBoostActive) 1.4.dp else 1.dp,
                                color = scoreBorderColor,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("hud_score_card"),
                    ) {
                        HudMetric(
                            label = stringResource(R.string.hud_score_label),
                            value = snapshot.score.toString(),
                            valueColor = accentColor,
                            tag = "hud_score_value",
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(24.dp)
                                .background(HudBorderStroke),
                        )
                        HudMetric(
                            label = stringResource(R.string.hud_length_label),
                            value = snapshot.length.toString(),
                            valueColor = TextPrimary,
                            tag = "hud_length_value",
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(24.dp)
                                .background(HudBorderStroke),
                        )
                        HudMetric(
                            label = stringResource(R.string.hud_kills_label),
                            value = snapshot.eliminationsCount.toString(),
                            valueColor = SolarGold,
                            tag = "hud_kills_value",
                        )
                    }
                }

                // Compact Top-3 Leaderboard Card with pulsing rank glow & smooth rank transitions
                if (snapshot.topThree.isNotEmpty()) {
                    LeaderboardCard(
                        topThree = snapshot.topThree,
                        playerRankEntry = snapshot.playerRankEntry,
                        playerRank = resolvePlayerRank(snapshot),
                        accentColor = accentColor,
                        glowPulse = glowPulse,
                    )
                }
            }

            // Top corner Mini-map + circular active booster timers tucked in the upper corner
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.animateContentSize(),
            ) {
                MiniMap(
                    playerX = snapshot.playerX,
                    playerY = snapshot.playerY,
                    playerAngleRadians = snapshot.playerAngleRadians,
                    accentColor = accentColor,
                    foodBlips = snapshot.foodBlips,
                    botBlips = snapshot.botBlips,
                    arenaWidth = snapshot.arenaWidth,
                    arenaHeight = snapshot.arenaHeight,
                    mapSize = 104.dp,
                )

                if (snapshot.activeBoosters.isNotEmpty()) {
                    ActiveBoostersRow(
                        activeBoosters = snapshot.activeBoosters,
                        glowPulse = glowPulse,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Kill Banner & Spawn Shield Status
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AnimatedVisibility(
                visible = snapshot.spawnProtectionRemainingSec > 0f,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(HudGlassSurface)
                        .border(
                            width = 1.dp,
                            color = NeonCyan.copy(alpha = 0.42f + 0.44f * glowPulse),
                            shape = RoundedCornerShape(14.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("spawn_shield_badge"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.hud_spawn_shield),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonCyan,
                    )
                }
            }

            val killEvent = snapshot.latestPlayerKill
            AnimatedVisibility(
                visible = killEvent != null,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
            ) {
                if (killEvent != null) {
                    val isLeaderBounty = killEvent.isLeaderBounty
                    val bannerColor = if (isLeaderBounty) SolarGold else ToxicLime
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bannerColor.copy(alpha = (if (isLeaderBounty) 0.24f else 0.20f) * (0.75f + 0.25f * glowPulse)))
                            .border(
                                width = if (isLeaderBounty) 1.3.dp else 1.dp,
                                color = bannerColor.copy(alpha = (if (isLeaderBounty) 0.62f else 0.54f) + 0.34f * glowPulse),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                            .testTag("kill_feed_banner"),
                    ) {
                        if (isLeaderBounty) {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEvents,
                                contentDescription = null,
                                tint = SolarGold,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("leader_bounty_icon"),
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isLeaderBounty) {
                                    R.string.hud_leader_bounty_banner
                                } else {
                                    R.string.hud_kill_banner
                                },
                                killEvent.victimName,
                                killEvent.rewardPoints,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = bannerColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveBoostersRow(
    activeBoosters: List<ActiveBoosterState>,
    glowPulse: Float,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .animateContentSize()
            .testTag("hud_active_boosters_row"),
    ) {
        activeBoosters.forEach { state ->
            key(state.type) {
                ActiveBoosterBadge(
                    state = state,
                    glowPulse = glowPulse,
                )
            }
        }
    }
}

@Composable
private fun ActiveBoosterBadge(
    state: ActiveBoosterState,
    glowPulse: Float,
) {
    val boosterColor = state.type.accentColor
    val highlightColor = state.type.glowHighlightColor
    val warningThreshold = if (state.type == ArenaBoosterType.PHASE_SHIFT) 1.0f else 2.2f
    val isExpiring = state.remainingSeconds <= warningThreshold
    val blinkTransition = rememberInfiniteTransition(label = "booster_blink_${state.type.name}")
    val blinkAlpha by blinkTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isExpiring) 0.42f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(250),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "booster_blink_alpha",
    )

    val labelText = when (state.type) {
        ArenaBoosterType.MAGNET -> stringResource(R.string.booster_magnet_label)
        ArenaBoosterType.SCORE_2X -> stringResource(R.string.booster_score_2x_label)
        ArenaBoosterType.FREE_TURBO -> stringResource(R.string.booster_free_turbo_label)
        ArenaBoosterType.PHASE_SHIFT -> stringResource(R.string.booster_phase_shift_label)
    }
    val icon = when (state.type) {
        ArenaBoosterType.MAGNET -> Icons.Rounded.AutoAwesome
        ArenaBoosterType.SCORE_2X -> Icons.Rounded.Star
        ArenaBoosterType.FREE_TURBO -> Icons.Rounded.Bolt
        ArenaBoosterType.PHASE_SHIFT -> Icons.Rounded.Waves
    }
    val secondsRemaining = ceil(state.remainingSeconds.toDouble()).toInt().coerceAtLeast(1)
    val progress = (state.remainingSeconds / state.totalSeconds).coerceIn(0f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .alpha(if (isExpiring) blinkAlpha else 1f)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        highlightColor.copy(alpha = 0.34f + 0.16f * glowPulse),
                        boosterColor.copy(alpha = 0.24f + 0.10f * glowPulse),
                    ),
                ),
            )
            .testTag("hud_booster_${state.type.name.lowercase()}"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 3.8.dp.toPx()
            val inset = strokePx * 0.5f + 1.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            // Subtle bright track ring
            drawArc(
                color = Color.White.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx),
            )

            // Outer neon glow behind active progress arc
            drawArc(
                color = boosterColor.copy(alpha = 0.55f),
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx + 2.dp.toPx(), cap = StrokeCap.Round),
            )

            // Gradually shrinking luminous neon timer arc
            drawArc(
                color = highlightColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = labelText,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.booster_timer_seconds, secondsRemaining),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = highlightColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun HudMetric(
    label: String,
    value: String,
    valueColor: Color,
    tag: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = TextSecondary,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 20.sp),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun LeaderboardCard(
    topThree: List<LeaderboardEntry>,
    playerRankEntry: LeaderboardEntry?,
    playerRank: Int?,
    accentColor: Color,
    glowPulse: Float,
) {
    var previousRank by remember { mutableStateOf(playerRank) }
    var lastDelta by remember { mutableIntStateOf(0) }
    var flashActive by remember { mutableStateOf(false) }

    LaunchedEffect(playerRank) {
        val delta = computeRankDelta(previousRank, playerRank)
        previousRank = playerRank
        if (delta != 0) {
            lastDelta = delta
            flashActive = true
            delay(850L)
            flashActive = false
        }
    }

    val isPlayerLeader = playerRank == 1
    val isPlayerTopThree = playerRank != null && playerRank in 1..3
    val targetBorderColor = when {
        flashActive && lastDelta > 0 -> ToxicLime
        flashActive && lastDelta < 0 -> DangerCrimson
        isPlayerLeader -> SolarGold
        isPlayerTopThree -> accentColor
        else -> HudBorderStroke
    }
    val animatedCardBorderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = tween(durationMillis = 280),
        label = "leaderboard_border_color",
    )
    val borderAlpha = when {
        flashActive -> 0.85f
        isPlayerLeader -> 0.45f + 0.48f * glowPulse
        isPlayerTopThree -> 0.32f + 0.34f * glowPulse
        else -> 0.30f
    }
    val rankBadgeScale by animateFloatAsState(
        targetValue = if (flashActive) 1.18f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "leaderboard_rank_badge_scale",
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .widthIn(min = 142.dp, max = 174.dp)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        (if (isPlayerLeader) SolarGold else accentColor).copy(
                            alpha = if (isPlayerLeader) 0.14f * glowPulse else if (isPlayerTopThree) 0.08f * glowPulse else 0.0f,
                        ),
                        HudGlassSurface.copy(alpha = 0.52f),
                    ),
                ),
            )
            .border(
                width = if (flashActive || isPlayerLeader) 1.3.dp else 1.dp,
                color = animatedCardBorderColor.copy(alpha = borderAlpha),
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("leaderboard_card"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = if (isPlayerLeader) {
                        SolarGold.copy(alpha = 0.72f + 0.28f * glowPulse)
                    } else {
                        SolarGold
                    },
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = stringResource(R.string.hud_leaderboard_title),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    color = TextSecondary,
                )
            }

            if (playerRank != null) {
                val pillTint = when {
                    flashActive && lastDelta > 0 -> ToxicLime
                    flashActive && lastDelta < 0 -> DangerCrimson
                    playerRank == 1 -> SolarGold
                    playerRank <= 3 -> accentColor
                    else -> TextSecondary
                }
                val animatedPillTint by animateColorAsState(
                    targetValue = pillTint,
                    animationSpec = tween(durationMillis = 250),
                    label = "player_rank_pill_color",
                )
                AnimatedContent(
                    targetState = playerRank,
                    transitionSpec = {
                        val improving = targetState < initialState
                        val enterOffset = { fullHeight: Int -> if (improving) fullHeight / 2 else -fullHeight / 2 }
                        val exitOffset = { fullHeight: Int -> if (improving) -fullHeight / 2 else fullHeight / 2 }
                        (slideInVertically(tween(260), initialOffsetY = enterOffset) + fadeIn(tween(220)))
                            .togetherWith(slideOutVertically(tween(220), targetOffsetY = exitOffset) + fadeOut(tween(180)))
                    },
                    label = "player_rank_badge_transition",
                    modifier = Modifier
                        .scale(rankBadgeScale)
                        .clip(RoundedCornerShape(8.dp))
                        .background(animatedPillTint.copy(alpha = if (playerRank <= 3 || flashActive) 0.22f else 0.12f))
                        .border(
                            width = 0.8.dp,
                            color = animatedPillTint.copy(alpha = if (playerRank <= 3 || flashActive) 0.55f + 0.35f * glowPulse else 0.28f),
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                        .testTag("hud_player_rank_badge"),
                ) { animatedRank ->
                    Text(
                        text = "#$animatedRank",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = animatedPillTint,
                    )
                }
            }
        }

        topThree.forEach { entry ->
            key(entry.snakeId) {
                LeaderboardRow(
                    entry = entry,
                    highlightColor = if (entry.isPlayer) accentColor else entry.color,
                    glowPulse = glowPulse,
                )
            }
        }

        AnimatedVisibility(
            visible = playerRankEntry != null,
            enter = fadeIn(tween(220)) + expandVertically(tween(240)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
        ) {
            if (playerRankEntry != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(HudBorderStroke.copy(alpha = 0.28f)),
                    )
                    LeaderboardRow(
                        entry = playerRankEntry,
                        highlightColor = accentColor,
                        glowPulse = glowPulse,
                    )
                }
            }
        }
    }
}

@Composable
private fun LeaderboardRow(
    entry: LeaderboardEntry,
    highlightColor: Color,
    glowPulse: Float,
) {
    var previousEntryRank by remember(entry.snakeId) { mutableIntStateOf(entry.rank) }
    var rowPulseActive by remember(entry.snakeId) { mutableStateOf(false) }

    LaunchedEffect(entry.rank) {
        if (entry.rank != previousEntryRank) {
            previousEntryRank = entry.rank
            rowPulseActive = true
            delay(650L)
            rowPulseActive = false
        }
    }

    val animatedHighlight by animateColorAsState(
        targetValue = highlightColor,
        animationSpec = tween(durationMillis = 240),
        label = "lb_row_highlight_${entry.snakeId}",
    )
    val rowBgAlpha by animateFloatAsState(
        targetValue = when {
            rowPulseActive && entry.isPlayer -> 0.24f
            entry.isPlayer -> 0.12f * (0.7f + 0.3f * glowPulse)
            rowPulseActive -> 0.14f
            entry.rank == 1 -> 0.07f * glowPulse
            else -> 0f
        },
        animationSpec = tween(durationMillis = 260),
        label = "lb_row_bg_${entry.snakeId}",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(
                (if (entry.rank == 1 && !entry.isPlayer) SolarGold else animatedHighlight).copy(alpha = rowBgAlpha),
            )
            .padding(horizontal = 3.dp, vertical = 1.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f),
        ) {
            AnimatedContent(
                targetState = entry.rank,
                transitionSpec = {
                    val improving = targetState < initialState
                    val enterOffset = { fullHeight: Int -> if (improving) fullHeight / 2 else -fullHeight / 2 }
                    val exitOffset = { fullHeight: Int -> if (improving) -fullHeight / 2 else fullHeight / 2 }
                    (slideInVertically(tween(240), initialOffsetY = enterOffset) + fadeIn(tween(200)))
                        .togetherWith(slideOutVertically(tween(200), targetOffsetY = exitOffset) + fadeOut(tween(160)))
                },
                label = "lb_row_rank_${entry.snakeId}",
            ) { rank ->
                Text(
                    text = "#$rank",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
                    color = if (rank == 1) SolarGold else TextSecondary,
                )
            }
            Box(
                modifier = Modifier
                    .size(if (entry.rank == 1) 7.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        animatedHighlight.copy(
                            alpha = if (entry.rank == 1 || entry.isPlayer) 0.72f + 0.28f * glowPulse else 0.92f,
                        ),
                    ),
            )
            Text(
                text = if (entry.isPlayer) stringResource(R.string.hud_player_label) else entry.displayName,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 13.sp),
                color = if (entry.isPlayer) animatedHighlight else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = entry.length.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
            color = if (entry.isPlayer) animatedHighlight else TextSecondary,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 320, backgroundColor = 0xFF060812)
@Composable
private fun GameHudPreview() {
    NeonSnakeTheme {
        Box(modifier = Modifier.background(SpaceObsidian)) {
            GameHud(
                snapshot = ArenaHudSnapshot(
                    score = 1480,
                    length = 42,
                    eliminationsCount = 3,
                    topThree = listOf(
                        LeaderboardEntry("1", "APEX-9", 2150, 1, PlasmaMagenta, false, length = 86),
                        LeaderboardEntry("2", "أنت", 1480, 2, NeonCyan, true, length = 42),
                        LeaderboardEntry("3", "VIPER-X", 1120, 3, ToxicLime, false, length = 35),
                    ),
                    botBlips = listOf(
                        BotMapBlip(0.25f, 0.30f, PlasmaMagenta, true),
                        BotMapBlip(0.75f, 0.65f, ToxicLime, false),
                    ),
                ),
                accentColor = NeonCyan,
                onPauseGame = {},
            )
        }
    }
}
