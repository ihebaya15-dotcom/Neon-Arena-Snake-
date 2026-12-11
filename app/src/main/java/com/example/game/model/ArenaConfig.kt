package com.example.game.model

object ArenaConfig {
    const val ARENA_WIDTH = 7000f
    const val ARENA_HEIGHT = 7000f
    const val GRID_CELL_SIZE = 140f
    const val SPATIAL_CELL_SIZE = 500f

    const val TARGET_FOOD_COUNT = 750
    const val MAX_ACTIVE_LOOT_ORBS = 400
    const val FOOD_SPAWN_MARGIN = 90f
    const val FOOD_MAGNET_RADIUS = 58f
    const val FOOD_EAT_RADIUS = 26f

    const val LOOT_ORB_RADIUS = 13.0f
    const val LOOT_ORB_POINTS = 80
    const val LOOT_ORB_GROWTH = 1.35f

    const val NATURAL_ORB_SMALL_POINTS = 5
    const val NATURAL_ORB_SMALL_GROWTH = 0.35f
    const val NATURAL_ORB_MEDIUM_POINTS = 12
    const val NATURAL_ORB_MEDIUM_GROWTH = 0.72f
    const val NATURAL_ORB_LARGE_POINTS = 25
    const val NATURAL_ORB_LARGE_GROWTH = 1.25f
    const val BOOST_DROP_ORB_POINTS = 3
    const val BOOST_DROP_ORB_GROWTH = 0.25f

    const val BASE_SPEED = 250f
    const val MIN_ANALOG_SPEED_FACTOR = 0.72f
    const val BOOST_SPEED_MULTIPLIER = 2.0f
    const val MAX_TURN_RATE_RAD_PER_SEC = 5.6f

    const val INITIAL_SEGMENT_COUNT = 20
    const val MIN_BOOST_SEGMENT_COUNT = 10
    const val SEGMENT_SPACING = 13.5f
    const val PATH_SAMPLE_STEP = 4.0f
    const val BASE_HEAD_RADIUS = 17f
    const val BASE_BODY_RADIUS = 14.5f

    const val BOOST_LENGTH_DRAIN_PER_SEC = 4.2f
    const val BOOST_PELLET_DROP_INTERVAL_SEC = 0.16f
    const val MAX_DELTA_TIME_SEC = 0.05f

    // Calm Wall Proximity Warning
    const val WALL_WARNING_DISTANCE = 450f
    const val WALL_PULSE_INTERVAL_MAX_SEC = 0.90f
    const val WALL_PULSE_INTERVAL_MIN_SEC = 0.52f

    // Phase 2: Bots & Combat (Default Hard baseline; active values scale via DifficultyTuning)
    const val MIN_BOT_COUNT = 18
    const val TARGET_BOT_COUNT = 20
    const val MAX_BOT_COUNT = 22
    const val SPAWN_PROTECTION_SEC = 1.8f
    const val BOT_SPAWN_MARGIN = 450f
    const val BOT_MIN_DIST_FROM_PLAYER = 950f
    const val BOT_MIN_DIST_FROM_OTHER_HEAD = 360f
    const val COMBAT_HITBOX_SCALE = 0.80f
    const val ELIMINATION_BONUS_POINTS = 220
    const val ELIMINATION_VICTIM_SCORE_SHARE = 0.20f
    const val LEADER_BOUNTY_BASE_MULTIPLIER = 2

