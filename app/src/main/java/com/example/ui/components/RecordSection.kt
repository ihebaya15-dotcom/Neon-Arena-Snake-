package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.game.model.PlayerProgress
import com.example.ui.theme.CyberWhiteTrack
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.LocalIsWhiteHub
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarGold
import com.example.ui.theme.SpaceObsidian
import com.example.ui.theme.ToxicLime
import com.example.ui.theme.forHubText

@Composable
fun RecordSection(
    progress: PlayerProgress,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableAccent = accentColor.forHubText(isWhiteHub)
    val readableGold = SolarGold.forHubText(isWhiteHub)
    val readableLime = ToxicLime.forHubText(isWhiteHub)
    val collectionRatio = (progress.totalUnlockedItemsCount.toFloat() /
        progress.totalCatalogItemsCount.coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.record_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(14.dp))

        // Collection Progress Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, accentColor.copy(alpha = if (isWhiteHub) 0.65f else 0.45f), RoundedCornerShape(20.dp))
                .padding(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.record_collection_progress),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${progress.totalUnlockedItemsCount} / ${progress.totalCatalogItemsCount}",
                    style = MaterialTheme.typography.titleMedium,
                    color = readableAccent,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { collectionRatio },
                color = accentColor,
                trackColor = if (isWhiteHub) CyberWhiteTrack else SpaceObsidian,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2x3 Stats Grid
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            RecordMetricCard(
                label = stringResource(R.string.record_best_score),
                value = progress.bestScore.toString(),
                valueColor = readableGold,
                modifier = Modifier.weight(1f),
            )
            RecordMetricCard(
                label = stringResource(R.string.record_total_kills),
                value = progress.totalEliminations.toString(),
                valueColor = readableLime,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            RecordMetricCard(
                label = stringResource(R.string.record_total_matches),
                value = progress.totalMatches.toString(),
                valueColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            RecordMetricCard(
                label = stringResource(R.string.record_best_rank),
                value = if (progress.bestRank > 0) "#${progress.bestRank}" else "-",
                valueColor = readableAccent,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            RecordMetricCard(
                label = stringResource(R.string.record_total_sparks),
                value = progress.totalSparksEarned.toString(),
                valueColor = readableGold,
                modifier = Modifier.weight(1f),
            )
            RecordMetricCard(
                label = stringResource(R.string.record_food_eaten),
                value = progress.totalFoodEaten.toString(),
                valueColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.record_achievements_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val allUnlocked = progress.unlockedAchievementsCount == progress.totalAchievementsCount
            val countChipColor = if (allUnlocked) SolarGold else accentColor
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(countChipColor.copy(alpha = if (isWhiteHub) 0.20f else 0.14f))
                    .border(1.dp, countChipColor.copy(alpha = 0.60f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "${progress.unlockedAchievementsCount} / ${progress.totalAchievementsCount}",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    color = countChipColor.forHubText(isWhiteHub),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(bottom = 18.dp),
        ) {
            AchievementRow(
                title = stringResource(R.string.ach_first_blood_title),
                description = stringResource(R.string.ach_first_blood_desc),
                icon = Icons.Rounded.Whatshot,
                badgeColor = DangerCrimson,
                unlocked = progress.isFirstBloodUnlocked,
                testTag = "achievement_first_blood",
            )
            AchievementRow(
                title = stringResource(R.string.ach_high_roller_title),
                description = stringResource(R.string.ach_high_roller_desc),
                icon = Icons.Rounded.WorkspacePremium,
                badgeColor = SolarGold,
                unlocked = progress.isHighRollerUnlocked,
                testTag = "achievement_high_roller",
            )
            AchievementRow(
                title = stringResource(R.string.ach_collector_title),
                description = stringResource(R.string.ach_collector_desc),
                icon = Icons.Rounded.AutoAwesome,
                badgeColor = PlasmaMagenta,
                unlocked = progress.isCollectorUnlocked,
                testTag = "achievement_collector",
            )
            AchievementRow(
                title = stringResource(R.string.ach_veteran_title),
                description = stringResource(R.string.ach_veteran_desc),
                icon = Icons.Rounded.MilitaryTech,
                badgeColor = NeonCyan,
                unlocked = progress.isVeteranUnlocked,
                testTag = "achievement_veteran",
            )
        }
    }
}

@Composable
private fun RecordMetricCard(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(vertical = 14.dp, horizontal = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = valueColor,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AchievementRow(
    title: String,
    description: String,
    icon: ImageVector,
    badgeColor: Color,
    unlocked: Boolean,
    testTag: String,
) {
    val isWhiteHub = LocalIsWhiteHub.current
    val readableBadge = badgeColor.forHubText(isWhiteHub)
    val badgeLime = ToxicLime.forHubText(isWhiteHub)
    val emblemIconTint = if (unlocked) {
        readableBadge
    } else {
        readableBadge.copy(alpha = if (isWhiteHub) 0.58f else 0.48f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (unlocked) {
                    Brush.horizontalGradient(
                        colors = listOf(
                            badgeColor.copy(alpha = if (isWhiteHub) 0.14f else 0.12f),
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                } else {
                    Brush.horizontalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                },
            )
            .border(
                width = if (unlocked) 1.3.dp else 1.dp,
                color = if (unlocked) {
                    badgeColor.copy(alpha = if (isWhiteHub) 0.72f else 0.55f)
                } else {
                    MaterialTheme.colorScheme.outline
                },
                shape = RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(46.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = if (unlocked) {
                                listOf(
                                    badgeColor.copy(alpha = if (isWhiteHub) 0.30f else 0.28f),
                                    badgeColor.copy(alpha = if (isWhiteHub) 0.14f else 0.10f),
                                )
                            } else {
                                listOf(
                                    badgeColor.copy(alpha = if (isWhiteHub) 0.12f else 0.10f),
                                    MaterialTheme.colorScheme.surface,
                                )
                            },
                        ),
                    )
                    .border(
                        width = if (unlocked) 1.4.dp else 1.dp,
                        color = if (unlocked) {
                            badgeColor.copy(alpha = 0.75f)
                        } else {
                            badgeColor.copy(alpha = 0.28f)
                        },
                        shape = CircleShape,
                    ),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = emblemIconTint,
                    modifier = Modifier.size(23.dp),
                )
            }
            if (!unlocked) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (unlocked) {
            Icon(
                imageVector = Icons.Rounded.Verified,
                contentDescription = null,
                tint = badgeLime,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 700)
@Composable
private fun RecordSectionPreview() {
    NeonSnakeTheme(isWhiteHub = true) {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
            RecordSection(
                progress = PlayerProgress(
                    sparksBalance = 420,
                    totalSparksEarned = 680,
                    bestScore = 2140,
                    totalMatches = 7,
                    totalEliminations = 9,
                    totalFoodEaten = 190,
                    bestRank = 1,
                    isWhiteHubEnabled = true,
                ),
                accentColor = NeonCyan,
            )
        }
    }
}
