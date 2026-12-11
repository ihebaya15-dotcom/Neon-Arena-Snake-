package com.example.game.engine

import com.example.game.audio.SoundCue
import com.example.game.model.ActiveBoosterState
import com.example.game.model.ArenaBoosterPickup
import com.example.game.model.ArenaBoosterType
import com.example.game.model.ArenaConfig
import com.example.game.model.ArenaHudSnapshot
import com.example.game.model.BotDifficulty
import com.example.game.model.BotMapBlip
import com.example.game.model.CameraState
import com.example.game.model.ControlInput
import com.example.game.model.DeathBurstParticle
import com.example.game.model.DeathReason
import com.example.game.model.DifficultyTuning
import com.example.game.model.EyeStyle
import com.example.game.model.FoodOrb
import com.example.game.model.GameResult
import com.example.game.model.KillFeedEvent
import com.example.game.model.LeaderboardEntry
import com.example.game.model.MiniMapBlip
import com.example.game.model.PathRingBuffer
import com.example.game.model.SnakeEntity
import com.example.game.model.SnakeSkin
import com.example.game.model.SnakeSkins
import com.example.game.model.TrailStyle
import com.example.game.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

sealed interface EngineStepOutcome {
    data object Running : EngineStepOutcome
    data class Ended(val result: GameResult) : EngineStepOutcome
}