    // Arena Boosters (shared by player and AI bots)
    const val TARGET_BOOSTER_COUNT = 12
    const val BOOSTER_PICKUP_RADIUS = 34f
    const val BOOSTER_LIFE_SEC = 45f
    const val BOOSTER_RESPAWN_COOLDOWN_SEC = 1.0f
    const val MAGNET_BOOSTER_DURATION_SEC = 11.0f
    const val MAGNET_BOOSTER_RADIUS = 250f
    const val MAGNET_BOOSTER_PULL_SPEED = 780f
    const val SCORE_2X_DURATION_SEC = 12.0f
    const val FREE_TURBO_DURATION_SEC = 9.0f
    const val PHASE_SHIFT_DURATION_SEC = 4.0f
    const val PHASE_SHIFT_EXIT_GRACE_SEC = 0.35f
    const val PHASE_SHIFT_MAX_GRACE_SEC = 1.0f
    const val PHASE_SHIFT_WARNING_SEC = 1.0f
    const val PHASE_SHIFT_WARNING_PULSE_MAX_SEC = 0.34f
    const val PHASE_SHIFT_WARNING_PULSE_MIN_SEC = 0.22f

    fun computeGrowthRadiusOffset(segmentCount: Int): Float {
        val delta = segmentCount - INITIAL_SEGMENT_COUNT
        return if (delta >= 0) {
            (kotlin.math.sqrt(delta.toFloat()) * 0.78f).coerceIn(0f, 11.5f)
        } else {
            (delta * 0.25f).coerceIn(-2.0f, 0f)
        }
    }

    fun computeHeadRadius(segmentCount: Int): Float =
        BASE_HEAD_RADIUS + computeGrowthRadiusOffset(segmentCount)

    fun computeBodyRadius(segmentCount: Int): Float =
        BASE_BODY_RADIUS + computeGrowthRadiusOffset(segmentCount) * 0.9f
}

data class DifficultyProfile(
    val targetBots: Int,
    val minBots: Int,
    val maxBots: Int,
    val apexCount: Int,
    val apexMinSize: Int,
    val apexMaxSize: Int,
    val heavyCount: Int,
    val heavyMinSize: Int,
    val heavyMaxSize: Int,
    val midCount: Int,
    val midMinSize: Int,
    val midMaxSize: Int,
    val smallMinSize: Int,
    val smallMaxSize: Int,
    val respawnDelaySec: Float,
    val targetFoodCount: Int,
)

object DifficultyTuning {
    val EASY = DifficultyProfile(
        targetBots = 14,
        minBots = 12,
        maxBots = 16,
        apexCount = 1,
        apexMinSize = 115,
        apexMaxSize = 148,
        heavyCount = 3,
        heavyMinSize = 58,
        heavyMaxSize = 96,
        midCount = 4,
        midMinSize = 28,
        midMaxSize = 52,
        smallMinSize = 12,
        smallMaxSize = 25,
        respawnDelaySec = 1.8f,
        targetFoodCount = 900,
    )

    val MEDIUM = DifficultyProfile(
        targetBots = 17,
        minBots = 15,
        maxBots = 19,
        apexCount = 2,
        apexMinSize = 145,
        apexMaxSize = 195,
        heavyCount = 4,
        heavyMinSize = 65,
        heavyMaxSize = 120,
        midCount = 5,
        midMinSize = 30,
        midMaxSize = 58,
        smallMinSize = 12,
        smallMaxSize = 26,
        respawnDelaySec = 0.9f,
        targetFoodCount = ArenaConfig.TARGET_FOOD_COUNT,
    )

    val HARD = DifficultyProfile(
        targetBots = 20,
        minBots = 18,
        maxBots = 22,
        apexCount = 2,
        apexMinSize = 165,
        apexMaxSize = 230,
        heavyCount = 5,
        heavyMinSize = 78,
        heavyMaxSize = 138,
        midCount = 6,
        midMinSize = 34,
        midMaxSize = 70,
        smallMinSize = 12,
        smallMaxSize = 28,
        respawnDelaySec = 0.25f,
        targetFoodCount = ArenaConfig.TARGET_FOOD_COUNT,
    )

    fun profileFor(difficulty: BotDifficulty): DifficultyProfile {
        return when (difficulty) {
            BotDifficulty.EASY -> EASY
            BotDifficulty.MEDIUM -> MEDIUM
            BotDifficulty.HARD -> HARD
        }
    }
}
