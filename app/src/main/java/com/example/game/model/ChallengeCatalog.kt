package com.example.game.model

import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarGold
import com.example.ui.theme.ToxicLime

enum class ChallengeDifficultyTier(
    val orderRank: Int,
    val labelResId: Int,
    val accentColor: Color,
) {
    EASY(
        orderRank = 1,
        labelResId = R.string.challenge_tier_easy,
        accentColor = ToxicLime,
    ),
    MEDIUM(
        orderRank = 2,
        labelResId = R.string.challenge_tier_medium,
        accentColor = NeonCyan,
    ),
    HARD(
        orderRank = 3,
        labelResId = R.string.challenge_tier_hard,
        accentColor = SolarGold,
    ),
    MASTER(
        orderRank = 4,
        labelResId = R.string.challenge_tier_master,
        accentColor = PlasmaMagenta,
    ),
}

data class ChallengeDefinition(
    val id: String,
    val difficultyOrder: Int,
    val tier: ChallengeDifficultyTier,
    val titleResId: Int,
    val descriptionResId: Int,
    val targetValue: Int,
    val rewardSparks: Int,
    val progressSelector: (PlayerProgress) -> Int,
)

data class ChallengeStatus(
    val definition: ChallengeDefinition,
    val currentValue: Int,
    val isCompleted: Boolean,
    val isClaimed: Boolean,
) {
    val isClaimable: Boolean get() = isCompleted && !isClaimed
    val clampedProgress: Int get() = currentValue.coerceIn(0, definition.targetValue)
    val progressFraction: Float
        get() = (clampedProgress.toFloat() / definition.targetValue.coerceAtLeast(1)).coerceIn(0f, 1f)
}

/**
 * Progressive, permanent challenge ladder strictly ordered from easiest to hardest,
 * awarding escalating Neon Sparks upon manual claim.
 */
