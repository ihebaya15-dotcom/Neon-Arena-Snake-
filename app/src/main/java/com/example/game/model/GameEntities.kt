package com.example.game.model

import androidx.compose.ui.graphics.Color

/**
 * Primitive FloatArray-backed circular ring buffer storing 2D (x, y) path history
 * with zero per-frame object allocations.
 */
class PathRingBuffer(initialCapacity: Int = 1024) {
    private var xs = FloatArray(initialCapacity.coerceAtLeast(16))
    private var ys = FloatArray(initialCapacity.coerceAtLeast(16))
    private var headIdx = 0

    var size: Int = 0
        private set

    fun clear() {
        headIdx = 0
        size = 0
    }

    fun pushNewest(x: Float, y: Float) {
        if (size == xs.size) {
            grow()
        }
        val writeIdx = (headIdx + size) % xs.size
        xs[writeIdx] = x
        ys[writeIdx] = y
        size++
    }

    fun dropOldest(count: Int) {
        val toDrop = count.coerceIn(0, size)
        if (toDrop == 0) return
        headIdx = (headIdx + toDrop) % xs.size
        size -= toDrop
    }

    fun xFromNewest(reverseOffset: Int): Float {
        val logicalIdx = size - 1 - reverseOffset
        return xs[(headIdx + logicalIdx) % xs.size]
    }

    fun yFromNewest(reverseOffset: Int): Float {
        val logicalIdx = size - 1 - reverseOffset
        return ys[(headIdx + logicalIdx) % ys.size]
    }

    fun oldestX(): Float = xs[headIdx]

    fun oldestY(): Float = ys[headIdx]

    private fun grow() {
        val oldCap = xs.size
        val newCap = oldCap * 2
        val newXs = FloatArray(newCap)
        val newYs = FloatArray(newCap)
        val firstPart = oldCap - headIdx
        System.arraycopy(xs, headIdx, newXs, 0, firstPart)
        System.arraycopy(ys, headIdx, newYs, 0, firstPart)
        if (headIdx > 0) {
            System.arraycopy(xs, 0, newXs, firstPart, headIdx)
            System.arraycopy(ys, 0, newYs, firstPart, headIdx)
        }
        xs = newXs
        ys = newYs
        headIdx = 0
    }
}

enum class BotPersonality {
    HUNTER,
    SCAVENGER,
    TACTICIAN,
}

enum class BotDifficulty(
    val reactionIntervalFrames: Int,
    val boostDurationScale: Float,
    val senseRadius: Float,
    val playerPriorityWeight: Float,
    val topThreePlayerWeightScale: Float,
    val leaderPlayerWeightScale: Float,
    val topThreeInterceptRangeBonus: Float,
    val aggressiveSharePercent: Int,
    val interceptRangeFactor: Float,
    val minBoostSpareSegments: Int,
    val hunterMinBoostHoldSec: Float,
    val hunterMaxBoostHoldSec: Float,
) {
    EASY(
        reactionIntervalFrames = 4,
        boostDurationScale = 0.65f,
        senseRadius = 600f,
        playerPriorityWeight = 1.20f,
        topThreePlayerWeightScale = 0.88f,
        leaderPlayerWeightScale = 0.82f,
        topThreeInterceptRangeBonus = 1.0f,
        aggressiveSharePercent = 50,
        interceptRangeFactor = 0.72f,
        minBoostSpareSegments = 7,
        hunterMinBoostHoldSec = 0.42f,
        hunterMaxBoostHoldSec = 0.65f,
    ),
    MEDIUM(
        reactionIntervalFrames = 2,
        boostDurationScale = 1.0f,
        senseRadius = 900f,
        playerPriorityWeight = 0.70f,
        topThreePlayerWeightScale = 0.72f,
        leaderPlayerWeightScale = 0.62f,
        topThreeInterceptRangeBonus = 1.12f,
        aggressiveSharePercent = 76,
        interceptRangeFactor = 1.0f,
        minBoostSpareSegments = 4,
        hunterMinBoostHoldSec = 0.70f,
        hunterMaxBoostHoldSec = 1.05f,
    ),
    HARD(
        reactionIntervalFrames = 1,
        boostDurationScale = 1.35f,
        senseRadius = 1150f,
        playerPriorityWeight = 0.45f,
        topThreePlayerWeightScale = 0.65f,
        leaderPlayerWeightScale = 0.55f,
        topThreeInterceptRangeBonus = 1.20f,
        aggressiveSharePercent = 90,
        interceptRangeFactor = 1.25f,
        minBoostSpareSegments = 4,
        hunterMinBoostHoldSec = 0.95f,
        hunterMaxBoostHoldSec = 1.45f,
    ),
}

