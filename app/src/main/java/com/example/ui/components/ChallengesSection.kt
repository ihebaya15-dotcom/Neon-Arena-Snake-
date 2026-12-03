package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.model.ChallengeCatalog
import com.example.game.model.ChallengeStatus
import com.example.game.model.PlayerProgress
import com.example.ui.theme.CyberWhiteTrack
import com.example.ui.theme.LocalIsWhiteHub
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.theme.SolarGold
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.ToxicLime
import com.example.ui.theme.forHubContentOnFill
import com.example.ui.theme.forHubText

enum class ChallengeFilter {
    ALL,
    CLAIMABLE,
    IN_PROGRESS,
    CLAIMED,
}

@Composable
fun ChallengesSection(
    progress: PlayerProgress,
    accentColor: Color,
    onClaimChallenge: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    val readableGold = SolarGold.forHubText(isWhiteHub)

    var selectedFilter by rememberSaveable { mutableStateOf(ChallengeFilter.ALL) }

    val statuses = remember(progress) { ChallengeCatalog.evaluate(progress) }
    val completedCount = statuses.count { it.isCompleted }
    val claimableCount = statuses.count { it.isClaimable }
    val inProgressCount = statuses.count { !it.isCompleted }
    val claimedCount = statuses.count { it.isClaimed }
    val totalCount = statuses.size.coerceAtLeast(1)

    val filteredStatuses = remember(statuses, selectedFilter) {
        when (selectedFilter) {
            ChallengeFilter.ALL -> statuses
            ChallengeFilter.CLAIMABLE -> statuses.filter { it.isClaimable }
            ChallengeFilter.IN_PROGRESS -> statuses.filter { !it.isCompleted }
            ChallengeFilter.CLAIMED -> statuses.filter { it.isClaimed }
        }
    }

    val summaryProgress by animateFloatAsState(
        targetValue = completedCount.toFloat() / totalCount.toFloat(),
        label = "challenges_summary_progress",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Text(
            text = stringResource(R.string.challenges_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.challenges_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Overall Challenges Summary Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (isWhiteHub) 0.16f else 0.14f),
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ),
                )
                .border(
                    width = 1.2.dp,
                    color = accentColor.copy(alpha = if (isWhiteHub) 0.65f else 0.45f),
                    shape = RoundedCornerShape(20.dp),
                )
                .padding(14.dp)
                .testTag("challenges_summary_card"),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        tint = readableAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.challenges_summary_completed),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = "$completedCount / ${statuses.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = readableAccent,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { summaryProgress },
                color = accentColor,
                trackColor = if (isWhiteHub) CyberWhiteTrack else SpaceObsidian,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.South,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.challenges_order_hint),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (claimableCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(SolarGold.copy(alpha = if (isWhiteHub) 0.24f else 0.18f))
                            .border(1.dp, SolarGold.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("challenges_claimable_pill"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = readableGold,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.challenges_ready_to_claim, claimableCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = readableGold,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick Filter Chips Row (keeps easiest -> hardest ascending order inside each view)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("challenges_filter_row"),
        ) {
            ChallengeFilterChip(
                label = stringResource(R.string.challenges_filter_all, statuses.size),
                selected = selectedFilter == ChallengeFilter.ALL,
                chipAccent = accentColor,
                onClick = { selectedFilter = ChallengeFilter.ALL },
                tag = "challenge_filter_all",
            )
            ChallengeFilterChip(
                label = stringResource(R.string.challenges_filter_claimable, claimableCount),
                selected = selectedFilter == ChallengeFilter.CLAIMABLE,
                chipAccent = if (claimableCount > 0) SolarGold else accentColor,
                highlightDot = claimableCount > 0,
                onClick = { selectedFilter = ChallengeFilter.CLAIMABLE },
                tag = "challenge_filter_claimable",
            )
            ChallengeFilterChip(
                label = stringResource(R.string.challenges_filter_in_progress, inProgressCount),
                selected = selectedFilter == ChallengeFilter.IN_PROGRESS,
                chipAccent = accentColor,
                onClick = { selectedFilter = ChallengeFilter.IN_PROGRESS },
                tag = "challenge_filter_in_progress",
            )
            ChallengeFilterChip(
                label = stringResource(R.string.challenges_filter_claimed, claimedCount),
                selected = selectedFilter == ChallengeFilter.CLAIMED,
                chipAccent = ToxicLime,
                onClick = { selectedFilter = ChallengeFilter.CLAIMED },
                tag = "challenge_filter_claimed",
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredStatuses.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 12.dp),
            ) {
                ChallengeFilterEmptyState(
                    filter = selectedFilter,
                    accentColor = accentColor,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("challenges_list"),
            ) {
                items(
                    items = filteredStatuses,
                    key = { it.definition.id },
                ) { status ->
                    ChallengeCard(
                        status = status,
                        onClaim = { onClaimChallenge(status.definition.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChallengeFilterChip(
    label: String,
    selected: Boolean,
    chipAccent: Color,
    highlightDot: Boolean = false,
    onClick: () -> Unit,
    tag: String,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableChipAccent = chipAccent.forHubText(isWhiteHub)
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            chipAccent.copy(alpha = if (isWhiteHub) 0.24f else 0.20f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        label = "filter_chip_bg_$tag",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) chipAccent else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = chipAccent),
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag(tag),
    ) {
        if (highlightDot) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(SolarGold),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
            color = if (selected) readableChipAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ChallengeFilterEmptyState(
    filter: ChallengeFilter,
    accentColor: Color,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val stateAccent = when (filter) {
        ChallengeFilter.CLAIMABLE -> SolarGold
        ChallengeFilter.IN_PROGRESS -> ToxicLime
        ChallengeFilter.CLAIMED -> accentColor
        ChallengeFilter.ALL -> accentColor
    }
    val readableStateAccent = stateAccent.forHubText(isWhiteHub)
    val icon = when (filter) {
        ChallengeFilter.CLAIMABLE -> Icons.Rounded.Bolt
        ChallengeFilter.IN_PROGRESS -> Icons.Rounded.CheckCircle
        ChallengeFilter.CLAIMED -> Icons.Rounded.AutoAwesome
        ChallengeFilter.ALL -> Icons.Rounded.TaskAlt
    }
    val titleRes = when (filter) {
        ChallengeFilter.CLAIMABLE -> R.string.challenges_empty_claimable_title
        ChallengeFilter.IN_PROGRESS -> R.string.challenges_empty_in_progress_title
        ChallengeFilter.CLAIMED -> R.string.challenges_empty_claimed_title
        ChallengeFilter.ALL -> R.string.challenges_empty_claimable_title
    }
    val descRes = when (filter) {
        ChallengeFilter.CLAIMABLE -> R.string.challenges_empty_claimable_desc
        ChallengeFilter.IN_PROGRESS -> R.string.challenges_empty_in_progress_desc
        ChallengeFilter.CLAIMED -> R.string.challenges_empty_claimed_desc
        ChallengeFilter.ALL -> R.string.challenges_empty_claimable_desc
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, stateAccent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .padding(horizontal = 24.dp, vertical = 28.dp)
            .testTag("challenges_empty_state"),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(stateAccent.copy(alpha = if (isWhiteHub) 0.22f else 0.16f)),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = readableStateAccent,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(descRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChallengeCard(
    status: ChallengeStatus,
    onClaim: () -> Unit,
) {
    val def = status.definition
    val isWhiteHub = LocalIsWhiteHub.current
    val tierColor = def.tier.accentColor
    val readableTierColor = tierColor.forHubText(isWhiteHub)
    val readableGold = SolarGold.forHubText(isWhiteHub)
    val readableLime = ToxicLime.forHubText(isWhiteHub)

    val borderColor by animateColorAsState(
        targetValue = when {
            status.isClaimable -> SolarGold
            status.isClaimed -> ToxicLime.copy(alpha = if (isWhiteHub) 0.65f else 0.45f)
            else -> tierColor.copy(alpha = if (isWhiteHub) 0.45f else 0.30f)
        },
        label = "challenge_border_${def.id}",
    )

    val animatedFraction by animateFloatAsState(
        targetValue = status.progressFraction,
        label = "challenge_progress_${def.id}",
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    ),
                ),
            )
            .border(
                width = if (status.isClaimable) 1.8.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(20.dp),
            )
            .padding(14.dp)
            .testTag("challenge_card_${def.id}"),
    ) {
        // Top row: difficulty order & tier badge + reward badge
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(tierColor.copy(alpha = if (isWhiteHub) 0.20f else 0.16f))
                        .border(1.dp, tierColor.copy(alpha = 0.60f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "#${def.difficultyOrder} • ${stringResource(def.tier.labelResId)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = readableTierColor,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(SolarGold.copy(alpha = if (isWhiteHub) 0.22f else 0.15f))
                    .border(1.dp, SolarGold.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = readableGold,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "+${def.rewardSparks}",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = readableGold,
                )
            }
        }

        // Title & description
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = stringResource(def.titleResId),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(def.descriptionResId),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Progress bar + numeric counter
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                LinearProgressIndicator(
                    progress = { animatedFraction },
                    color = when {
                        status.isClaimed -> ToxicLime
                        status.isClaimable -> SolarGold
                        else -> tierColor
                    },
                    trackColor = if (isWhiteHub) CyberWhiteTrack else SpaceObsidian,
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "${status.clampedProgress} / ${def.targetValue}",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Status / Manual Claim CTA
        when {
            status.isClaimable -> {
                Button(
                    onClick = onClaim,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarGold,
                        contentColor = SolarGold.forHubContentOnFill(),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("claim_challenge_${def.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.challenges_claim_button, def.rewardSparks),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            status.isClaimed -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ToxicLime.copy(alpha = if (isWhiteHub) 0.16f else 0.12f))
                        .border(1.dp, ToxicLime.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
                        .padding(vertical = 8.dp)
                        .testTag("claimed_challenge_${def.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = readableLime,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.challenges_claimed_badge),
                        style = MaterialTheme.typography.labelLarge,
                        color = readableLime,
                    )
                }
            }

            else -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .padding(vertical = 7.dp),
                ) {
                    Text(
                        text = stringResource(R.string.challenges_in_progress_badge),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 760)
@Composable
private fun ChallengesSectionPreview() {
    NeonSnakeTheme(isWhiteHub = true) {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
            ChallengesSection(
                progress = PlayerProgress(
                    totalFoodEaten = 24,
                    totalLootOrbsEaten = 12,
                    bestSurvivalEasySec = 38,
                    totalBoostSecondsUsed = 9,
                    collectedBoosterTypes = setOf("MAGNET", "SCORE_2X"),
                    claimedChallengeIds = setOf("ch_food_20"),
                    isWhiteHubEnabled = true,
                ),
                accentColor = NeonCyan,
                onClaimChallenge = {},
            )
        }
    }
}
