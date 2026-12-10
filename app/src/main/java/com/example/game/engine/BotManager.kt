package com.example.game.engine

import com.example.game.model.ArenaConfig
import com.example.game.model.BotDifficulty
import com.example.game.model.BotPersonality
import com.example.game.model.DifficultyTuning
import com.example.game.model.PathRingBuffer
import com.example.game.model.SnakeEntity
import com.example.game.model.SnakeSkins
import com.example.game.model.Vec2
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Maintains difficulty-scaled AI bots inside the 7000x7000 arena, spawning them at safe
 * random positions and managing a timed respawn queue whenever bots are eliminated.
 */
class BotManager(
    private val minBotsOverride: Int? = null,
    private val targetBotsOverride: Int? = null,
    private val maxBotsOverride: Int? = null,
    private val random: Random = Random.Default,
) {
    private data class PendingBotRespawn(
        val slot: Int,
        var remainingDelaySec: Float,
    )

    private var nextBotSerial = 1
    var activeDifficulty: BotDifficulty = BotDifficulty.MEDIUM
        private set

    private var activeMinBots: Int = minBotsOverride ?: DifficultyTuning.MEDIUM.minBots
    private var activeTargetBots: Int = targetBotsOverride ?: DifficultyTuning.MEDIUM.targetBots
    private var activeMaxBots: Int = maxBotsOverride ?: DifficultyTuning.MEDIUM.maxBots

    private val pendingRespawns = mutableListOf<PendingBotRespawn>()

    val currentMinBots: Int get() = activeMinBots
    val currentTargetBots: Int get() = activeTargetBots
    val currentMaxBots: Int get() = activeMaxBots
    val pendingRespawnCount: Int get() = pendingRespawns.size

    init {
        require(activeMinBots in 1..activeTargetBots && activeTargetBots <= activeMaxBots) {
            "Bot bounds must satisfy 1 <= minBots ($activeMinBots) <= targetBots ($activeTargetBots) <= maxBots ($activeMaxBots)"
        }
    }

    fun clearPendingRespawns() {
        pendingRespawns.clear()
    }

    fun initializeBots(
        playerSnake: SnakeEntity,
        snakes: MutableList<SnakeEntity>,
        controllers: MutableMap<String, SnakeController>,
        botSlotById: MutableMap<String, Int>,
        difficulty: BotDifficulty = BotDifficulty.MEDIUM,
    ) {
        activeDifficulty = difficulty
        val profile = DifficultyTuning.profileFor(difficulty)
        activeMinBots = minBotsOverride ?: profile.minBots
        activeTargetBots = targetBotsOverride ?: profile.targetBots
        activeMaxBots = maxBotsOverride ?: profile.maxBots
        require(activeMinBots in 1..activeTargetBots && activeTargetBots <= activeMaxBots) {
            "Bot bounds must satisfy 1 <= minBots ($activeMinBots) <= targetBots ($activeTargetBots) <= maxBots ($activeMaxBots)"
        }

        pendingRespawns.clear()
        nextBotSerial = 1

        val apexEnd = profile.apexCount
        val heavyEnd = apexEnd + profile.heavyCount
        val midEnd = heavyEnd + profile.midCount
        val smallCount = (activeTargetBots - midEnd).coerceAtLeast(1)

        for (slot in 0 until activeTargetBots) {
            val (initialSegs, initialScore) = when {
                slot < apexEnd -> {
                    val segs = sampleStratifiedBandSize(
                        indexInTier = slot,
                        tierCount = profile.apexCount,
                        minSize = profile.apexMinSize,
                        maxSize = profile.apexMaxSize,
                    )
                    segs to (segs * 14 + random.nextInt(260))
                }
                slot < heavyEnd -> {
                    val segs = sampleStratifiedBandSize(
                        indexInTier = slot - apexEnd,
                        tierCount = profile.heavyCount,
                        minSize = profile.heavyMinSize,
                        maxSize = profile.heavyMaxSize,
                    )
                    segs to (segs * 11 + random.nextInt(180))
                }
                slot < midEnd -> {
                    val segs = sampleStratifiedBandSize(
                        indexInTier = slot - heavyEnd,
                        tierCount = profile.midCount,
                        minSize = profile.midMinSize,
                        maxSize = profile.midMaxSize,
                    )
                    segs to (segs * 8 + random.nextInt(110))
                }
                else -> {
                    val segs = sampleStratifiedBandSize(
                        indexInTier = slot - midEnd,
                        tierCount = smallCount,
                        minSize = profile.smallMinSize,
                        maxSize = profile.smallMaxSize,
                    )
                    segs to (segs * 4 + random.nextInt(50))
                }
            }
            val (bot, controller) = createBot(
                slot = slot,
                playerSnake = playerSnake,
                occupiedSnakes = snakes,
                initialSegmentsCount = initialSegs,
                initialScore = initialScore,
                withSpawnShield = false,
            )
            snakes.add(bot)
            controllers[bot.id] = controller
            botSlotById[bot.id] = slot
        }
    }

    private fun sampleStratifiedBandSize(
        indexInTier: Int,
        tierCount: Int,
        minSize: Int,
        maxSize: Int,
    ): Int {
        val count = tierCount.coerceAtLeast(1)
        val clampedIdx = indexInTier.coerceIn(0, count - 1)
        val totalSpan = (maxSize - minSize).coerceAtLeast(1)
        val bandHigh = maxSize - (totalSpan * clampedIdx) / count
        val bandLow = maxSize - (totalSpan * (clampedIdx + 1)) / count
        val jitterLow = (bandLow - 1).coerceAtLeast(minSize)
        val jitterHigh = (bandHigh + 1).coerceAtMost(maxSize)
        return if (jitterHigh <= jitterLow) {
            jitterLow
        } else {
            jitterLow + random.nextInt(jitterHigh - jitterLow + 1)
        }
    }

    /**
     * Immediately removes an eliminated bot (leaving its loot and breathing room in the arena)
     * and enqueues a replacement according to the active difficulty's respawn delay.
     */
    fun respawnEliminatedBot(
        eliminatedBot: SnakeEntity,
        playerSnake: SnakeEntity?,
        snakes: MutableList<SnakeEntity>,
        controllers: MutableMap<String, SnakeController>,
        botSlotById: MutableMap<String, Int>,
    ) {
        val slot = botSlotById.remove(eliminatedBot.id) ?: 0
        controllers.remove(eliminatedBot.id)

        val idx = snakes.indexOfFirst { it.id == eliminatedBot.id }
        if (idx >= 0) {
            snakes.removeAt(idx)
        }

        val projectedBots = activeBotCount(snakes) + pendingRespawns.size
        if (projectedBots >= activeMaxBots) {
            return
        }

        val delaySec = DifficultyTuning.profileFor(activeDifficulty).respawnDelaySec
        if (delaySec <= 0f) {
            val (replacement, controller) = createReplacementBot(
                slot = slot,
                playerSnake = playerSnake,
                occupiedSnakes = snakes,
            )
            snakes.add(replacement)
            controllers[replacement.id] = controller
            botSlotById[replacement.id] = slot
        } else {
            pendingRespawns.add(PendingBotRespawn(slot = slot, remainingDelaySec = delaySec))
        }
    }

    /**
     * Advances the simulation-time respawn queue by [dtSeconds] and spawns replacements whose delay elapsed.
     */
    fun tickRespawnQueue(
        dtSeconds: Float,
        playerSnake: SnakeEntity?,
        snakes: MutableList<SnakeEntity>,
        controllers: MutableMap<String, SnakeController>,
        botSlotById: MutableMap<String, Int>,
    ) {
        if (pendingRespawns.isEmpty() || dtSeconds <= 0f) return
        var idx = pendingRespawns.lastIndex
        while (idx >= 0) {
            val entry = pendingRespawns[idx]
            entry.remainingDelaySec -= dtSeconds
            if (entry.remainingDelaySec <= 0f) {
                pendingRespawns.removeAt(idx)
                if (activeBotCount(snakes) < activeMaxBots) {
                    val (replacement, controller) = createReplacementBot(
                        slot = entry.slot,
                        playerSnake = playerSnake,
                        occupiedSnakes = snakes,
                    )
                    snakes.add(replacement)
                    controllers[replacement.id] = controller
                    botSlotById[replacement.id] = entry.slot
                }
            }
            idx--
        }
    }

    /**
     * Guarantees total bot capacity (active bots + pending respawns) remains within active bounds.
     */
    fun ensurePopulationInRange(
        playerSnake: SnakeEntity?,
        snakes: MutableList<SnakeEntity>,
        controllers: MutableMap<String, SnakeController>,
        botSlotById: MutableMap<String, Int>,
    ) {
        var projectedTotal = activeBotCount(snakes) + pendingRespawns.size
        var slot = projectedTotal
        while (projectedTotal < activeTargetBots && projectedTotal < activeMaxBots) {
            val (bot, controller) = createReplacementBot(
                slot = slot % activeTargetBots,
                playerSnake = playerSnake,
                occupiedSnakes = snakes,
            )
            snakes.add(bot)
            controllers[bot.id] = controller
            botSlotById[bot.id] = slot % activeTargetBots
            projectedTotal++
            slot++
        }
        if (projectedTotal < activeMinBots) {
            while (projectedTotal < activeMinBots) {
                val (bot, controller) = createReplacementBot(
                    slot = projectedTotal % activeTargetBots,
                    playerSnake = playerSnake,
                    occupiedSnakes = snakes,
                )
                snakes.add(bot)
                controllers[bot.id] = controller
                botSlotById[bot.id] = projectedTotal % activeTargetBots
                projectedTotal++
            }
        }
    }

    fun activeBotCount(snakes: List<SnakeEntity>): Int {
        var count = 0
        for (i in snakes.indices) {
            val s = snakes[i]
            if (!s.isPlayer && s.isAlive) count++
        }
        return count
    }

    private fun createReplacementBot(
        slot: Int,
        playerSnake: SnakeEntity?,
        occupiedSnakes: List<SnakeEntity>,
    ): Pair<SnakeEntity, BotAiController> {
        val profile = DifficultyTuning.profileFor(activeDifficulty)
        val minSegs = profile.smallMinSize
        val maxSegs = if (random.nextFloat() < 0.22f) {
            profile.midMaxSize.coerceAtLeast(minSegs + 1)
        } else {
            ((profile.smallMaxSize + profile.midMinSize) / 2 + 8).coerceAtLeast(minSegs + 1)
        }
        val initialSegs = minSegs + random.nextInt(maxSegs - minSegs + 1)
        val initialScore = initialSegs * 7 + random.nextInt(80)
        return createBot(
            slot = slot,
            playerSnake = playerSnake,
            occupiedSnakes = occupiedSnakes,
            initialSegmentsCount = initialSegs,
            initialScore = initialScore,
            withSpawnShield = true,
        )
    }

    private fun createBot(
        slot: Int,
        playerSnake: SnakeEntity?,
        occupiedSnakes: List<SnakeEntity>,
        initialSegmentsCount: Int,
        initialScore: Int,
        withSpawnShield: Boolean,
    ): Pair<SnakeEntity, BotAiController> {
        val spawnMargin = if (initialSegmentsCount >= 100) 1150f else ArenaConfig.BOT_SPAWN_MARGIN
        val (spawnX, spawnY) = findRandomSafeSpawnPoint(playerSnake, occupiedSnakes, spawnMargin)
        val centerAngle = atan2(
            ArenaConfig.ARENA_HEIGHT * 0.5f - spawnY,
            ArenaConfig.ARENA_WIDTH * 0.5f - spawnX,
        )
        val startAngle = centerAngle + (random.nextFloat() - 0.5f) * 1.4f

        val segments = MutableList(initialSegmentsCount) { idx ->
            Vec2(
                x = spawnX - cos(startAngle) * (idx * ArenaConfig.SEGMENT_SPACING),
                y = spawnY - sin(startAngle) * (idx * ArenaConfig.SEGMENT_SPACING),
            )
        }

        val totalPathDist = (initialSegmentsCount + 4) * ArenaConfig.SEGMENT_SPACING
        val sampleCount = (totalPathDist / ArenaConfig.PATH_SAMPLE_STEP).toInt().coerceAtLeast(2)
        val pathBuffer = PathRingBuffer(initialCapacity = maxOf(1024, sampleCount * 2))
        for (stepIdx in 0..sampleCount) {
            val distFromHead = (sampleCount - stepIdx) * ArenaConfig.PATH_SAMPLE_STEP
            pathBuffer.pushNewest(
                x = spawnX - cos(startAngle) * distFromHead,
                y = spawnY - sin(startAngle) * distFromHead,
            )
        }

        val personality = personalityForSlot(slot, activeDifficulty)
        val skin = SnakeSkins.all[(slot + random.nextInt(SnakeSkins.all.size)) % SnakeSkins.all.size]
        val serial = nextBotSerial++
        val callsign = BOT_CALLSIGNS[(serial - 1) % BOT_CALLSIGNS.size]

        val bot = SnakeEntity(
            id = "bot_${slot}_$serial",
            displayName = callsign,
            isPlayer = false,
            skin = skin,
            headX = spawnX,
            headY = spawnY,
            angleRadians = startAngle,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = initialSegmentsCount.toFloat(),
            score = initialScore,
            foodEatenCount = 0,
            eliminationsCount = 0,
            isBoosting = false,
            spawnProtectionSec = if (withSpawnShield) ArenaConfig.SPAWN_PROTECTION_SEC else 0f,
            personality = personality,
            headRadius = ArenaConfig.computeHeadRadius(initialSegmentsCount),
            bodyRadius = ArenaConfig.computeBodyRadius(initialSegmentsCount),
            segments = segments,
            pathHistory = pathBuffer,
        )

        val controller = BotAiController(
            personality = personality,
            botSlot = slot,
            difficulty = activeDifficulty,
            random = random,
        )
        return bot to controller
    }

    private fun findRandomSafeSpawnPoint(
        playerSnake: SnakeEntity?,
        occupiedSnakes: List<SnakeEntity>,
        margin: Float = ArenaConfig.BOT_SPAWN_MARGIN,
    ): Pair<Float, Float> {
        val spanX = (ArenaConfig.ARENA_WIDTH - margin * 2f).coerceAtLeast(100f)
        val spanY = (ArenaConfig.ARENA_HEIGHT - margin * 2f).coerceAtLeast(100f)

        var bestX = margin + random.nextFloat() * spanX
        var bestY = margin + random.nextFloat() * spanY
        var bestClearance = -1f

        repeat(16) {
            val cx = margin + random.nextFloat() * spanX
            val cy = margin + random.nextFloat() * spanY

            var minDist = Float.MAX_VALUE
            if (playerSnake != null) {
                val dPlayer = hypot(cx - playerSnake.headX, cy - playerSnake.headY)
                minDist = if (dPlayer < ArenaConfig.BOT_MIN_DIST_FROM_PLAYER) {
                    dPlayer * 0.4f
                } else {
                    minOf(minDist, dPlayer)
                }
            }

            for (i in occupiedSnakes.indices) {
                val other = occupiedSnakes[i]
                if (!other.isAlive) continue
                val dHead = hypot(cx - other.headX, cy - other.headY)
                if (dHead < minDist) minDist = dHead
            }

            if (minDist >= ArenaConfig.BOT_MIN_DIST_FROM_PLAYER) {
                return cx to cy
            }
            if (minDist > bestClearance) {
                bestClearance = minDist
                bestX = cx
                bestY = cy
            }
        }
        return bestX to bestY
    }

    private fun personalityForSlot(slot: Int, difficulty: BotDifficulty): BotPersonality {
        val roster = when (difficulty) {
            BotDifficulty.EASY -> EASY_PERSONALITIES
            BotDifficulty.MEDIUM -> MEDIUM_PERSONALITIES
            BotDifficulty.HARD -> HARD_PERSONALITIES
        }
        return roster[slot % roster.size]
    }

    companion object {
        // Easy (14 bots): 4 HUNTER + 3 TACTICIAN + 7 SCAVENGER (50% aggressive)
        private val EASY_PERSONALITIES = listOf(
            BotPersonality.HUNTER,
            BotPersonality.SCAVENGER,
            BotPersonality.TACTICIAN,
            BotPersonality.SCAVENGER,
            BotPersonality.HUNTER,
            BotPersonality.SCAVENGER,
            BotPersonality.SCAVENGER,
            BotPersonality.TACTICIAN,
            BotPersonality.SCAVENGER,
            BotPersonality.HUNTER,
            BotPersonality.SCAVENGER,
            BotPersonality.TACTICIAN,
            BotPersonality.SCAVENGER,
            BotPersonality.HUNTER,
        )

        // Medium (17 bots): 9 HUNTER + 4 TACTICIAN + 4 SCAVENGER (~76.5% aggressive)
        private val MEDIUM_PERSONALITIES = listOf(
            BotPersonality.HUNTER,
            BotPersonality.TACTICIAN,
            BotPersonality.HUNTER,
            BotPersonality.SCAVENGER,
        )

        // Hard: 90% aggressive (13 HUNTER + 5 TACTICIAN + 2 SCAVENGER across 20 bots)
        private val HARD_PERSONALITIES = listOf(
            BotPersonality.HUNTER,
            BotPersonality.HUNTER,
            BotPersonality.TACTICIAN,
            BotPersonality.HUNTER,
            BotPersonality.HUNTER,
            BotPersonality.TACTICIAN,
            BotPersonality.HUNTER,
            BotPersonality.HUNTER,
            BotPersonality.SCAVENGER,
            BotPersonality.HUNTER,
            BotPersonality.HUNTER,
            BotPersonality.TACTICIAN,
            BotPersonality.HUNTER,
            BotPersonality.HUNTER,
            BotPersonality.TACTICIAN,
            BotPersonality.HUNTER,
            BotPersonality.HUNTER,
            BotPersonality.TACTICIAN,
            BotPersonality.SCAVENGER,
            BotPersonality.HUNTER,
        )

        private val BOT_CALLSIGNS = listOf(
            "VIPER-X",
            "NOVA-7",
            "KRAKEN",
            "SPECTRE",
            "APEX-9",
            "COBALT",
            "VOLT",
            "PHANTOM",
            "HYDRA",
            "ORION",
            "BLITZ",
            "VECTOR",
            "ZEPHYR",
            "PULSE",
            "TITAN",
            "RONIN",
            "MIRAGE",
            "NEXUS",
            "PRISM",
            "VORTEX",
            "LYNX",
            "EMBER",
        )
    }
}
