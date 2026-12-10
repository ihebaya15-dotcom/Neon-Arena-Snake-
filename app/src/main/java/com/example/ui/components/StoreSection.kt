package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.model.EyeStyle
import com.example.game.model.PlayerProgress
import com.example.game.model.SnakeSkin
import com.example.game.model.SnakeSkins
import com.example.game.model.StoreCategory
import com.example.game.model.TrailStyle
import com.example.ui.theme.ArenaDeepNavy
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldJade
import com.example.ui.theme.LocalIsWhiteHub
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.theme.SolarGold
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.forHubContentOnFill
import com.example.ui.theme.forHubText
import com.example.ui.viewmodel.StorePurchaseSuccess
import com.example.ui.viewmodel.StoreValidationFeedback
import kotlinx.coroutines.delay

private const val STORE_SKIN_STATIC_WAVE_PHASE = 0.85f
private const val PURCHASE_BANNER_TIMEOUT_MS = 3600L

@Composable
fun StoreSection(
    progress: PlayerProgress,
    selectedCategory: StoreCategory,
    accentColor: Color,
    wavePhase: Float,
    validationFeedback: StoreValidationFeedback?,
    purchaseSuccess: StorePurchaseSuccess?,
    claimableChallengesCount: Int,
    onSelectCategory: (StoreCategory) -> Unit,
    onPurchaseOrEquipSkin: (SnakeSkin) -> Unit,
    onPurchaseOrEquipTrail: (TrailStyle) -> Unit,
    onPurchaseOrEquipEye: (EyeStyle) -> Unit,
    onDismissValidationFeedback: () -> Unit,
    onDismissPurchaseSuccess: () -> Unit,
    onOpenChallenges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableSuccessColor = EmeraldJade.forHubText(isWhiteHub)
    val readableGold = SolarGold.forHubText(isWhiteHub)

    LaunchedEffect(purchaseSuccess?.eventId) {
        if (purchaseSuccess != null) {
            delay(PURCHASE_BANNER_TIMEOUT_MS)
            onDismissPurchaseSuccess()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Text(
            text = stringResource(R.string.store_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.store_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            StoreCategoryChip(
                label = stringResource(R.string.store_cat_skins),
                icon = Icons.Rounded.Palette,
                selected = selectedCategory == StoreCategory.SKINS,
                accentColor = accentColor,
                onClick = { onSelectCategory(StoreCategory.SKINS) },
                tag = "store_cat_skins",
                modifier = Modifier.weight(1f),
            )
            StoreCategoryChip(
                label = stringResource(R.string.store_cat_trails),
                icon = Icons.Rounded.AutoAwesome,
                selected = selectedCategory == StoreCategory.TRAILS,
                accentColor = accentColor,
                onClick = { onSelectCategory(StoreCategory.TRAILS) },
                tag = "store_cat_trails",
                modifier = Modifier.weight(1f),
            )
            StoreCategoryChip(
                label = stringResource(R.string.store_cat_eyes),
                icon = Icons.Rounded.Visibility,
                selected = selectedCategory == StoreCategory.EYES,
                accentColor = accentColor,
                onClick = { onSelectCategory(StoreCategory.EYES) },
                tag = "store_cat_eyes",
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        AnimatedVisibility(
            visible = purchaseSuccess != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            if (purchaseSuccess != null) {
                val purchasedItemTitle = purchaseSuccess.itemNameResId?.let { stringResource(it) }
                    ?: purchaseSuccess.itemName.orEmpty()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(EmeraldJade.copy(alpha = if (isWhiteHub) 0.14f else 0.18f))
                        .border(
                            1.2.dp,
                            readableSuccessColor.copy(alpha = 0.65f),
                            RoundedCornerShape(16.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("store_purchase_success_banner"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = readableSuccessColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.store_purchase_success_title,
                                purchasedItemTitle,
                            ),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.store_purchase_success_balance,
                                purchaseSuccess.remainingBalance,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = readableSuccessColor,
                            maxLines = 1,
                        )
                    }
                    IconButton(
                        onClick = onDismissPurchaseSuccess,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("store_purchase_success_dismiss"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_dismiss_banner),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = validationFeedback != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            if (validationFeedback != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DangerCrimson.copy(alpha = 0.16f))
                        .border(1.dp, DangerCrimson.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("store_validation_banner"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = DangerCrimson,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.store_insufficient_sparks,
                            validationFeedback.missingSparks,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (claimableChallengesCount > 0) {
                        Button(
                            onClick = {
                                onDismissValidationFeedback()
                                onOpenChallenges()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SolarGold,
                                contentColor = SolarGold.forHubContentOnFill(),
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("store_validation_challenges_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEvents,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(
                                    R.string.store_open_challenges_cta,
                                    claimableChallengesCount,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismissValidationFeedback,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_dismiss_banner),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = claimableChallengesCount > 0 && validationFeedback == null && purchaseSuccess == null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SolarGold.copy(alpha = if (isWhiteHub) 0.14f else 0.12f))
                    .border(
                        1.dp,
                        readableGold.copy(alpha = 0.55f),
                        RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("store_challenges_nudge"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = readableGold,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = stringResource(
                        R.string.store_ready_challenges_banner,
                        claimableChallengesCount,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onOpenChallenges,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarGold,
                        contentColor = SolarGold.forHubContentOnFill(),
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("store_open_challenges_button"),
                ) {
                    Text(
                        text = stringResource(
                            R.string.store_open_challenges_cta,
                            claimableChallengesCount,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when (selectedCategory) {
                StoreCategory.SKINS -> {
                    items(SnakeSkins.all, key = { it.id }) { skin ->
                        val isUnlocked = skin.id in progress.unlockedSkinIds
                        val isEquipped = skin.id == progress.equippedSkinId
                        StoreItemCard(
                            title = skin.displayName,
                            priceSparks = skin.priceSparks,
                            sparksBalance = progress.sparksBalance,
                            isUnlocked = isUnlocked,
                            isEquipped = isEquipped,
                            itemAccent = skin.primaryColor,
                            onAction = { onPurchaseOrEquipSkin(skin) },
                            tag = "store_item_${skin.id}",
                            preview = {
                                StoreShowcaseFrame(
                                    glowColor = skin.glowColor,
                                    borderAccent = skin.primaryColor,
                                    tag = "store_skin_preview_${skin.id}",
                                ) {
                                    CoordinatedSnakePreviewCanvas(
                                        skin = skin,
                                        trailStyle = progress.equippedTrail,
                                        eyeStyle = progress.equippedEye,
                                        wavePhase = STORE_SKIN_STATIC_WAVE_PHASE,
                                        isBoostPreview = false,
                                        bodyRadiusDp = 9.5.dp,
                                        headRadiusDp = 11.8.dp,
                                        segmentCount = 16,
                                        amplitudeFraction = 0.13f,
                                        headXFraction = 0.23f,
                                        tailXFraction = 0.85f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            },
                        )
                    }
                }

                StoreCategory.TRAILS -> {
                    items(
                        items = TrailStyle.entries,
                        key = { it.id },
                        span = { trail ->
                            if (trail == TrailStyle.TWIN_TAIL) {
                                GridItemSpan(maxLineSpan)
                            } else {
                                GridItemSpan(1)
                            }
                        },
                    ) { trail ->
                        val isUnlocked = trail.id in progress.unlockedTrailIds
                        val isEquipped = trail.id == progress.equippedTrailId
                        val isTwin = trail == TrailStyle.TWIN_TAIL
                        StoreItemCard(
                            title = stringResource(trail.nameResId),
                            priceSparks = trail.priceSparks,
                            sparksBalance = progress.sparksBalance,
                            isUnlocked = isUnlocked,
                            isEquipped = isEquipped,
                            itemAccent = if (isTwin) progress.equippedSkin.primaryColor else accentColor,
                            onAction = { onPurchaseOrEquipTrail(trail) },
                            tag = "store_item_${trail.id}",
                            preview = {
                                StoreShowcaseFrame(
                                    glowColor = progress.equippedSkin.glowColor,
                                    borderAccent = progress.equippedSkin.primaryColor,
                                    tag = "store_trail_preview_${trail.id}",
                                ) {
                                    CoordinatedTrailPreviewCanvas(
                                        skin = progress.equippedSkin,
                                        trailStyle = trail,
                                        isFullWidth = isTwin,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            },
                        )
                    }
                }

                StoreCategory.EYES -> {
                    items(EyeStyle.entries, key = { it.id }) { eye ->
                        val isUnlocked = eye.id in progress.unlockedEyeIds
                        val isEquipped = eye.id == progress.equippedEyeId
                        StoreItemCard(
                            title = stringResource(eye.nameResId),
                            priceSparks = eye.priceSparks,
                            sparksBalance = progress.sparksBalance,
                            isUnlocked = isUnlocked,
                            isEquipped = isEquipped,
                            itemAccent = accentColor,
                            onAction = { onPurchaseOrEquipEye(eye) },
                            tag = "store_item_${eye.id}",
                            preview = {
                                StoreShowcaseFrame(
                                    glowColor = progress.equippedSkin.glowColor,
                                    borderAccent = progress.equippedSkin.primaryColor,
                                    tag = "store_eye_preview_${eye.id}",
                                ) {
                                    CoordinatedEyePreviewCanvas(
                                        skin = progress.equippedSkin,
                                        eyeStyle = eye,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreShowcaseFrame(
    glowColor: Color,
    borderAccent: Color,
    tag: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = 0.14f),
                        ArenaDeepNavy.copy(alpha = 0.94f),
                        SpaceObsidian,
                    ),
                ),
            )
            .border(
                1.dp,
                borderAccent.copy(alpha = 0.42f),
                RoundedCornerShape(14.dp),
            )
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun StoreCategoryChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    accentColor.copy(alpha = if (isWhiteHub) 0.24f else 0.20f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accentColor else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(tag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
            color = if (selected) readableAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StoreItemCard(
    title: String,
    priceSparks: Int,
    sparksBalance: Int,
    isUnlocked: Boolean,
    isEquipped: Boolean,
    itemAccent: Color,
    onAction: () -> Unit,
    tag: String,
    preview: @Composable () -> Unit,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableItemAccent = itemAccent.forHubText(isWhiteHub)
    val readableGold = SolarGold.forHubText(isWhiteHub)
    val cardBorderAccent = if (isWhiteHub) readableItemAccent else itemAccent
    val borderColor by animateColorAsState(
        targetValue = when {
            isEquipped -> cardBorderAccent
            isUnlocked -> cardBorderAccent.copy(alpha = if (isWhiteHub) 0.55f else 0.4f)
            else -> MaterialTheme.colorScheme.outline
        },
        label = "store_card_border",
    )
    val canAfford = sparksBalance >= priceSparks
    val rawProgress = if (priceSparks > 0) {
        (sparksBalance.toFloat() / priceSparks.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        label = "store_card_sparks_progress",
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    ),
                ),
            )
            .border(if (isEquipped) 2.dp else 1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(12.dp)
            .testTag(tag),
    ) {
        preview()

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isEquipped) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.store_status_equipped),
                    tint = readableItemAccent,
                    modifier = Modifier.size(18.dp),
                )
            } else if (!isUnlocked && !canAfford) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (!isUnlocked && !canAfford && priceSparks > 0) {
            val missing = (priceSparks - sparksBalance).coerceAtLeast(0)
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${tag}_progress"),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            R.string.store_card_progress_ratio,
                            sparksBalance,
                            priceSparks,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(R.string.store_card_missing_short, missing),
                        style = MaterialTheme.typography.labelSmall,
                        color = readableGold,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.36f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = animatedProgress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(readableItemAccent, readableGold),
                                ),
                            ),
                    )
                }
            }
        }

        if (isEquipped) {
            OutlinedButton(
                onClick = {},
                enabled = false,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp),
            ) {
                Text(
                    text = stringResource(R.string.store_status_equipped),
                    style = MaterialTheme.typography.labelLarge,
                    color = readableItemAccent,
                )
            }
        } else if (isUnlocked) {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("${tag}_equip"),
            ) {
                Text(
                    text = stringResource(R.string.store_action_equip),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (canAfford) SolarGold else MaterialTheme.colorScheme.outline,
                    contentColor = if (canAfford) SolarGold.forHubContentOnFill() else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("${tag}_buy"),
            ) {
                Icon(
                    imageVector = if (canAfford) Icons.Rounded.Bolt else Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.store_action_buy, priceSparks),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 700)
@Composable
private fun StoreSectionPreview() {
    NeonSnakeTheme(isWhiteHub = true) {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
            StoreSection(
                progress = PlayerProgress(sparksBalance = 240, isWhiteHubEnabled = true),
                selectedCategory = StoreCategory.EYES,
                accentColor = NeonCyan,
                wavePhase = 1.2f,
                validationFeedback = null,
                purchaseSuccess = null,
                claimableChallengesCount = 2,
                onSelectCategory = {},
                onPurchaseOrEquipSkin = {},
                onPurchaseOrEquipTrail = {},
                onPurchaseOrEquipEye = {},
                onDismissValidationFeedback = {},
                onDismissPurchaseSuccess = {},
                onOpenChallenges = {},
            )
        }
    }
}