data class Vec2(
    var x: Float,
    var y: Float,
)

data class FoodOrb(
    val id: Int,
    var x: Float,
    var y: Float,
    val radius: Float,
    val points: Int,
    val growthValue: Float,
    val colorIndex: Int,
    val pulsePhase: Float,
    val isBoostDrop: Boolean = false,
    val isLootDrop: Boolean = false,
    var isConsumed: Boolean = false,
)

data class DeathBurstParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var lifeSec: Float,
    val maxLifeSec: Float,
    val radius: Float,
    val color: Color,
)

enum class NeonSparkStyle {
    STREAK,
    EMBER,
}

data class NeonSparkParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var lifeSec: Float,
    val maxLifeSec: Float,
    val thickness: Float,
    val tailScale: Float,
    val dragPer60FpsFrame: Float,
    val primaryColor: Color,
    val highlightColor: Color,
    val style: NeonSparkStyle,
)

data class NeonShockwaveRing(
    val x: Float,
    val y: Float,
    val startRadius: Float,
    var radius: Float,
    val maxRadius: Float,
    var lifeSec: Float,
    val maxLifeSec: Float,
    val strokeWidth: Float,
    val color: Color,
    val highlightColor: Color,
)

data class SnakeEntity(
    val id: String,
    val displayName: String,
    val isPlayer: Boolean,
    val skin: SnakeSkin,
    var headX: Float,
    var headY: Float,
    var angleRadians: Float,
    var currentSpeed: Float,
    var targetLength: Float,
    var score: Int,
    var foodEatenCount: Int,
    var eliminationsCount: Int = 0,
    var isBoosting: Boolean = false,
    var boostDropAccumulatorSec: Float = 0f,
    var isMagnetBoosterActive: Boolean = false,
    var isScore2xBoosterActive: Boolean = false,
    var isFreeTurboActive: Boolean = false,
    var isPhaseShiftActive: Boolean = false,
    var magnetRemainingSec: Float = 0f,
    var score2xRemainingSec: Float = 0f,
    var freeTurboRemainingSec: Float = 0f,
    var phaseShiftRemainingSec: Float = 0f,
    var phaseExitGraceSec: Float = 0f,
    var phaseGraceElapsedSec: Float = 0f,
    var phaseShiftJustExpired: Boolean = false,
    var phaseGraceJustExhausted: Boolean = false,
    var spawnProtectionSec: Float = 0f,
    var isLeader: Boolean = false,
    var isAlive: Boolean = true,
    val personality: BotPersonality? = null,
    val trailStyle: TrailStyle = TrailStyle.CLASSIC_GLOW,
    val eyeStyle: EyeStyle = EyeStyle.CYBER_ROUND,
    var headRadius: Float = ArenaConfig.BASE_HEAD_RADIUS,
    var bodyRadius: Float = ArenaConfig.BASE_BODY_RADIUS,
    val segments: MutableList<Vec2> = mutableListOf(),
    val pathHistory: PathRingBuffer = PathRingBuffer(),
) {
    val isPhaseIntangible: Boolean
        get() = isPhaseShiftActive || phaseShiftRemainingSec > 0f || phaseExitGraceSec > 0f

    fun activateBooster(type: ArenaBoosterType) {
        when (type) {
            ArenaBoosterType.MAGNET -> {
                magnetRemainingSec = type.durationSec
                isMagnetBoosterActive = true
            }
            ArenaBoosterType.SCORE_2X -> {
                score2xRemainingSec = type.durationSec
                isScore2xBoosterActive = true
            }
            ArenaBoosterType.FREE_TURBO -> {
                freeTurboRemainingSec = type.durationSec
                isFreeTurboActive = true
            }
            ArenaBoosterType.PHASE_SHIFT -> {
                phaseShiftRemainingSec = type.durationSec
                isPhaseShiftActive = true
                phaseExitGraceSec = 0f
                phaseGraceElapsedSec = 0f
                phaseShiftJustExpired = false
                phaseGraceJustExhausted = false
            }
        }
    }

    fun startPhaseExitGrace(graceSeconds: Float = ArenaConfig.PHASE_SHIFT_EXIT_GRACE_SEC) {
        phaseExitGraceSec = graceSeconds.coerceAtLeast(0f)
        phaseGraceElapsedSec = 0f
        phaseShiftJustExpired = false
        phaseGraceJustExhausted = false
    }

    fun extendPhaseExitGrace(extraSeconds: Float) {
        if (extraSeconds <= 0f) return
        phaseExitGraceSec = extraSeconds
        phaseGraceJustExhausted = false
    }

    fun clearPhaseExitGrace() {
        phaseExitGraceSec = 0f
        phaseGraceElapsedSec = 0f
        phaseShiftJustExpired = false
        phaseGraceJustExhausted = false
    }

    fun tickBoosters(dtSeconds: Float) {
        if (magnetRemainingSec > 0f) {
            magnetRemainingSec = (magnetRemainingSec - dtSeconds).coerceAtLeast(0f)
        }
        isMagnetBoosterActive = magnetRemainingSec > 0f

        if (score2xRemainingSec > 0f) {
            score2xRemainingSec = (score2xRemainingSec - dtSeconds).coerceAtLeast(0f)
        }
        isScore2xBoosterActive = score2xRemainingSec > 0f

        if (freeTurboRemainingSec > 0f) {
            freeTurboRemainingSec = (freeTurboRemainingSec - dtSeconds).coerceAtLeast(0f)
        }
        isFreeTurboActive = freeTurboRemainingSec > 0f

        phaseShiftJustExpired = false
        phaseGraceJustExhausted = false
        if (phaseShiftRemainingSec > 0f) {
            phaseShiftRemainingSec = (phaseShiftRemainingSec - dtSeconds).coerceAtLeast(0f)
            isPhaseShiftActive = phaseShiftRemainingSec > 0f
            if (phaseShiftRemainingSec == 0f) {
                phaseShiftJustExpired = true
            }
        } else if (isPhaseShiftActive) {
            isPhaseShiftActive = false
            phaseShiftJustExpired = true
        }

        if (phaseExitGraceSec > 0f) {
            phaseGraceElapsedSec += dtSeconds
            phaseExitGraceSec = (phaseExitGraceSec - dtSeconds).coerceAtLeast(0f)
            if (phaseExitGraceSec == 0f) {
                phaseGraceJustExhausted = true
            }
        }
    }

    fun clearBoosters() {
        magnetRemainingSec = 0f
        score2xRemainingSec = 0f
        freeTurboRemainingSec = 0f
        phaseShiftRemainingSec = 0f
        phaseExitGraceSec = 0f
        phaseGraceElapsedSec = 0f
        phaseShiftJustExpired = false
        phaseGraceJustExhausted = false
        isMagnetBoosterActive = false
        isScore2xBoosterActive = false
        isFreeTurboActive = false
        isPhaseShiftActive = false
    }

    fun remainingBoosterSeconds(type: ArenaBoosterType): Float = when (type) {
        ArenaBoosterType.MAGNET -> magnetRemainingSec
        ArenaBoosterType.SCORE_2X -> score2xRemainingSec
        ArenaBoosterType.FREE_TURBO -> freeTurboRemainingSec
        ArenaBoosterType.PHASE_SHIFT -> phaseShiftRemainingSec
    }

    fun hasBooster(type: ArenaBoosterType): Boolean = remainingBoosterSeconds(type) > 0f
}