class ArenaEngine(
    private val foodSpawner: FoodSpawner = FoodSpawner(),
    private val cameraController: CameraController = CameraController(),
    val botManager: BotManager = BotManager(),
    private val combatCollisionResolver: CombatCollisionResolver = CombatCollisionResolver(),
    override val spatialGrid: ArenaSpatialGrid = ArenaSpatialGrid(),
) : ArenaWorldView {

    override val arenaWidth: Float = ArenaConfig.ARENA_WIDTH
    override val arenaHeight: Float = ArenaConfig.ARENA_HEIGHT

    private val _foodOrbs = mutableListOf<FoodOrb>()
    override val foodOrbs: List<FoodOrb> get() = _foodOrbs

    private val _snakes = mutableListOf<SnakeEntity>()
    override val snakes: List<SnakeEntity> get() = _snakes

    private val _particles = mutableListOf<DeathBurstParticle>()
    val particles: List<DeathBurstParticle> get() = _particles

    val sparkParticleSystem: NeonParticleSystem = NeonParticleSystem()

    private val _boosters = mutableListOf<ArenaBoosterPickup>()
    override val boosters: List<ArenaBoosterPickup> get() = _boosters

    private var nextBoosterId: Int = 1
    private var boosterRespawnTimerSec: Float = 0f

    private val controllers = mutableMapOf<String, SnakeController>()
    private val botSlotById = mutableMapOf<String, Int>()
    private val nearbyFoodQueryBuffer = ArrayList<FoodOrb>(32)
    private val eliminationsBuffer = ArrayList<EliminationRecord>(8)
    private val sortedLeaderboardBuffer = ArrayList<SnakeEntity>(24)
    private val pendingSoundCues = ArrayList<SoundCue>(8)
    private var wasPlayerBoostingLastFrame: Boolean = false
    private var lastFoodSoundWorldTimeSec: Float = -10f
    private var lastLootSoundWorldTimeSec: Float = -10f
    private var wallProximityCooldownSec: Float = 0f
    private var phaseShiftWarningCooldownSec: Float = 0f

    val playerController = HumanJoystickController()
    val camera = CameraState()

    var worldTimeSeconds: Float = 0f
        private set

    private var elapsedPlaySeconds: Float = 0f
    private var peakLength: Int = ArenaConfig.INITIAL_SEGMENT_COUNT
    private var bestRankAchieved: Int = DifficultyTuning.MEDIUM.targetBots + 1
    private var sessionBestScore: Int = 0
    private var boostBlockedWarningTimerSec: Float = 0f

    private var cachedFoodBlips: List<MiniMapBlip> = emptyList()
    private var cachedBotBlips: List<BotMapBlip> = emptyList()
    private var cachedTopThree: List<LeaderboardEntry> = emptyList()
    private var cachedPlayerRankEntry: LeaderboardEntry? = null
    private var cachedPlayerRank: Int = Int.MAX_VALUE
    private var foodBlipRefreshCounter: Int = 0
    private var leaderboardRefreshCounter: Int = 0

    override val playerRank: Int get() = cachedPlayerRank

    private var latestPlayerKill: KillFeedEvent? = null
    private var killBannerTimerSec: Float = 0f
    private var nextKillEventId: Long = 1L
    private var sessionBoostersCollected: Int = 0
    private var sessionLootOrbsEaten: Int = 0
    private var sessionBoostSecondsAccumulator: Float = 0f
    private val sessionCollectedBoosterTypes = mutableSetOf<String>()
    private var sessionBoostEliminationsCount: Int = 0
    private var sessionDoubleKillCombosCount: Int = 0
    private var lastPlayerEliminationWorldTimeSec: Float = -999f
    private var sessionPacifistSeconds: Float = 0f
    private var botsEnabled: Boolean = true
    var currentDifficulty: BotDifficulty = BotDifficulty.MEDIUM
        private set

    val playerSnake: SnakeEntity?
        get() = _snakes.firstOrNull { it.isPlayer }

    fun startNewGame(
        playerSkin: SnakeSkin,
        currentBestScore: Int,
        spawnBots: Boolean = true,
        difficulty: BotDifficulty = BotDifficulty.MEDIUM,
        playerTrail: TrailStyle = TrailStyle.CLASSIC_GLOW,
        playerEye: EyeStyle = EyeStyle.CYBER_ROUND,
    ) {
        currentDifficulty = difficulty
        sessionBestScore = currentBestScore
        elapsedPlaySeconds = 0f
        worldTimeSeconds = 0f
        boostBlockedWarningTimerSec = 0f
        latestPlayerKill = null
        killBannerTimerSec = 0f
        sessionBoostersCollected = 0
        sessionLootOrbsEaten = 0
        sessionBoostSecondsAccumulator = 0f
        sessionCollectedBoosterTypes.clear()
        sessionBoostEliminationsCount = 0
        sessionDoubleKillCombosCount = 0
        lastPlayerEliminationWorldTimeSec = -999f
        sessionPacifistSeconds = 0f
        boosterRespawnTimerSec = 0f
        pendingSoundCues.clear()
        wasPlayerBoostingLastFrame = false
        lastFoodSoundWorldTimeSec = -10f
        lastLootSoundWorldTimeSec = -10f
        wallProximityCooldownSec = 0f
        phaseShiftWarningCooldownSec = 0f
        playerController.reset()

        _snakes.clear()
        _particles.clear()
        sparkParticleSystem.clear()
        _boosters.clear()
        controllers.clear()
        botSlotById.clear()
        botManager.clearPendingRespawns()

        val startX = ArenaConfig.ARENA_WIDTH / 2f
        val startY = ArenaConfig.ARENA_HEIGHT / 2f
        val startAngle = (-PI / 2.0).toFloat()

        val initialSegments = MutableList(ArenaConfig.INITIAL_SEGMENT_COUNT) { idx ->
            Vec2(
                x = startX - cos(startAngle) * (idx * ArenaConfig.SEGMENT_SPACING),
                y = startY - sin(startAngle) * (idx * ArenaConfig.SEGMENT_SPACING),
            )
        }

        val totalInitialPathDist = (ArenaConfig.INITIAL_SEGMENT_COUNT + 4) * ArenaConfig.SEGMENT_SPACING
        val sampleCount = (totalInitialPathDist / ArenaConfig.PATH_SAMPLE_STEP).toInt().coerceAtLeast(2)
        val initialPath = PathRingBuffer(initialCapacity = 1024)
        for (stepIdx in 0..sampleCount) {
            val distFromHead = (sampleCount - stepIdx) * ArenaConfig.PATH_SAMPLE_STEP
            initialPath.pushNewest(
                x = startX - cos(startAngle) * distFromHead,
                y = startY - sin(startAngle) * distFromHead,
            )
        }

        val player = SnakeEntity(
            id = PLAYER_ID,
            displayName = "أنت",
            isPlayer = true,
            skin = playerSkin,
            headX = startX,
            headY = startY,
            angleRadians = startAngle,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = ArenaConfig.INITIAL_SEGMENT_COUNT.toFloat(),
            score = 0,
            foodEatenCount = 0,
            eliminationsCount = 0,
            isBoosting = false,
            spawnProtectionSec = if (spawnBots) ArenaConfig.SPAWN_PROTECTION_SEC else 0f,
            trailStyle = playerTrail,
            eyeStyle = playerEye,
            segments = initialSegments,
            pathHistory = initialPath,
        )
        _snakes.add(player)
        controllers[PLAYER_ID] = playerController
        val profile = DifficultyTuning.profileFor(difficulty)
        peakLength = initialSegments.size
        bestRankAchieved = if (spawnBots) profile.targetBots + 1 else 1

        botsEnabled = spawnBots
        if (spawnBots) {
            botManager.initializeBots(
                playerSnake = player,
                snakes = _snakes,
                controllers = controllers,
                botSlotById = botSlotById,
                difficulty = difficulty,
            )
        }

        foodSpawner.populateInitialFood(_foodOrbs, targetFoodCount = profile.targetFoodCount)
        if (spawnBots) {
            populateInitialBoosters(player.headX, player.headY)
        }
        spatialGrid.rebuildFoodGrid(_foodOrbs)
        spatialGrid.rebuildSnakeGrid(_snakes)
        refreshLeaderboardAndBlips()
        cachedFoodBlips = rebuildMiniMapFoodBlips()
        foodBlipRefreshCounter = 0
        leaderboardRefreshCounter = 0
        cameraController.snapTo(camera, player)
    }

    fun hasPlayerBooster(type: ArenaBoosterType): Boolean =
        playerSnake?.hasBooster(type) == true

    fun spawnBoosterPickup(type: ArenaBoosterType, x: Float, y: Float): ArenaBoosterPickup {
        val pickup = ArenaBoosterPickup(
            id = nextBoosterId++,
            type = type,
            x = x.coerceIn(ArenaConfig.FOOD_SPAWN_MARGIN, arenaWidth - ArenaConfig.FOOD_SPAWN_MARGIN),
            y = y.coerceIn(ArenaConfig.FOOD_SPAWN_MARGIN, arenaHeight - ArenaConfig.FOOD_SPAWN_MARGIN),
            pulsePhase = Random.nextFloat() * (2f * PI.toFloat()),
        )
        _boosters.add(pickup)
        return pickup
    }

    fun clearBoosters() {
        _boosters.clear()
        sparkParticleSystem.clear()
        for (i in _snakes.indices) {
            _snakes[i].clearBoosters()
        }
    }

    /**
     * Hook for registering custom bots or Phase 3 remote network players.
     */
    fun registerSnake(snake: SnakeEntity, controller: SnakeController) {
        if (snake.pathHistory.size == 0 && snake.segments.isNotEmpty()) {
            for (i in snake.segments.lastIndex downTo 0) {
                val seg = snake.segments[i]
                snake.pathHistory.pushNewest(seg.x, seg.y)
            }
        }
        _snakes.add(snake)
        controllers[snake.id] = controller
    }

    fun step(dtSeconds: Float): EngineStepOutcome {
        val dt = dtSeconds.coerceIn(0f, ArenaConfig.MAX_DELTA_TIME_SEC)
        if (dt <= 0f) return EngineStepOutcome.Running

        worldTimeSeconds += dt
        elapsedPlaySeconds += dt
        if (boostBlockedWarningTimerSec > 0f) {
            boostBlockedWarningTimerSec = (boostBlockedWarningTimerSec - dt).coerceAtLeast(0f)
        }
        if (killBannerTimerSec > 0f) {
            killBannerTimerSec = (killBannerTimerSec - dt).coerceAtLeast(0f)
            if (killBannerTimerSec == 0f) {
                latestPlayerKill = null
            }
        }

        updateParticles(dt)
        sparkParticleSystem.update(dt)

        val player = playerSnake ?: return EngineStepOutcome.Running

        // 1. Tick per-snake booster timers, sample controls, and advance all active snakes
        var i = 0
        while (i < _snakes.size) {
            val snake = _snakes[i]
            if (!snake.isAlive) {
                i++
                continue
            }
            snake.tickBoosters(dt)
            if (snake.spawnProtectionSec > 0f) {
                snake.spawnProtectionSec = (snake.spawnProtectionSec - dt).coerceAtLeast(0f)
            }
            val controller = controllers[snake.id]
            if (controller != null) {
                val input = controller.sampleInput(snake, this, dt)
                updateSnakeMovement(snake, input, dt)
            }
            if (snake.isPlayer) {
                if (snake.isBoosting) {
                    sessionBoostSecondsAccumulator += dt
                }
                if (snake.eliminationsCount == 0) {
                    sessionPacifistSeconds = elapsedPlaySeconds
                }
            }

            if (isOutsideArena(snake)) {
                if (snake.isPlayer) {
                    snake.isAlive = false
                    wasPlayerBoostingLastFrame = false
                    spawnDeathParticles(snake)
                    pendingSoundCues.add(SoundCue.GAME_OVER)
                    return EngineStepOutcome.Ended(
                        buildGameResult(
                            player = snake,
                            reason = DeathReason.ARENA_BOUNDARY,
                            killerName = null,
                        ),
                    )
                } else {
                    eliminateSnakeAndRespawnBot(
                        victim = snake,
                        killer = null,
                        player = player,
                    )
                }
            } else {
                collectBoostersForSnake(snake)
                updateFoodInteractions(snake, dt)
            }
            if (_snakes.getOrNull(i) === snake) {
                i++
            }
        }

        // 2. Refresh snake spatial grid before phase-exit grace checks and combat resolution
        spatialGrid.rebuildSnakeGrid(_snakes)
        resolvePhaseExitGraceStates(dt)
        combatCollisionResolver.resolveSnakeCollisions(
            snakes = _snakes,
            spatialGrid = spatialGrid,
            outEliminations = eliminationsBuffer,
        )

        for (eIdx in eliminationsBuffer.indices) {
            val record = eliminationsBuffer[eIdx]
            val victim = record.victim
            if (!victim.isAlive) continue

            if (victim.isPlayer) {
                victim.isAlive = false
                wasPlayerBoostingLastFrame = false
                convertBodyToLoot(victim)
                spawnDeathParticles(victim)
                pendingSoundCues.add(SoundCue.GAME_OVER)
                return EngineStepOutcome.Ended(
                    buildGameResult(
                        player = victim,
                        reason = record.reason,
                        killerName = record.killer?.displayName,
                    ),
                )
            } else {
                eliminateSnakeAndRespawnBot(
                    victim = victim,
                    killer = record.killer,
                    player = player,
                )
            }
        }

        // 3. Batch prune consumed orbs, replenish natural pool (750), and rebuild spatial buckets
        var writeIdx = 0
        for (idx in _foodOrbs.indices) {
            val orb = _foodOrbs[idx]
            if (!orb.isConsumed) {
                _foodOrbs[writeIdx++] = orb
            }
        }
        if (writeIdx < _foodOrbs.size) {
            _foodOrbs.subList(writeIdx, _foodOrbs.size).clear()
        }

        botManager.tickRespawnQueue(
            dtSeconds = dt,
            playerSnake = player,
            snakes = _snakes,
            controllers = controllers,
            botSlotById = botSlotById,
        )
        if (botsEnabled) {
            botManager.ensurePopulationInRange(
                playerSnake = player,
                snakes = _snakes,
                controllers = controllers,
                botSlotById = botSlotById,
            )
        }

        val activeFoodTarget = DifficultyTuning.profileFor(currentDifficulty).targetFoodCount
        foodSpawner.ensureNaturalFoodCount(_foodOrbs, targetFoodCount = activeFoodTarget)
        updateArenaBoosterPickups(player, dt)
        spatialGrid.rebuildFoodGrid(_foodOrbs)
        spatialGrid.rebuildSnakeGrid(_snakes)

        leaderboardRefreshCounter++
        if (leaderboardRefreshCounter >= 6) {
            leaderboardRefreshCounter = 0
            refreshLeaderboardAndBlips()
        }

        cameraController.update(camera, player, dt)
        updatePlayerWallProximityAudio(player, dt)
        updatePlayerPhaseShiftWarningAudio(player, dt)
        if (player.isBoosting && !wasPlayerBoostingLastFrame) {
            pendingSoundCues.add(SoundCue.BOOST_IGNITION)
        }
        wasPlayerBoostingLastFrame = player.isBoosting
        return EngineStepOutcome.Running
    }

    fun drainSoundCues(outCues: MutableList<SoundCue>) {
        if (pendingSoundCues.isEmpty()) return
        outCues.addAll(pendingSoundCues)
        pendingSoundCues.clear()
    }

    fun setPlayerBoostHeld(held: Boolean): Boolean {
        val player = playerSnake ?: return false
        val hasFreeTurbo = hasPlayerBooster(ArenaBoosterType.FREE_TURBO)
        if (held) {
            if (!hasFreeTurbo && player.targetLength <= ArenaConfig.MIN_BOOST_SEGMENT_COUNT + 0.25f) {
                boostBlockedWarningTimerSec = 1.1f
                playerController.setBoostEnabled(false)
                player.isBoosting = false
                wasPlayerBoostingLastFrame = false
                pendingSoundCues.add(SoundCue.BOOST_BLOCKED)
                return false
            }
            playerController.setBoostEnabled(true)
            player.isBoosting = true
            if (!wasPlayerBoostingLastFrame) {
                pendingSoundCues.add(SoundCue.BOOST_IGNITION)
                wasPlayerBoostingLastFrame = true
            }
            return true
        } else {
            playerController.setBoostEnabled(false)
            player.isBoosting = hasFreeTurbo
            wasPlayerBoostingLastFrame = hasFreeTurbo
            return false
        }
    }

    fun togglePlayerBoost(): Boolean {
        val currentlyOn = playerController.isBoostEnabled()
        return setPlayerBoostHeld(!currentlyOn)
    }

    fun buildHudSnapshot(forceRefreshFoodBlips: Boolean = false): ArenaHudSnapshot {
        val player = playerSnake
        if (player == null) {
            return ArenaHudSnapshot(bestScore = sessionBestScore)
        }
        val canBoost = player.targetLength > ArenaConfig.MIN_BOOST_SEGMENT_COUNT + 0.25f ||
            hasPlayerBooster(ArenaBoosterType.FREE_TURBO)

        foodBlipRefreshCounter++
        if (forceRefreshFoodBlips || cachedFoodBlips.isEmpty() || foodBlipRefreshCounter >= 8) {
            foodBlipRefreshCounter = 0
            cachedFoodBlips = rebuildMiniMapFoodBlips()
        }

        if (forceRefreshFoodBlips) {
            refreshLeaderboardAndBlips()
        }

        val boosterStates = ArenaBoosterType.entries.mapNotNull { type ->
            val remaining = player.remainingBoosterSeconds(type)
            if (remaining > 0f) {
                ActiveBoosterState(
                    type = type,
                    remainingSeconds = remaining,
                    totalSeconds = type.durationSec,
                )
            } else {
                null
            }
        }

        return ArenaHudSnapshot(
            score = player.score,
            length = player.segments.size,
            bestScore = maxOf(sessionBestScore, player.score),
            eliminationsCount = player.eliminationsCount,
            elapsedSeconds = elapsedPlaySeconds.toInt(),
            isBoostActive = player.isBoosting,
            canBoost = canBoost,
            boostBlockedByMinLength = boostBlockedWarningTimerSec > 0f,
            spawnProtectionRemainingSec = player.spawnProtectionSec,
            playerX = player.headX,
            playerY = player.headY,
            arenaWidth = arenaWidth,
            arenaHeight = arenaHeight,
            playerNormX = (player.headX / arenaWidth).coerceIn(0f, 1f),
            playerNormY = (player.headY / arenaHeight).coerceIn(0f, 1f),
            playerAngleRadians = player.angleRadians,
            foodBlips = cachedFoodBlips,
            botBlips = cachedBotBlips,
            topThree = cachedTopThree,
            playerRankEntry = cachedPlayerRankEntry,
            totalSnakesCount = _snakes.size,
            latestPlayerKill = latestPlayerKill,
            activeBoosters = boosterStates,
        )
    }

    private fun resolvePhaseExitGraceStates(dt: Float) {
        for (i in _snakes.indices) {
            val snake = _snakes[i]
            if (!snake.isAlive) continue
            if (snake.phaseShiftJustExpired) {
                if (combatCollisionResolver.isSnakeOverlappingEnemy(snake, spatialGrid, allSnakes = _snakes)) {
                    snake.startPhaseExitGrace(ArenaConfig.PHASE_SHIFT_EXIT_GRACE_SEC)
                } else {
                    snake.clearPhaseExitGrace()
                }
                snake.phaseShiftJustExpired = false
            } else if (snake.phaseGraceJustExhausted) {
                if (snake.phaseGraceElapsedSec < ArenaConfig.PHASE_SHIFT_MAX_GRACE_SEC &&
                    combatCollisionResolver.isSnakeOverlappingEnemy(snake, spatialGrid, allSnakes = _snakes)
                ) {
                    val remainingCap = (ArenaConfig.PHASE_SHIFT_MAX_GRACE_SEC - snake.phaseGraceElapsedSec)
                        .coerceAtLeast(0f)
                    if (remainingCap > 0f) {
                        snake.extendPhaseExitGrace(remainingCap.coerceAtMost(dt))
                    } else {
                        snake.clearPhaseExitGrace()
                    }
                } else {
                    snake.clearPhaseExitGrace()
                }
                snake.phaseGraceJustExhausted = false
            }
        }
    }

    private fun eliminateSnakeAndRespawnBot(
        victim: SnakeEntity,
        killer: SnakeEntity?,
        player: SnakeEntity,
    ) {
        val wasVictimLeader = victim.isLeader
        victim.isAlive = false
        convertBodyToLoot(victim)
        spawnDeathParticles(victim)

        if (killer != null && killer.isAlive) {
            if (killer.isPlayer) {
                if (killer.eliminationsCount == 0) {
                    sessionPacifistSeconds = elapsedPlaySeconds
                }
                if (killer.isBoosting) {
                    sessionBoostEliminationsCount += 1
                }
                if (lastPlayerEliminationWorldTimeSec >= 0f &&
                    (worldTimeSeconds - lastPlayerEliminationWorldTimeSec) <= 12f
                ) {
                    sessionDoubleKillCombosCount += 1
                    lastPlayerEliminationWorldTimeSec = -999f
                } else {
                    lastPlayerEliminationWorldTimeSec = worldTimeSeconds
                }
            }
            killer.eliminationsCount += 1
            val baseBonus = if (wasVictimLeader) {
                ArenaConfig.ELIMINATION_BONUS_POINTS * ArenaConfig.LEADER_BOUNTY_BASE_MULTIPLIER
            } else {
                ArenaConfig.ELIMINATION_BONUS_POINTS
            }
            val victimShare = (victim.score.coerceAtLeast(0) * ArenaConfig.ELIMINATION_VICTIM_SCORE_SHARE).toInt()
            val scoreMultiplier = if (killer.isScore2xBoosterActive) 2 else 1
            val bonusPoints = (baseBonus + victimShare) * scoreMultiplier
            killer.score += bonusPoints
            if (killer.isPlayer) {
                latestPlayerKill = KillFeedEvent(
                    id = nextKillEventId++,
                    victimName = victim.displayName,
                    rewardPoints = bonusPoints,
                    isLeaderBounty = wasVictimLeader,
                )
                killBannerTimerSec = 2.4f
                pendingSoundCues.add(SoundCue.ELIMINATION)
            }
        }

        botManager.respawnEliminatedBot(
            eliminatedBot = victim,
            playerSnake = player,
            snakes = _snakes,
            controllers = controllers,
            botSlotById = botSlotById,
        )
    }

    private fun convertBodyToLoot(victim: SnakeEntity) {
        val skinColorIdx = SnakeSkins.all.indexOfFirst { it.id == victim.skin.id }
            .coerceAtLeast(0)
        val segments = victim.segments
        var idx = 0
        while (idx < segments.size) {
            val seg = segments[idx]
            _foodOrbs.add(
                foodSpawner.createLootOrb(
                    x = seg.x,
                    y = seg.y,
                    colorIndex = skinColorIdx,
                ),
            )
            idx += 2
        }
    }

    private fun spawnDeathParticles(victim: SnakeEntity) {
        val count = 16
        val color = victim.skin.primaryColor
        for (p in 0 until count) {
            val angle = (p.toFloat() / count) * (2f * PI.toFloat()) + Random.nextFloat() * 0.35f
            val speed = 90f + Random.nextFloat() * 190f
            _particles.add(
                DeathBurstParticle(
                    x = victim.headX,
                    y = victim.headY,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed,
                    lifeSec = 0.55f,
                    maxLifeSec = 0.55f,
                    radius = 5f + Random.nextFloat() * 5f,
                    color = color,
                ),
            )
        }
    }

    private fun updateParticles(dt: Float) {
        var idx = _particles.lastIndex
        while (idx >= 0) {
            val p = _particles[idx]
            p.lifeSec -= dt
            if (p.lifeSec <= 0f) {
                _particles.removeAt(idx)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vx *= 0.94f
                p.vy *= 0.94f
            }
            idx--
        }
    }

    private fun refreshLeaderboardAndBlips() {
        sortedLeaderboardBuffer.clear()
        for (i in _snakes.indices) {
            val s = _snakes[i]
            if (s.isAlive) {
                s.isLeader = false
                sortedLeaderboardBuffer.add(s)
            }
        }
        sortedLeaderboardBuffer.sortWith(LEADERBOARD_COMPARATOR)

        val leader = sortedLeaderboardBuffer.firstOrNull()
        if (leader != null) {
            leader.isLeader = true
        }

        val top3 = ArrayList<LeaderboardEntry>(3)
        var playerEntry: LeaderboardEntry? = null
        var currentPlayerRank = Int.MAX_VALUE
        val botMapList = ArrayList<BotMapBlip>(_snakes.size)

        for (rankIdx in sortedLeaderboardBuffer.indices) {
            val snake = sortedLeaderboardBuffer[rankIdx]
            val rank = rankIdx + 1
            if (snake.isPlayer) {
                currentPlayerRank = rank
                if (rank < bestRankAchieved) {
                    bestRankAchieved = rank
                }
                if (rank > 3) {
                    playerEntry = LeaderboardEntry(
                        snakeId = snake.id,
                        displayName = snake.displayName,
                        score = snake.score,
                        rank = rank,
                        color = snake.skin.primaryColor,
                        isPlayer = true,
                        length = snake.segments.size,
                    )
                }
            } else {
                botMapList.add(
                    BotMapBlip(
                        normX = (snake.headX / arenaWidth).coerceIn(0f, 1f),
                        normY = (snake.headY / arenaHeight).coerceIn(0f, 1f),
                        color = snake.skin.primaryColor,
                        isLeader = snake.isLeader,
                    ),
                )
            }

            if (rank <= 3) {
                top3.add(
                    LeaderboardEntry(
                        snakeId = snake.id,
                        displayName = snake.displayName,
                        score = snake.score,
                        rank = rank,
                        color = snake.skin.primaryColor,
                        isPlayer = snake.isPlayer,
                        length = snake.segments.size,
                    ),
                )
            }
        }

        cachedPlayerRank = currentPlayerRank
        cachedTopThree = top3
        cachedPlayerRankEntry = playerEntry
        cachedBotBlips = botMapList
    }

    private fun buildGameResult(
        player: SnakeEntity,
        reason: DeathReason,
        killerName: String?,
    ): GameResult {
        return GameResult(
            finalScore = player.score,
            peakLength = maxOf(peakLength, player.segments.size),
            survivedSeconds = elapsedPlaySeconds.toInt(),
            foodEaten = player.foodEatenCount,
            eliminationsCount = player.eliminationsCount,
            bestRank = bestRankAchieved,
            isNewBest = player.score > sessionBestScore,
            deathReason = reason,
            killerName = killerName,
            difficulty = currentDifficulty,
            boostersCollected = sessionBoostersCollected,
            lootOrbsEaten = sessionLootOrbsEaten,
            boostSecondsUsed = sessionBoostSecondsAccumulator.toInt(),
            collectedBoosterTypeNames = sessionCollectedBoosterTypes.toSet(),
            boostEliminationsCount = sessionBoostEliminationsCount,
            doubleKillCombosCount = sessionDoubleKillCombosCount,
            pacifistSurvivalSeconds = sessionPacifistSeconds.toInt(),
        )
    }

    private fun rebuildMiniMapFoodBlips(): List<MiniMapBlip> {
        val blips = ArrayList<MiniMapBlip>(400)
        for (i in _foodOrbs.indices) {
            val orb = _foodOrbs[i]
            if (orb.isLootDrop || orb.points >= ArenaConfig.NATURAL_ORB_MEDIUM_POINTS || (orb.id and 1) == 0) {
                blips.add(
                    MiniMapBlip(
                        normX = (orb.x / arenaWidth).coerceIn(0f, 1f),
                        normY = (orb.y / arenaHeight).coerceIn(0f, 1f),
                        isLargeOrb = orb.isLootDrop || orb.points >= ArenaConfig.NATURAL_ORB_LARGE_POINTS,
                    ),
                )
            }
        }
        return blips
    }

    private fun updateSnakeMovement(
        snake: SnakeEntity,
        input: ControlInput,
        dt: Float,
    ) {
        if (input.hasDirection) {
            val diff = normalizeAngle(input.targetAngleRadians - snake.angleRadians)
            val maxStep = ArenaConfig.MAX_TURN_RATE_RAD_PER_SEC * dt
            snake.angleRadians = if (abs(diff) <= maxStep) {
                input.targetAngleRadians
            } else {
                normalizeAngle(snake.angleRadians + if (diff > 0f) maxStep else -maxStep)
            }
        }

        val analogSpeedScale = if (input.hasDirection) {
            ArenaConfig.MIN_ANALOG_SPEED_FACTOR +
                (1f - ArenaConfig.MIN_ANALOG_SPEED_FACTOR) * input.magnitude
        } else {
            1.0f
        }

        var boostingNow = false
        val hasFreeTurbo = snake.isFreeTurboActive
        if (hasFreeTurbo) {
            boostingNow = if (snake.isPlayer) true else input.isBoostActive
            snake.boostDropAccumulatorSec = 0f
        } else if (input.isBoostActive) {
            if (snake.targetLength > ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat()) {
                boostingNow = true
                snake.targetLength = (snake.targetLength - ArenaConfig.BOOST_LENGTH_DRAIN_PER_SEC * dt)
                    .coerceAtLeast(ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat())

                snake.boostDropAccumulatorSec += dt
                if (snake.boostDropAccumulatorSec >= ArenaConfig.BOOST_PELLET_DROP_INTERVAL_SEC) {
                    snake.boostDropAccumulatorSec -= ArenaConfig.BOOST_PELLET_DROP_INTERVAL_SEC
                    val tail = snake.segments.lastOrNull()
                    if (tail != null) {
                        val skinColorIdx = SnakeSkins.all.indexOfFirst { it.id == snake.skin.id }
                            .coerceAtLeast(0)
                        _foodOrbs.add(
                            foodSpawner.createBoostDropOrb(tail.x, tail.y, skinColorIdx),
                        )
                    }
                }

                if (snake.targetLength <= ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat()) {
                    boostingNow = false
                    snake.boostDropAccumulatorSec = 0f
                    if (snake.isPlayer) {
                        playerController.setBoostEnabled(false)
                        boostBlockedWarningTimerSec = 1.25f
                        pendingSoundCues.add(SoundCue.BOOST_BLOCKED)
                    }
                }
            } else {
                snake.boostDropAccumulatorSec = 0f
                if (snake.isPlayer) {
                    playerController.setBoostEnabled(false)
                    boostBlockedWarningTimerSec = 1.1f
                }
            }
        } else {
            snake.boostDropAccumulatorSec = 0f
        }

        snake.isBoosting = boostingNow
        val boostMultiplier = if (boostingNow) ArenaConfig.BOOST_SPEED_MULTIPLIER else 1.0f
        snake.currentSpeed = ArenaConfig.BASE_SPEED * analogSpeedScale * boostMultiplier

        snake.headX += cos(snake.angleRadians) * snake.currentSpeed * dt
        snake.headY += sin(snake.angleRadians) * snake.currentSpeed * dt

        snake.headRadius = ArenaConfig.computeHeadRadius(snake.segments.size)
        snake.bodyRadius = ArenaConfig.computeBodyRadius(snake.segments.size)

        updateSegmentsChain(snake)

        if (snake.isPlayer && snake.segments.size > peakLength) {
            peakLength = snake.segments.size
        }
    }

    private fun updateSegmentsChain(snake: SnakeEntity) {
        val path = snake.pathHistory
        if (path.size == 0) {
            path.pushNewest(snake.headX, snake.headY)
        } else {
            val tipX = path.xFromNewest(0)
            val tipY = path.yFromNewest(0)
            val dx = snake.headX - tipX
            val dy = snake.headY - tipY
            val dist = hypot(dx, dy)
            if (dist >= ArenaConfig.PATH_SAMPLE_STEP) {
                val steps = (dist / ArenaConfig.PATH_SAMPLE_STEP).toInt().coerceAtLeast(1)
                for (s in 1..steps) {
                    val t = s.toFloat() / steps
                    path.pushNewest(
                        x = tipX + dx * t,
                        y = tipY + dy * t,
                    )
                }
            } else if (dist > 0.0001f) {
                path.pushNewest(snake.headX, snake.headY)
            }
        }

        val desiredCount = snake.targetLength.toInt().coerceAtLeast(ArenaConfig.MIN_BOOST_SEGMENT_COUNT)
        val segments = snake.segments
        while (segments.size < desiredCount) {
            val last = segments.lastOrNull()
            segments.add(Vec2(last?.x ?: snake.headX, last?.y ?: snake.headY))
        }
        while (segments.size > desiredCount && segments.size > ArenaConfig.MIN_BOOST_SEGMENT_COUNT) {
            segments.removeAt(segments.lastIndex)
        }

        segments[0].x = snake.headX
        segments[0].y = snake.headY

        val spacing = ArenaConfig.SEGMENT_SPACING
        var reverseIdx = 0
        val maxReverseIdx = path.size - 2
        var accumulatedArc = 0f
        var segIdx = 1
        var oldestUsedReverseIdx = 0

        while (segIdx < segments.size && reverseIdx <= maxReverseIdx) {
            val targetArc = segIdx * spacing
            val newerX = path.xFromNewest(reverseIdx)
            val newerY = path.yFromNewest(reverseIdx)
            val olderX = path.xFromNewest(reverseIdx + 1)
            val olderY = path.yFromNewest(reverseIdx + 1)
            val segLen = hypot(newerX - olderX, newerY - olderY)

            if (accumulatedArc + segLen >= targetArc && segLen > 0.0001f) {
                val remaining = targetArc - accumulatedArc
                val t = (remaining / segLen).coerceIn(0f, 1f)
                segments[segIdx].x = newerX + (olderX - newerX) * t
                segments[segIdx].y = newerY + (olderY - newerY) * t
                oldestUsedReverseIdx = reverseIdx + 1
                segIdx++
            } else {
                accumulatedArc += segLen
                reverseIdx++
                oldestUsedReverseIdx = reverseIdx
            }
        }

        if (segIdx < segments.size && path.size > 0) {
            val oldestX = path.oldestX()
            val oldestY = path.oldestY()
            while (segIdx < segments.size) {
                segments[segIdx].x = oldestX
                segments[segIdx].y = oldestY
                segIdx++
            }
        }

        val samplesUsedFromNewest = oldestUsedReverseIdx + 1
        val excess = path.size - (samplesUsedFromNewest + 32)
        if (excess > 24) {
            path.dropOldest(excess)
        }
    }

    private fun updateFoodInteractions(snake: SnakeEntity, dt: Float) {
        val hasMagnet = snake.isMagnetBoosterActive
        val hasScore2x = snake.isScore2xBoosterActive

        val baseMagnet = if (hasMagnet) ArenaConfig.MAGNET_BOOSTER_RADIUS else ArenaConfig.FOOD_MAGNET_RADIUS
        val magnetRadius = baseMagnet + (snake.headRadius - ArenaConfig.BASE_HEAD_RADIUS)
        val eatRadius = ArenaConfig.FOOD_EAT_RADIUS + (snake.headRadius - ArenaConfig.BASE_HEAD_RADIUS)
        val pullSpeed = (if (hasMagnet) ArenaConfig.MAGNET_BOOSTER_PULL_SPEED else 420f) * dt
        val scoreMultiplier = if (hasScore2x) 2 else 1

        spatialGrid.queryFoodInRadius(
            centerX = snake.headX,
            centerY = snake.headY,
            radius = magnetRadius + 24f,
            outOrbs = nearbyFoodQueryBuffer,
        )

        for (i in nearbyFoodQueryBuffer.indices) {
            val orb = nearbyFoodQueryBuffer[i]
            if (orb.isConsumed) continue

            val dx = snake.headX - orb.x
            val dy = snake.headY - orb.y
            val distSq = dx * dx + dy * dy
            val effectiveEatRadius = eatRadius + orb.radius * 0.35f

            if (distSq <= effectiveEatRadius * effectiveEatRadius) {
                snake.score += orb.points * scoreMultiplier
                snake.targetLength += orb.growthValue
                snake.foodEatenCount += 1
                if (snake.isPlayer) {
                    if (orb.isLootDrop) {
                        sessionLootOrbsEaten += 1
                        if (worldTimeSeconds - lastLootSoundWorldTimeSec >= 0.06f) {
                            pendingSoundCues.add(SoundCue.LOOT_EAT)
                            lastLootSoundWorldTimeSec = worldTimeSeconds
                        }
                    } else if (worldTimeSeconds - lastFoodSoundWorldTimeSec >= 0.075f) {
                        pendingSoundCues.add(SoundCue.FOOD_EAT)
                        lastFoodSoundWorldTimeSec = worldTimeSeconds
                    }
                }
                orb.isConsumed = true
            } else if (distSq <= magnetRadius * magnetRadius) {
                val dist = hypot(dx, dy)
                if (dist > 0.001f) {
                    val step = pullSpeed.coerceAtMost(dist)
                    orb.x += (dx / dist) * step
                    orb.y += (dy / dist) * step
                }
            }
        }
    }

    private fun populateInitialBoosters(playerX: Float, playerY: Float) {
        val types = ArenaBoosterType.entries
        repeat(ArenaConfig.TARGET_BOOSTER_COUNT) { idx ->
            spawnRandomBoosterAwayFrom(types[idx % types.size], playerX, playerY)
        }
    }

    private fun spawnRandomBoosterAwayFrom(
        type: ArenaBoosterType,
        avoidX: Float,
        avoidY: Float,
    ) {
        val margin = 280f
        var x = margin + Random.nextFloat() * (arenaWidth - margin * 2f)
        var y = margin + Random.nextFloat() * (arenaHeight - margin * 2f)
        repeat(6) {
            val dx = x - avoidX
            val dy = y - avoidY
            if (dx * dx + dy * dy >= 300f * 300f) return@repeat
            x = margin + Random.nextFloat() * (arenaWidth - margin * 2f)
            y = margin + Random.nextFloat() * (arenaHeight - margin * 2f)
        }
        spawnBoosterPickup(type = type, x = x, y = y)
    }

    private fun collectBoostersForSnake(snake: SnakeEntity) {
        for (i in _boosters.indices) {
            val booster = _boosters[i]
            if (booster.isCollected) continue
            val dx = snake.headX - booster.x
            val dy = snake.headY - booster.y
            val pickupRange = snake.headRadius + booster.radius + 10f
            if (dx * dx + dy * dy <= pickupRange * pickupRange) {
                booster.isCollected = true
                snake.activateBooster(booster.type)
                spawnBoosterPickupParticles(booster, snake)

                if (snake.isPlayer) {
                    sessionBoostersCollected += 1
                    sessionCollectedBoosterTypes.add(booster.type.name)
                    if (booster.type == ArenaBoosterType.PHASE_SHIFT) {
                        phaseShiftWarningCooldownSec = 0f
                        pendingSoundCues.add(SoundCue.PHASE_SHIFT_ACTIVATE)
                    } else {
                        pendingSoundCues.add(SoundCue.BOOSTER_COLLECT)
                    }
                    if (booster.type == ArenaBoosterType.FREE_TURBO) {
                        snake.isBoosting = true
                        if (!wasPlayerBoostingLastFrame) {
                            pendingSoundCues.add(SoundCue.BOOST_IGNITION)
                            wasPlayerBoostingLastFrame = true
                        }
                    }
                }
            }
        }
    }

    private fun spawnBoosterPickupParticles(
        booster: ArenaBoosterPickup,
        collector: SnakeEntity,
    ) {
        sparkParticleSystem.emitBoosterSparks(
            x = booster.x,
            y = booster.y,
            accentColor = booster.type.accentColor,
            highlightColor = booster.type.glowHighlightColor,
            baseRadius = booster.radius,
            collectorAngleRadians = collector.angleRadians,
        )
    }

    private fun updateArenaBoosterPickups(player: SnakeEntity, dt: Float) {
        var idx = _boosters.lastIndex
        while (idx >= 0) {
            val booster = _boosters[idx]
            booster.remainingLifeSec -= dt
            if (booster.isCollected || booster.remainingLifeSec <= 0f) {
                _boosters.removeAt(idx)
            }
            idx--
        }

        if (botsEnabled && _boosters.size < ArenaConfig.TARGET_BOOSTER_COUNT) {
            boosterRespawnTimerSec += dt
            if (boosterRespawnTimerSec >= ArenaConfig.BOOSTER_RESPAWN_COOLDOWN_SEC) {
                boosterRespawnTimerSec = 0f
                val types = ArenaBoosterType.entries
                val nextType = types[Random.nextInt(types.size)]
                spawnRandomBoosterAwayFrom(nextType, player.headX, player.headY)
            }
        }
    }

    private fun updatePlayerWallProximityAudio(player: SnakeEntity, dt: Float) {
        val margin = player.headRadius * 0.85f
        val nearestWallDist = minOf(
            player.headX - margin,
            arenaWidth - margin - player.headX,
            player.headY - margin,
            arenaHeight - margin - player.headY,
        ).coerceAtLeast(0f)

        if (nearestWallDist > ArenaConfig.WALL_WARNING_DISTANCE) {
            wallProximityCooldownSec = 0f
            return
        }

        wallProximityCooldownSec -= dt
        if (wallProximityCooldownSec <= 0f) {
            pendingSoundCues.add(SoundCue.WALL_PROXIMITY)
            wallProximityCooldownSec = wallPulseIntervalForDistance(nearestWallDist)
        }
    }

    private fun updatePlayerPhaseShiftWarningAudio(player: SnakeEntity, dt: Float) {
        val inExitGrace = player.phaseExitGraceSec > 0f
        val inFinalWarning = player.isPhaseShiftActive &&
            player.phaseShiftRemainingSec in 0.0001f..ArenaConfig.PHASE_SHIFT_WARNING_SEC
        if (!inExitGrace && !inFinalWarning) {
            phaseShiftWarningCooldownSec = 0f
            return
        }

        phaseShiftWarningCooldownSec -= dt
        if (phaseShiftWarningCooldownSec <= 0f) {
            pendingSoundCues.add(SoundCue.PHASE_SHIFT_WARNING)
            phaseShiftWarningCooldownSec = phaseShiftWarningInterval(
                remainingSec = player.phaseShiftRemainingSec,
                inExitGrace = inExitGrace,
            )
        }
    }

    private fun isOutsideArena(snake: SnakeEntity): Boolean {
        val margin = snake.headRadius * 0.85f
        return snake.headX - margin <= 0f ||
            snake.headX + margin >= arenaWidth ||
            snake.headY - margin <= 0f ||
            snake.headY + margin >= arenaHeight
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle
        val twoPi = (2.0 * PI).toFloat()
        while (a > PI) a -= twoPi
        while (a < -PI) a += twoPi
        return a
    }

    companion object {
        const val PLAYER_ID = "local_player"

        private val LEADERBOARD_COMPARATOR =
            compareByDescending<SnakeEntity> { it.segments.size }.thenByDescending { it.score }

        internal fun wallPulseIntervalForDistance(nearestWallDist: Float): Float {
            val threshold = ArenaConfig.WALL_WARNING_DISTANCE
            if (nearestWallDist >= threshold) return ArenaConfig.WALL_PULSE_INTERVAL_MAX_SEC
            val closeness = (1f - (nearestWallDist / threshold)).coerceIn(0f, 1f)
            return ArenaConfig.WALL_PULSE_INTERVAL_MAX_SEC -
                (ArenaConfig.WALL_PULSE_INTERVAL_MAX_SEC - ArenaConfig.WALL_PULSE_INTERVAL_MIN_SEC) * closeness
        }

        internal fun phaseShiftWarningInterval(
            remainingSec: Float,
            inExitGrace: Boolean,
        ): Float {
            if (inExitGrace) return ArenaConfig.PHASE_SHIFT_WARNING_PULSE_MIN_SEC
            val threshold = ArenaConfig.PHASE_SHIFT_WARNING_SEC
            val urgency = (1f - (remainingSec / threshold)).coerceIn(0f, 1f)
            return ArenaConfig.PHASE_SHIFT_WARNING_PULSE_MAX_SEC -
                (ArenaConfig.PHASE_SHIFT_WARNING_PULSE_MAX_SEC - ArenaConfig.PHASE_SHIFT_WARNING_PULSE_MIN_SEC) * urgency
        }
    }
}