object ChallengeCatalog {
    val all: List<ChallengeDefinition> = listOf(
        ChallengeDefinition(
            id = "ch_food_20",
            difficultyOrder = 1,
            tier = ChallengeDifficultyTier.EASY,
            titleResId = R.string.ch_food_20_title,
            descriptionResId = R.string.ch_food_20_desc,
            targetValue = 20,
            rewardSparks = 35,
            progressSelector = { it.totalFoodEaten },
        ),
        ChallengeDefinition(
            id = "ch_loot_10",
            difficultyOrder = 2,
            tier = ChallengeDifficultyTier.EASY,
            titleResId = R.string.ch_loot_10_title,
            descriptionResId = R.string.ch_loot_10_desc,
            targetValue = 10,
            rewardSparks = 45,
            progressSelector = { it.totalLootOrbsEaten },
        ),
        ChallengeDefinition(
            id = "ch_survive_easy_30",
            difficultyOrder = 3,
            tier = ChallengeDifficultyTier.EASY,
            titleResId = R.string.ch_survive_easy_30_title,
            descriptionResId = R.string.ch_survive_easy_30_desc,
            targetValue = 30,
            rewardSparks = 50,
            progressSelector = { it.bestSurvivalEasySec },
        ),
        ChallengeDefinition(
            id = "ch_boost_time_15",
            difficultyOrder = 4,
            tier = ChallengeDifficultyTier.EASY,
            titleResId = R.string.ch_boost_time_15_title,
            descriptionResId = R.string.ch_boost_time_15_desc,
            targetValue = 15,
            rewardSparks = 60,
            progressSelector = { it.totalBoostSecondsUsed },
        ),
        ChallengeDefinition(
            id = "ch_boosters_3",
            difficultyOrder = 5,
            tier = ChallengeDifficultyTier.MEDIUM,
            titleResId = R.string.ch_boosters_3_title,
            descriptionResId = R.string.ch_boosters_3_desc,
            targetValue = 3,
            rewardSparks = 75,
            progressSelector = { it.totalBoostersCollected },
        ),
        ChallengeDefinition(
            id = "ch_all_boosters_types",
            difficultyOrder = 6,
            tier = ChallengeDifficultyTier.MEDIUM,
            titleResId = R.string.ch_all_boosters_types_title,
            descriptionResId = R.string.ch_all_boosters_types_desc,
            targetValue = 3,
            rewardSparks = 90,
            progressSelector = { it.collectedBoosterTypes.size },
        ),
        ChallengeDefinition(
            id = "ch_survive_medium_45",
            difficultyOrder = 7,
            tier = ChallengeDifficultyTier.MEDIUM,
            titleResId = R.string.ch_survive_medium_45_title,
            descriptionResId = R.string.ch_survive_medium_45_desc,
            targetValue = 45,
            rewardSparks = 100,
            progressSelector = { it.bestSurvivalMediumSec },
        ),
        ChallengeDefinition(
            id = "ch_pacifist_45",
            difficultyOrder = 8,
            tier = ChallengeDifficultyTier.MEDIUM,
            titleResId = R.string.ch_pacifist_45_title,
            descriptionResId = R.string.ch_pacifist_45_desc,
            targetValue = 45,
            rewardSparks = 110,
            progressSelector = { it.bestPacifistSurvivalSec },
        ),
        ChallengeDefinition(
            id = "ch_kills_total_3",
            difficultyOrder = 9,
            tier = ChallengeDifficultyTier.MEDIUM,
            titleResId = R.string.ch_kills_total_3_title,
            descriptionResId = R.string.ch_kills_total_3_desc,
            targetValue = 3,
            rewardSparks = 120,
            progressSelector = { it.totalEliminations },
        ),
        ChallengeDefinition(
            id = "ch_turbo_kill_1",
            difficultyOrder = 10,
            tier = ChallengeDifficultyTier.HARD,
            titleResId = R.string.ch_turbo_kill_1_title,
            descriptionResId = R.string.ch_turbo_kill_1_desc,
            targetValue = 1,
            rewardSparks = 140,
            progressSelector = { it.totalBoostEliminations },
        ),
        ChallengeDefinition(
            id = "ch_length_45",
            difficultyOrder = 11,
            tier = ChallengeDifficultyTier.HARD,
            titleResId = R.string.ch_length_45_title,
            descriptionResId = R.string.ch_length_45_desc,
            targetValue = 45,
            rewardSparks = 150,
            progressSelector = { it.bestPeakLength },
        ),
        ChallengeDefinition(
            id = "ch_survive_hard_60",
            difficultyOrder = 12,
            tier = ChallengeDifficultyTier.HARD,
            titleResId = R.string.ch_survive_hard_60_title,
            descriptionResId = R.string.ch_survive_hard_60_desc,
            targetValue = 60,
            rewardSparks = 190,
            progressSelector = { it.bestSurvivalHardSec },
        ),
        ChallengeDefinition(
            id = "ch_double_kill_window",
            difficultyOrder = 13,
            tier = ChallengeDifficultyTier.HARD,
            titleResId = R.string.ch_double_kill_window_title,
            descriptionResId = R.string.ch_double_kill_window_desc,
            targetValue = 1,
            rewardSparks = 205,
            progressSelector = { it.totalDoubleKillCombos },
        ),
        ChallengeDefinition(
            id = "ch_kills_match_3",
            difficultyOrder = 14,
            tier = ChallengeDifficultyTier.HARD,
            titleResId = R.string.ch_kills_match_3_title,
            descriptionResId = R.string.ch_kills_match_3_desc,
            targetValue = 3,
            rewardSparks = 220,
            progressSelector = { it.bestMatchEliminations },
        ),
        ChallengeDefinition(
            id = "ch_rank_1",
            difficultyOrder = 15,
            tier = ChallengeDifficultyTier.MASTER,
            titleResId = R.string.ch_rank_1_title,
            descriptionResId = R.string.ch_rank_1_desc,
            targetValue = 1,
            rewardSparks = 280,
            progressSelector = { if (it.bestRank == 1) 1 else 0 },
        ),
        ChallengeDefinition(
            id = "ch_all_modes_survivor",
            difficultyOrder = 16,
            tier = ChallengeDifficultyTier.MASTER,
            titleResId = R.string.ch_all_modes_survivor_title,
            descriptionResId = R.string.ch_all_modes_survivor_desc,
            targetValue = 3,
            rewardSparks = 320,
            progressSelector = { it.allModesThirtySecCount },
        ),
        ChallengeDefinition(
            id = "ch_survive_hard_90",
            difficultyOrder = 17,
            tier = ChallengeDifficultyTier.MASTER,
            titleResId = R.string.ch_survive_hard_90_title,
            descriptionResId = R.string.ch_survive_hard_90_desc,
            targetValue = 90,
            rewardSparks = 360,
            progressSelector = { it.bestSurvivalHardSec },
        ),
        ChallengeDefinition(
            id = "ch_all_achievements",
            difficultyOrder = 18,
            tier = ChallengeDifficultyTier.MASTER,
            titleResId = R.string.ch_all_achievements_title,
            descriptionResId = R.string.ch_all_achievements_desc,
            targetValue = 4,
            rewardSparks = 420,
            progressSelector = { it.unlockedAchievementsCount },
        ),
    )

    fun findById(id: String): ChallengeDefinition? = all.firstOrNull { it.id == id }

    fun evaluate(progress: PlayerProgress): List<ChallengeStatus> = all.map { def ->
        val raw = def.progressSelector(progress).coerceAtLeast(0)
        ChallengeStatus(
            definition = def,
            currentValue = raw,
            isCompleted = raw >= def.targetValue,
            isClaimed = def.id in progress.claimedChallengeIds,
        )
    }

    fun evaluateOne(definition: ChallengeDefinition, progress: PlayerProgress): ChallengeStatus {
        val raw = definition.progressSelector(progress).coerceAtLeast(0)
        return ChallengeStatus(
            definition = definition,
            currentValue = raw,
            isCompleted = raw >= definition.targetValue,
            isClaimed = definition.id in progress.claimedChallengeIds,
        )
    }

    fun claimableCount(progress: PlayerProgress): Int =
        all.count { def ->
            def.id !in progress.claimedChallengeIds &&
                def.progressSelector(progress) >= def.targetValue
        }

    fun totalClaimableSparks(progress: PlayerProgress): Int =
        all.sumOf { def ->
            val ready = def.id !in progress.claimedChallengeIds &&
                def.progressSelector(progress) >= def.targetValue
            if (ready) def.rewardSparks else 0
        }
}