enum class ArenaBoosterType(
    val durationSec: Float,
    val accentColor: Color,
    val glowHighlightColor: Color,
) {
    MAGNET(
        durationSec = ArenaConfig.MAGNET_BOOSTER_DURATION_SEC,
        accentColor = Color(0xFF00F5D4),
        glowHighlightColor = Color(0xFF99FFEE),
    ),
    SCORE_2X(
        durationSec = ArenaConfig.SCORE_2X_DURATION_SEC,
        accentColor = Color(0xFFFFD60A),
        glowHighlightColor = Color(0xFFFFF399),
    ),
    FREE_TURBO(
        durationSec = ArenaConfig.FREE_TURBO_DURATION_SEC,
        accentColor = Color(0xFFFF4DA6),
        glowHighlightColor = Color(0xFFFFB3DB),
    ),
    PHASE_SHIFT(
        durationSec = ArenaConfig.PHASE_SHIFT_DURATION_SEC,
        accentColor = Color(0xFF7B61FF),
        glowHighlightColor = Color(0xFFD4C4FF),
    ),
}

data class ArenaBoosterPickup(
    val id: Int,
    val type: ArenaBoosterType,
    var x: Float,
    var y: Float,
    val radius: Float = ArenaConfig.BOOSTER_PICKUP_RADIUS,
    val pulsePhase: Float = 0f,
    var remainingLifeSec: Float = ArenaConfig.BOOSTER_LIFE_SEC,
    var isCollected: Boolean = false,
)

