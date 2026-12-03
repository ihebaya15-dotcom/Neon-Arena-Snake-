package com.example.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.model.ChallengeCatalog
import com.example.game.model.EyeStyle
import com.example.game.model.HubSection
import com.example.game.model.PlayerProgress
import com.example.game.model.SnakeSkin
import com.example.game.model.SnakeSkins
import com.example.game.model.StoreCategory
import com.example.game.model.TrailStyle
import com.example.game.model.UiAccentPreset
import com.example.ui.components.ChallengesSection
import com.example.ui.components.CoordinatedSnakePreviewCanvas
import com.example.ui.components.CustomizeSection
import com.example.ui.components.RecordSection
import com.example.ui.components.StoreSection
import com.example.ui.theme.ArenaDeepNavy
import com.example.ui.theme.CyberWhiteBase
import com.example.ui.theme.CyberWhiteDeep
import com.example.ui.theme.CyberWhiteGrid
import com.example.ui.theme.CyberWhiteTextPrimary
import com.example.ui.theme.GridLineBlue
import com.example.ui.theme.LocalIsWhiteHub
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.theme.SolarGold
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.forHubContentOnFill
import com.example.ui.theme.forHubText
import com.example.ui.viewmodel.StoreValidationFeedback
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun NeonHubScreen(
    activeSection: HubSection,
    activeStoreCategory: StoreCategory,
    progress: PlayerProgress,
    storeValidationFeedback: StoreValidationFeedback?,
    onSelectSection: (HubSection) -> Unit,
    onSelectStoreCategory: (StoreCategory) -> Unit,
    onSelectSkin: (SnakeSkin) -> Unit,
    onSelectTrail: (TrailStyle) -> Unit,
    onSelectEye: (EyeStyle) -> Unit,
    onSelectAccentPreset: (UiAccentPreset) -> Unit,
    onPurchaseOrEquipSkin: (SnakeSkin) -> Unit,
    onPurchaseOrEquipTrail: (TrailStyle) -> Unit,
    onPurchaseOrEquipEye: (EyeStyle) -> Unit,
    onDismissStoreValidationFeedback: () -> Unit,
    onClaimChallenge: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onStartGame: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "hub_anim")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hub_wave_phase",
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.68f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hub_glow_pulse",
    )

    val coordinatedAccent by animateColorAsState(
        targetValue = progress.coordinatedAccentColor,
        label = "hub_coordinated_accent",
    )
    val secondaryAccent by animateColorAsState(
        targetValue = progress.equippedSkin.secondaryColor,
        label = "hub_secondary_accent",
    )

    val isWhiteHub = LocalIsWhiteHub.current
    val backdropCenterColor by animateColorAsState(
        targetValue = if (isWhiteHub) CyberWhiteBase else ArenaDeepNavy,
        label = "hub_backdrop_center",
    )
    val backdropOuterColor by animateColorAsState(
        targetValue = if (isWhiteHub) CyberWhiteDeep else SpaceObsidian,
        label = "hub_backdrop_outer",
    )
    val gridColor by animateColorAsState(
        targetValue = if (isWhiteHub) CyberWhiteGrid.copy(alpha = 0.56f) else GridLineBlue.copy(alpha = 0.42f),
        label = "hub_grid_color",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdropOuterColor),
    ) {
        // Dynamic glowing neon energy grid + drifting plasma blooms
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(backdropCenterColor, backdropOuterColor),
                    center = Offset(size.width * 0.5f, size.height * 0.28f),
                    radius = size.maxDimension * 0.90f,
                ),
            )

            val step = 42.dp.toPx()
            val scrollOffset = (wavePhase / (2f * PI.toFloat())) * step
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f,
                )
                x += step
            }
            var y = -step + scrollOffset
            while (y <= size.height) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f,
                )
                y += step
            }

            // Primary pulsing energy aura
            val primaryAuraAlpha = if (isWhiteHub) 0.24f else 0.20f
            val primaryCenter = Offset(
                x = size.width * (0.5f + 0.10f * cos(wavePhase)),
                y = size.height * (0.30f + 0.04f * sin(wavePhase)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coordinatedAccent.copy(alpha = primaryAuraAlpha * glowPulse),
                        coordinatedAccent.copy(alpha = 0.07f * glowPulse),
                        Color.Transparent,
                    ),
                    center = primaryCenter,
                    radius = size.width * 0.72f,
                ),
                radius = size.width * 0.72f,
                center = primaryCenter,
            )

            // Secondary counter-drifting neon aura
            val secondaryCenter = Offset(
                x = size.width * (0.5f - 0.18f * cos(wavePhase)),
                y = size.height * (0.68f - 0.05f * sin(wavePhase)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryAccent.copy(alpha = (if (isWhiteHub) 0.18f else 0.15f) * glowPulse),
                        Color.Transparent,
                    ),
                    center = secondaryCenter,
                    radius = size.width * 0.56f,
                ),
                radius = size.width * 0.56f,
                center = secondaryCenter,
            )

            // Floating ambient energy particles
            for (idx in 0 until 8) {
                val progressFrac = ((wavePhase / (2f * PI.toFloat())) + idx * 0.125f) % 1f
                val px = size.width * (0.12f + ((idx * 37) % 76) / 100f)
                val py = size.height * (1f - progressFrac)
                val maxAlpha = if (isWhiteHub) 0.70f else 0.55f
                val dotAlpha = (sin(progressFrac * PI.toFloat()) * maxAlpha).coerceIn(0f, maxAlpha)
                val dotColor = if (idx % 2 == 0) coordinatedAccent else secondaryAccent
                drawCircle(
                    color = dotColor.copy(alpha = dotAlpha),
                    radius = if (idx % 3 == 0) 3.5.dp.toPx() else 2.2.dp.toPx(),
                    center = Offset(px, py),
                )
            }
        }

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                HubTopStatusBar(
                    sparksBalance = progress.sparksBalance,
                    accentColor = coordinatedAccent,
                    secondaryAccent = secondaryAccent,
                    glowPulse = glowPulse,
                    onWalletClick = { onSelectSection(HubSection.STORE) },
                    onOpenSettings = onOpenSettings,
                )
            },
            bottomBar = {
                HubBottomNavigationBar(
                    activeSection = activeSection,
                    claimableChallengesCount = ChallengeCatalog.claimableCount(progress),
                    accentColor = coordinatedAccent,
                    secondaryAccent = secondaryAccent,
                    onSelectSection = onSelectSection,
                )
            },
        ) { innerPadding ->
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize(),
                ) {
                    Crossfade(
                        targetState = activeSection,
                        label = "hub_section_transition",
                    ) { section ->
                        when (section) {
                            HubSection.PLAY -> PlayHubSection(
                                progress = progress,
                                accentColor = coordinatedAccent,
                                secondaryAccent = secondaryAccent,
                                wavePhase = wavePhase,
                                glowPulse = glowPulse,
                                onSelectSkin = onSelectSkin,
                                onOpenCustomize = { onSelectSection(HubSection.CUSTOMIZE) },
                                onOpenRecord = { onSelectSection(HubSection.RECORD) },
                                onStartGame = onStartGame,
                            )

                            HubSection.STORE -> StoreSection(
                                progress = progress,
                                selectedCategory = activeStoreCategory,
                                accentColor = coordinatedAccent,
                                wavePhase = wavePhase,
                                validationFeedback = storeValidationFeedback,
                                onSelectCategory = onSelectStoreCategory,
                                onPurchaseOrEquipSkin = onPurchaseOrEquipSkin,
                                onPurchaseOrEquipTrail = onPurchaseOrEquipTrail,
                                onPurchaseOrEquipEye = onPurchaseOrEquipEye,
                                onDismissValidationFeedback = onDismissStoreValidationFeedback,
                            )

                            HubSection.CHALLENGES -> ChallengesSection(
                                progress = progress,
                                accentColor = coordinatedAccent,
                                onClaimChallenge = onClaimChallenge,
                            )

                            HubSection.CUSTOMIZE -> CustomizeSection(
                                progress = progress,
                                accentColor = coordinatedAccent,
                                wavePhase = wavePhase,
                                onSelectSkin = onSelectSkin,
                                onSelectTrail = onSelectTrail,
                                onSelectEye = onSelectEye,
                                onSelectAccentPreset = onSelectAccentPreset,
                            )

                            HubSection.RECORD -> RecordSection(
                                progress = progress,
                                accentColor = coordinatedAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HubTopStatusBar(
    sparksBalance: Int,
    accentColor: Color,
    secondaryAccent: Color,
    glowPulse: Float,
    onWalletClick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    val readableGold = SolarGold.forHubText(isWhiteHub)

    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = glowPulse))
                    .border(
                        1.dp,
                        if (isWhiteHub) CyberWhiteTextPrimary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.7f),
                        CircleShape,
                    ),
            )
            Text(
                text = "NEON SNAKE",
                style = MaterialTheme.typography.titleLarge,
                color = readableAccent,
                maxLines = 1,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                SolarGold.copy(alpha = if (isWhiteHub) 0.22f else 0.16f),
                            ),
                        ),
                    )
                    .border(1.2.dp, SolarGold.copy(alpha = 0.80f), RoundedCornerShape(20.dp))
                    .clickable(onClick = onWalletClick)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("hub_sparks_wallet"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = stringResource(R.string.sparks_currency_name),
                    tint = readableGold,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = stringResource(R.string.sparks_balance_short, sparksBalance),
                    style = MaterialTheme.typography.labelLarge,
                    color = readableGold,
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                if (isWhiteHub) MaterialTheme.colorScheme.surfaceVariant else accentColor.copy(alpha = 0.18f),
                                if (isWhiteHub) accentColor.copy(alpha = 0.14f) else secondaryAccent.copy(alpha = 0.14f),
                            ),
                        ),
                    )
                    .border(
                        width = 1.2.dp,
                        brush = Brush.linearGradient(
                            listOf(accentColor.copy(alpha = 0.80f), secondaryAccent.copy(alpha = 0.60f)),
                        ),
                        shape = CircleShape,
                    )
                    .testTag("hub_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.cd_open_settings),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun PlayHubSection(
    progress: PlayerProgress,
    accentColor: Color,
    secondaryAccent: Color,
    wavePhase: Float,
    glowPulse: Float,
    onSelectSkin: (SnakeSkin) -> Unit,
    onOpenCustomize: () -> Unit,
    onOpenRecord: () -> Unit,
    onStartGame: () -> Unit,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    val equippedSkin = progress.equippedSkin
    val ownedSkins = SnakeSkins.all.filter { it.id in progress.unlockedSkinIds }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val minHeight = maxHeight
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = (minHeight - 12.dp).coerceAtLeast(0.dp)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.lobby_subtitle),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    // Quick Telemetry Stats Strip
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        HubStatChip(
                            icon = Icons.Rounded.EmojiEvents,
                            label = stringResource(R.string.hub_stat_best_score),
                            value = progress.bestScore.toString(),
                            accent = accentColor,
                            onClick = onOpenRecord,
                            modifier = Modifier.weight(1f),
                        )
                        HubStatChip(
                            icon = Icons.Rounded.Whatshot,
                            label = stringResource(R.string.hub_stat_kills),
                            value = progress.totalEliminations.toString(),
                            accent = SolarGold,
                            onClick = onOpenRecord,
                            modifier = Modifier.weight(1f),
                        )
                        HubStatChip(
                            icon = Icons.Rounded.AutoAwesome,
                            label = stringResource(R.string.hub_stat_collection),
                            value = "${progress.totalUnlockedItemsCount}/${progress.totalCatalogItemsCount}",
                            accent = secondaryAccent,
                            onClick = onOpenCustomize,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Dynamic Glowing Live Snake Showcase Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(194.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            if (isWhiteHub) {
                                Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.20f * glowPulse),
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        CyberWhiteDeep,
                                    ),
                                )
                            } else {
                                Brush.radialGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.18f * glowPulse),
                                        ArenaDeepNavy.copy(alpha = 0.90f),
                                        SpaceObsidian.copy(alpha = 0.94f),
                                    ),
                                )
                            },
                        )
                        .border(
                            width = 1.8.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.90f * glowPulse),
                                    secondaryAccent.copy(alpha = 0.78f),
                                    accentColor.copy(alpha = 0.50f),
                                ),
                            ),
                            shape = RoundedCornerShape(28.dp),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true, color = accentColor),
                            onClick = onOpenCustomize,
                        )
                        .testTag("play_snake_preview_card"),
                ) {
                    // Inner cosmic stage keeps neon snake glow & starlight razor-sharp even in Cyber-White Hub
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (isWhiteHub) 8.dp else 0.dp)
                            .clip(RoundedCornerShape(if (isWhiteHub) 22.dp else 28.dp))
                            .background(
                                if (isWhiteHub) {
                                    Brush.radialGradient(
                                        colors = listOf(ArenaDeepNavy, SpaceObsidian),
                                    )
                                } else {
                                    Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                },
                            )
                            .then(
                                if (isWhiteHub) {
                                    Modifier.border(
                                        1.dp,
                                        accentColor.copy(alpha = 0.45f),
                                        RoundedCornerShape(22.dp),
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        CoordinatedSnakePreviewCanvas(
                            skin = equippedSkin,
                            trailStyle = progress.equippedTrail,
                            eyeStyle = progress.equippedEye,
                            wavePhase = wavePhase,
                            isBoostPreview = false,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = if (isWhiteHub) 18.dp else 12.dp, vertical = if (isWhiteHub) 16.dp else 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isWhiteHub) MaterialTheme.colorScheme.surfaceVariant else SpaceObsidian.copy(alpha = 0.76f),
                                )
                                .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = readableAccent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = equippedSkin.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = readableAccent,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isWhiteHub) MaterialTheme.colorScheme.surfaceVariant else accentColor.copy(alpha = 0.16f),
                                )
                                .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(R.string.hub_customize_chip),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = readableAccent,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick Owned Skin Selector + Glowing Gradient Play CTA
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.lobby_choose_skin),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                    ) {
                        ownedSkins.forEach { skin ->
                            val isSelected = skin.id == equippedSkin.id
                            val swatchScale by animateFloatAsState(
                                targetValue = if (isSelected) 1.12f else 0.96f,
                                animationSpec = spring(),
                                label = "hub_skin_scale_${skin.id}",
                            )
                            val selectedBorderColor = if (isWhiteHub) CyberWhiteTextPrimary else Color.White
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .scale(swatchScale)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(listOf(skin.primaryColor, skin.secondaryColor)),
                                    )
                                    .border(
                                        width = if (isSelected) 2.6.dp else 1.4.dp,
                                        color = if (isSelected) selectedBorderColor else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape,
                                    )
                                    .clickable { onSelectSkin(skin) }
                                    .testTag("skin_option_${skin.id}"),
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = skin.displayName,
                                        tint = skin.primaryColor.forHubContentOnFill(),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    val ctaContentColor = accentColor.forHubContentOnFill()
                    val ctaScale by animateFloatAsState(
                        targetValue = 0.99f + 0.02f * glowPulse,
                        label = "play_cta_pulse",
                    )
                    Button(
                        onClick = onStartGame,
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = ctaContentColor,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .scale(ctaScale)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(accentColor, secondaryAccent),
                                ),
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isWhiteHub) {
                                    CyberWhiteTextPrimary.copy(alpha = 0.16f)
                                } else {
                                    Color.White.copy(alpha = 0.45f * glowPulse)
                                },
                                shape = RoundedCornerShape(22.dp),
                            )
                            .testTag("start_game_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = ctaContentColor,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.lobby_start_play),
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp),
                                color = ctaContentColor,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(R.string.lobby_controls_hint),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun HubStatChip(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accent.forHubText(isWhiteHub)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = if (isWhiteHub) 0.18f else 0.14f),
                        MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ),
            )
            .border(1.dp, accent.copy(alpha = if (isWhiteHub) 0.65f else 0.45f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = readableAccent,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HubBottomNavigationBar(
    activeSection: HubSection,
    claimableChallengesCount: Int,
    accentColor: Color,
    secondaryAccent: Color,
    onSelectSection: (HubSection) -> Unit,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    val navContainerColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surface.copy(alpha = if (isWhiteHub) 0.96f else 0.94f),
        label = "hub_nav_container",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.78f),
                            secondaryAccent.copy(alpha = 0.60f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        NavigationBar(
            containerColor = navContainerColor,
            windowInsets = WindowInsets.navigationBars,
        ) {
            val itemColors = NavigationBarItemDefaults.colors(
                selectedIconColor = readableAccent,
                selectedTextColor = readableAccent,
                indicatorColor = accentColor.copy(alpha = if (isWhiteHub) 0.22f else 0.20f),
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)

            NavigationBarItem(
                selected = activeSection == HubSection.PLAY,
                onClick = { onSelectSection(HubSection.PLAY) },
                icon = { Icon(Icons.Rounded.SportsEsports, contentDescription = null) },
                label = {
                    Text(
                        text = stringResource(R.string.nav_play),
                        style = labelStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
                modifier = Modifier.testTag("hub_tab_play"),
            )
            NavigationBarItem(
                selected = activeSection == HubSection.STORE,
                onClick = { onSelectSection(HubSection.STORE) },
                icon = { Icon(Icons.Rounded.Storefront, contentDescription = null) },
                label = {
                    Text(
                        text = stringResource(R.string.nav_store),
                        style = labelStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
                modifier = Modifier.testTag("hub_tab_store"),
            )
            NavigationBarItem(
                selected = activeSection == HubSection.CHALLENGES,
                onClick = { onSelectSection(HubSection.CHALLENGES) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (claimableChallengesCount > 0) {
                                Badge(
                                    containerColor = SolarGold,
                                    contentColor = SolarGold.forHubContentOnFill(),
                                ) {
                                    Text(
                                        text = claimableChallengesCount.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    )
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.TaskAlt, contentDescription = null)
                    }
                },
                label = {
                    Text(
                        text = stringResource(R.string.nav_challenges),
                        style = labelStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
                modifier = Modifier.testTag("hub_tab_challenges"),
            )
            NavigationBarItem(
                selected = activeSection == HubSection.CUSTOMIZE,
                onClick = { onSelectSection(HubSection.CUSTOMIZE) },
                icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                label = {
                    Text(
                        text = stringResource(R.string.nav_customize),
                        style = labelStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
                modifier = Modifier.testTag("hub_tab_customize"),
            )
            NavigationBarItem(
                selected = activeSection == HubSection.RECORD,
                onClick = { onSelectSection(HubSection.RECORD) },
                icon = { Icon(Icons.Rounded.EmojiEvents, contentDescription = null) },
                label = {
                    Text(
                        text = stringResource(R.string.nav_record),
                        style = labelStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
                modifier = Modifier.testTag("hub_tab_record"),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun NeonHubScreenPreview() {
    NeonSnakeTheme(isWhiteHub = true) {
        NeonHubScreen(
            activeSection = HubSection.PLAY,
            activeStoreCategory = StoreCategory.SKINS,
            progress = PlayerProgress(
                bestScore = 1480,
                sparksBalance = 310,
                totalEliminations = 12,
                totalFoodEaten = 25,
                isWhiteHubEnabled = true,
            ),
            storeValidationFeedback = null,
            onSelectSection = {},
            onSelectStoreCategory = {},
            onSelectSkin = {},
            onSelectTrail = {},
            onSelectEye = {},
            onSelectAccentPreset = {},
            onPurchaseOrEquipSkin = {},
            onPurchaseOrEquipTrail = {},
            onPurchaseOrEquipEye = {},
            onDismissStoreValidationFeedback = {},
            onClaimChallenge = {},
            onOpenSettings = {},
            onStartGame = {},
        )
    }
}
