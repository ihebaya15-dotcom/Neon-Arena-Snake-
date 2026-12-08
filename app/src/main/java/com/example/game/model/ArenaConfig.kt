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

    // Temporary Arena Boosters (player-only pickups)
    const val TARGET_BOOSTER_COUNT = 8
    const val BOOSTER_PICKUP_RADIUS = 34f
    const val BOOSTER_LIFE_SEC = 45f
    const val BOOSTER_RESPAWN_COOLDOWN_SEC = 1.8f
    const val MAGNET_BOOSTER_DURATION_SEC = 11.0f
    const val MAGNET_BOOSTER_RADIUS = 250f
    const val MAGNET_BOOSTER_PULL_SPEED = 780f
    const val SCORE_2X_DURATION_SEC = 12.0f
    const val FREE_TURBO_DURATION_SEC = 9.0f
}

data class DifficultyProfile(
    val targetBots: Int,
    val minBots: Int,
    val maxBots: Int,
    val tier1MinSize: Int,
    val tier1RandomSpan: Int,
    val tier2MinSize: Int,
    val tier2RandomSpan: Int,
    val tier3MinSize: Int,
    val tier3RandomSpan: Int,
    val respawnDelaySec: Float,
    val targetFoodCount: Int,
)

object DifficultyTuning {
    val EASY = DifficultyProfile(
        targetBots = 14,
        minBots = 12,
        maxBots = 16,
        tier1MinSize = 34,
        tier1RandomSpan = 9,   // 34..42 segments
        tier2MinSize = 22,
        tier2RandomSpan = 7,   // 22..28 segments
        tier3MinSize = 14,
        tier3RandomSpan = 6,   // 14..19 segments
        respawnDelaySec = 1.8f,
        targetFoodCount = 900,
    )

    val MEDIUM = DifficultyProfile(
        targetBots = 17,
        minBots = 15,
        maxBots = 19,
        tier1MinSize = 50,
        tier1RandomSpan = 13,  // 50..62 segments
        tier2MinSize = 28,
        tier2RandomSpan = 11,  // 28..38 segments
        tier3MinSize = 16,
        tier3RandomSpan = 9,   // 16..24 segments
        respawnDelaySec = 0.9f,
        targetFoodCount = ArenaConfig.TARGET_FOOD_COUNT,
    )

    val HARD = DifficultyProfile(
        targetBots = 20,
        minBots = 18,
        maxBots = 22,
        tier1MinSize = 75,
        tier1RandomSpan = 21,  // 75..95 segments
        tier2MinSize = 38,
        tier2RandomSpan = 15,  // 38..52 segments
        tier3MinSize = 16,
        tier3RandomSpan = 12,  // 16..27 segments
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