data class ActiveBoosterState(
    val type: ArenaBoosterType,
    val remainingSeconds: Float,
    val totalSeconds: Float,
)

data class CameraState(
    var x: Float = ArenaConfig.ARENA_WIDTH / 2f,
    var y: Float = ArenaConfig.ARENA_HEIGHT / 2f,
    var zoom: Float = 1.0f,
)

data class MiniMapBlip(
    val normX: Float,
    val normY: Float,
    val isLargeOrb: Boolean,
)

data class BotMapBlip(
    val normX: Float,
    val normY: Float,
    val color: Color,
    val isLeader: Boolean,
)

data class LeaderboardEntry(
    val snakeId: String,
    val displayName: String,
    val score: Int = 0,
    val rank: Int,
    val color: Color,
    val isPlayer: Boolean,
    val length: Int = 0,
)

data class KillFeedEvent(
    val id: Long,
    val victimName: String,
    val rewardPoints: Int,
    val isLeaderBounty: Boolean = false,
)

data class ArenaHudSnapshot(
    val score: Int = 0,
    val length: Int = ArenaConfig.INITIAL_SEGMENT_COUNT,
    val bestScore: Int = 0,
    val eliminationsCount: Int = 0,
    val elapsedSeconds: Int = 0,
    val isBoostActive: Boolean = false,
    val canBoost: Boolean = true,
    val boostBlockedByMinLength: Boolean = false,
    val spawnProtectionRemainingSec: Float = 0f,
    val playerX: Float = ArenaConfig.ARENA_WIDTH / 2f,
    val playerY: Float = ArenaConfig.ARENA_HEIGHT / 2f,
    val arenaWidth: Float = ArenaConfig.ARENA_WIDTH,
    val arenaHeight: Float = ArenaConfig.ARENA_HEIGHT,
    val playerNormX: Float = 0.5f,
    val playerNormY: Float = 0.5f,
    val playerAngleRadians: Float = 0f,
    val foodBlips: List<MiniMapBlip> = emptyList(),
    val botBlips: List<BotMapBlip> = emptyList(),
    val topThree: List<LeaderboardEntry> = emptyList(),
    val playerRankEntry: LeaderboardEntry? = null,
    val totalSnakesCount: Int = 1,
    val latestPlayerKill: KillFeedEvent? = null,
    val activeBoosters: List<ActiveBoosterState> = emptyList(),
)

enum class DeathReason {
    ARENA_BOUNDARY,
    ENEMY_BODY_COLLISION,
    HEAD_ON_COLLISION,
}

data class GameResult(
    val finalScore: Int,
    val peakLength: Int,
    val survivedSeconds: Int,
    val foodEaten: Int,
    val eliminationsCount: Int,
    val bestRank: Int,
    val isNewBest: Boolean,
    val deathReason: DeathReason = DeathReason.ARENA_BOUNDARY,
    val killerName: String? = null,
    val earnedSparks: Int = 0,
    val difficulty: BotDifficulty = BotDifficulty.MEDIUM,
    val boostersCollected: Int = 0,
    val lootOrbsEaten: Int = 0,
    val boostSecondsUsed: Int = 0,
    val collectedBoosterTypeNames: Set<String> = emptySet(),
    val boostEliminationsCount: Int = 0,
    val doubleKillCombosCount: Int = 0,
    val pacifistSurvivalSeconds: Int = 0,
)

sealed interface GamePhase {
    data object Lobby : GamePhase
    data object Playing : GamePhase
    data object Paused : GamePhase
    data class GameOver(val result: GameResult) : GamePhase
}
