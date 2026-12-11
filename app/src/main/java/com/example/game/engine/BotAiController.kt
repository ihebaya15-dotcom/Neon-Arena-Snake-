package com.example.game.engine

import com.example.game.model.ArenaBoosterPickup
import com.example.game.model.ArenaBoosterType
import com.example.game.model.ArenaConfig
import com.example.game.model.BotDifficulty
import com.example.game.model.BotPersonality
import com.example.game.model.ControlInput
import com.example.game.model.FoodOrb
import com.example.game.model.SnakeEntity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Multi-layer AI Bot controller implementing:
 * 0) Analytical wall & corner repulsion with U-turn commit hysteresis and boost suppression
 * 1) 7-ray forward & lateral danger sensing against arena walls and enemy snake bodies
 * 2) Personality-driven tactical combat (HUNTER cutoff, SCAVENGER loot sprint, TACTICIAN safe growth)
 * 3) Dynamic [BotDifficulty] scaling for reaction cadence, boost burst duration, and aggression
 */
class BotAiController(
    private val personality: BotPersonality,
    private val botSlot: Int,
    private val difficulty: BotDifficulty = BotDifficulty.MEDIUM,
    private val random: Random = Random.Default,
) : SnakeController {

    private var frameCounter = botSlot
    private var cachedInput = ControlInput.IDLE
    private var boostHoldTimerSec = 0f
    private var wallEscapeTimerSec = 0f
    private var committedEscapeTurnSign = 0
    private var wanderAngleOffset = 0f
    private var wanderTimerSec = 0f

    private val rayClearances = FloatArray(RAY_OFFSETS_RAD.size)
    private val rayWallClearances = FloatArray(RAY_OFFSETS_RAD.size)
    private val raySnakeClearances = FloatArray(RAY_OFFSETS_RAD.size)
    private val foodQueryBuffer = ArrayList<FoodOrb>(48)
    private val nearbySnakesBuffer = ArrayList<SnakeEntity>(12)

    override fun sampleInput(
        snake: SnakeEntity,
        world: ArenaWorldView,
        dtSeconds: Float,
    ): ControlInput {
        if (!snake.isAlive) return ControlInput.IDLE

        if (boostHoldTimerSec > 0f) {
            boostHoldTimerSec = (boostHoldTimerSec - dtSeconds).coerceAtLeast(0f)
        }
        if (wallEscapeTimerSec > 0f) {
            wallEscapeTimerSec = (wallEscapeTimerSec - dtSeconds).coerceAtLeast(0f)
        }
        wanderTimerSec -= dtSeconds
        if (wanderTimerSec <= 0f) {
            wanderTimerSec = 1.1f + random.nextFloat() * 1.4f
            wanderAngleOffset = (random.nextFloat() - 0.5f) * 0.55f
        }

        // Stagger spatial sensing based on difficulty reaction speed while keeping boundary safety immediate
        frameCounter++
        val interval = difficulty.reactionIntervalFrames.coerceAtLeast(1)
        val nearBoundaryNow = isNearBoundary(snake, world)
        val shouldReevaluate = (frameCounter % interval) == 0 ||
            cachedInput === ControlInput.IDLE ||
            nearBoundaryNow ||
            wallEscapeTimerSec > 0f

        if (!shouldReevaluate) {
            val boostActive = boostHoldTimerSec > 0f || (snake.isFreeTurboActive && !nearBoundaryNow)
            if (cachedInput.isBoostActive != boostActive) {
                cachedInput = cachedInput.copy(isBoostActive = boostActive)
            }
            return cachedInput
        }

        val isPhaseIntangible = snake.isPhaseIntangible
        val lookAhead = if (snake.isBoosting) 380f else 260f
        evaluateForwardDangerRays(snake, world, lookAhead, ignoreSnakeBodies = isPhaseIntangible)

        // Priority 0: Smooth Wall & Corner Repulsion + Boost Suppression (all difficulties, overrides FREE_TURBO)
        val wallEscapeInput = tryWallAndCornerEscape(snake, world)
        if (wallEscapeInput != null) {
            cachedInput = wallEscapeInput
            return cachedInput
        }

        // Priority 1: Immediate Danger Avoidance (walls & enemy bodies)
        val centerClear = rayClearances[0]
        val innerMinClear = min(rayClearances[1], rayClearances[2])
        if (centerClear < 0.78f || innerMinClear < 0.52f) {
            var bestRayIdx = 0
            var bestScore = -Float.MAX_VALUE
            val centerDirAngle = atan2(world.arenaHeight * 0.5f - snake.headY, world.arenaWidth * 0.5f - snake.headX)
            for (r in RAY_OFFSETS_RAD.indices) {
                val anglePenalty = abs(RAY_OFFSETS_RAD[r]) * 0.12f
                val candAngle = snake.angleRadians + RAY_OFFSETS_RAD[r]
                val inwardBonus = if (nearBoundaryNow) {
                    cos(normalizeAngle(candAngle - centerDirAngle)) * 0.25f
                } else {
                    0f
                }
                val score = rayClearances[r] - anglePenalty + inwardBonus
                if (score > bestScore) {
                    bestScore = score
                    bestRayIdx = r
                }
            }
            val escapeAngle = snake.angleRadians + RAY_OFFSETS_RAD[bestRayIdx]
            val wallInFront = nearBoundaryNow ||
                rayWallClearances[0] < 0.75f ||
                min(rayWallClearances[1], rayWallClearances[2]) < 0.60f

            if (wallInFront) {
                // Never boost near walls or corners (even with FREE_TURBO): halving turn radius prevents wall slams
                boostHoldTimerSec = 0f
            } else if (raySnakeClearances[0] < 0.44f && canAffordBoost(snake, reserveSegments = 6)) {
                boostHoldTimerSec = max(boostHoldTimerSec, 0.25f * difficulty.boostDurationScale)
            } else if (boostHoldTimerSec > 0.25f) {
                // Trim offensive boost hold when swerving around an obstacle
                boostHoldTimerSec = 0.20f
            }
            val dodgeBoostActive = !wallInFront && (boostHoldTimerSec > 0f || snake.isFreeTurboActive)
            cachedInput = ControlInput(
                vectorX = cos(escapeAngle),
                vectorY = sin(escapeAngle),
                isBoostActive = dodgeBoostActive,
            )
            return cachedInput
        }

        // Priority 2: Safe Arena Booster Seeking + Personality Tactical Combat
        val maxBoosterRange = boosterSeekRangeFor(personality, difficulty)
        if (personality == BotPersonality.SCAVENGER) {
            trySeekNearbyBooster(snake, world, maxBoosterRange)?.let {
                cachedInput = it
                return cachedInput
            }
        } else {
            val closeBoosterLimit = min(maxBoosterRange, 430f)
            trySeekNearbyBooster(snake, world, closeBoosterLimit)?.let {
                cachedInput = it
                return cachedInput
            }
        }

        val hunterRangeBonus = if (personality == BotPersonality.HUNTER && world.playerRank in 1..3) {
            difficulty.topThreeInterceptRangeBonus
        } else {
            1f
        }
        val effectiveHunterRange = difficulty.senseRadius * hunterRangeBonus
        val queryRadius = if (personality == BotPersonality.HUNTER) effectiveHunterRange else difficulty.senseRadius
        queryNearbySnakes(snake, world, radius = queryRadius)
        val tacticalInput = when (personality) {
            BotPersonality.HUNTER -> tryHunterIntercept(
                snake = snake,
                world = world,
                playerRank = world.playerRank,
                baseTargetRange = difficulty.senseRadius,
                maxTargetRange = effectiveHunterRange,
            )
            BotPersonality.SCAVENGER -> tryScavengerLootRush(snake, world)
            BotPersonality.TACTICIAN -> tryTacticianManeuver(snake, world)
        }
        if (tacticalInput != null) {
            cachedInput = tacticalInput
            return cachedInput
        }

        if (personality != BotPersonality.SCAVENGER) {
            trySeekNearbyBooster(snake, world, maxBoosterRange)?.let {
                cachedInput = it
                return cachedInput
            }
        }

        // Priority 3: Weighted Food & Loot Seeking
        val foodInput = seekBestFood(snake, world)
        if (foodInput != null) {
            cachedInput = foodInput
            return cachedInput
        }

        // Fallback: Smooth inward-biased cruise (turbo free when safely in open arena)
        val centerBiasAngle = computeInwardCruiseAngle(snake, world) + wanderAngleOffset
        val openCruiseTurbo = snake.isFreeTurboActive && !nearBoundaryNow && rayWallClearances[0] > 0.76f
        cachedInput = ControlInput(
            vectorX = cos(centerBiasAngle),
            vectorY = sin(centerBiasAngle),
            isBoostActive = boostHoldTimerSec > 0f || openCruiseTurbo,
        )
        return cachedInput
    }

    private fun tryWallAndCornerEscape(
        snake: SnakeEntity,
        world: ArenaWorldView,
    ): ControlInput? {
        val distLeft = snake.headX
        val distRight = world.arenaWidth - snake.headX
        val distTop = snake.headY
        val distBottom = world.arenaHeight - snake.headY
        val minWallDist = min(min(distLeft, distRight), min(distTop, distBottom))
        val minXWall = min(distLeft, distRight)
        val minYWall = min(distTop, distBottom)

        val isCornerZone = minXWall < CORNER_DANGER_MARGIN && minYWall < CORNER_DANGER_MARGIN
        val dangerMargin = if (isCornerZone) CORNER_WALL_ESCAPE_MARGIN else STRAIGHT_WALL_ESCAPE_MARGIN

        if (minWallDist >= dangerMargin && !isCornerZone) {
            committedEscapeTurnSign = 0
            wallEscapeTimerSec = 0f
            return null
        }

        var repelX = 0f
        var repelY = 0f
        if (distLeft < dangerMargin) {
            val w = ((dangerMargin - distLeft) / dangerMargin).coerceIn(0f, 1f)
            repelX += w * (0.45f + 0.85f * w)
        }
        if (distRight < dangerMargin) {
            val w = ((dangerMargin - distRight) / dangerMargin).coerceIn(0f, 1f)
            repelX -= w * (0.45f + 0.85f * w)
        }
        if (distTop < dangerMargin) {
            val w = ((dangerMargin - distTop) / dangerMargin).coerceIn(0f, 1f)
            repelY += w * (0.45f + 0.85f * w)
        }
        if (distBottom < dangerMargin) {
            val w = ((dangerMargin - distBottom) / dangerMargin).coerceIn(0f, 1f)
            repelY -= w * (0.45f + 0.85f * w)
        }

        val repelLen = hypot(repelX, repelY)
        if (repelLen <= 0.001f) {
            committedEscapeTurnSign = 0
            return null
        }

        val normRepelX = repelX / repelLen
        val normRepelY = repelY / repelLen
        val hx = cos(snake.angleRadians)
        val hy = sin(snake.angleRadians)
        val inwardAlignment = hx * normRepelX + hy * normRepelY

        // Suppress boost early whenever approaching or skimming a wall/corner so turn radius stays compact (~44.6px)
        val boostSuppressMargin = if (isCornerZone) CORNER_BOOST_SUPPRESS_MARGIN else STRAIGHT_BOOST_SUPPRESS_MARGIN
        if (minWallDist < boostSuppressMargin && (inwardAlignment < 0.68f || minWallDist < 230f)) {
            boostHoldTimerSec = 0f
        }

        val hardWallProximity = minWallDist < (if (isCornerZone) 270f else 200f)
        val movingTowardCloseWall = (distLeft < dangerMargin && hx < 0.22f) ||
            (distRight < dangerMargin && hx > -0.22f) ||
            (distTop < dangerMargin && hy < 0.22f) ||
            (distBottom < dangerMargin && hy > -0.22f)
        val cornerNeedsTurn = isCornerZone && minWallDist < CORNER_WALL_ESCAPE_MARGIN && inwardAlignment < 0.62f
        val continuingEscape = wallEscapeTimerSec > 0f && inwardAlignment < 0.55f

        if (!hardWallProximity && !movingTowardCloseWall && !cornerNeedsTurn && !continuingEscape) {
            if (minWallDist > 260f && inwardAlignment > 0.60f) {
                committedEscapeTurnSign = 0
            }
            return null
        }

        // Engage escape hysteresis and kill boost immediately
        wallEscapeTimerSec = max(wallEscapeTimerSec, if (isCornerZone) 0.52f else 0.34f)
        boostHoldTimerSec = 0f

        val repelAngle = atan2(normRepelY, normRepelX)
        val rawDiff = normalizeAngle(repelAngle - snake.angleRadians)

        val chosenAngle: Float
        if (abs(rawDiff) > 2.55f) {
            // Nearly head-on into wall/corner: lock a consistent U-turn direction to prevent +-PI oscillation
            if (committedEscapeTurnSign == 0) {
                val leftSnakeScore = raySnakeClearances[3] + raySnakeClearances[5]
                val rightSnakeScore = raySnakeClearances[4] + raySnakeClearances[6]
                committedEscapeTurnSign = if (!snake.isPhaseIntangible && abs(leftSnakeScore - rightSnakeScore) > 0.12f) {
                    if (leftSnakeScore > rightSnakeScore) -1 else 1
                } else {
                    val toCenterX = world.arenaWidth * 0.5f - snake.headX
                    val toCenterY = world.arenaHeight * 0.5f - snake.headY
                    val cross = hx * toCenterY - hy * toCenterX
                    if (cross >= 0f) 1 else -1
                }
            }
            chosenAngle = normalizeAngle(snake.angleRadians + committedEscapeTurnSign * 1.45f)
        } else {
            committedEscapeTurnSign = 0
            var bestCandAngle = repelAngle
            var bestScore = -Float.MAX_VALUE
            for (offset in ESCAPE_CANDIDATE_OFFSETS_RAD) {
                val candAngle = normalizeAngle(repelAngle + offset)
                val cx = cos(candAngle)
                val cy = sin(candAngle)
                val wallAlignment = cx * normRepelX + cy * normRepelY
                if (wallAlignment < 0.38f) continue

                val snakeClear = if (snake.isPhaseIntangible) {
                    1f
                } else {
                    computeDirectionalSnakeClearance(
                        snake = snake,
                        dirX = cx,
                        dirY = cy,
                        checkDist = 230f,
                    )
                }
                val score = snakeClear * 1.15f + wallAlignment * 0.45f
                if (score > bestScore) {
                    bestScore = score
                    bestCandAngle = candAngle
                }
            }
            chosenAngle = bestCandAngle
        }

        return ControlInput(
            vectorX = cos(chosenAngle),
            vectorY = sin(chosenAngle),
            isBoostActive = false,
        )
    }

    private fun computeDirectionalSnakeClearance(
        snake: SnakeEntity,
        dirX: Float,
        dirY: Float,
        checkDist: Float,
    ): Float {
        var minDist = checkDist
        val headX = snake.headX
        val headY = snake.headY
        for (sIdx in nearbySnakesBuffer.indices) {
            val other = nearbySnakesBuffer[sIdx]
            val hitBuffer = snake.headRadius + other.bodyRadius + 28f
            val hitBufferSq = hitBuffer * hitBuffer
            val segments = other.segments
            val step = if (segments.size > 40) 2 else 1
            var segIdx = 0
            while (segIdx < segments.size) {
                val seg = segments[segIdx]
                val toSegX = seg.x - headX
                val toSegY = seg.y - headY
                val proj = toSegX * dirX + toSegY * dirY
                if (proj > 0f && proj < minDist) {
                    val perpX = toSegX - dirX * proj
                    val perpY = toSegY - dirY * proj
                    if (perpX * perpX + perpY * perpY <= hitBufferSq) {
                        minDist = proj
                    }
                }
                segIdx += step
            }
        }
        return (minDist / checkDist).coerceIn(0f, 1f)
    }

    private fun evaluateForwardDangerRays(
        snake: SnakeEntity,
        world: ArenaWorldView,
        lookAhead: Float,
        ignoreSnakeBodies: Boolean = false,
    ) {
        val headX = snake.headX
        val headY = snake.headY
        val margin = WALL_RAY_MARGIN

        val minX = headX - lookAhead
        val minY = headY - lookAhead
        val maxX = headX + lookAhead
        val maxY = headY + lookAhead

        nearbySnakesBuffer.clear()
        if (!ignoreSnakeBodies) {
            world.spatialGrid.forEachSnakeInBounds(minX, minY, maxX, maxY) { other ->
                if (other.id != snake.id && other.isAlive && other.spawnProtectionSec <= 0f) {
                    nearbySnakesBuffer.add(other)
                }
            }
        }

        for (r in RAY_OFFSETS_RAD.indices) {
            val rayAngle = snake.angleRadians + RAY_OFFSETS_RAD[r]
            val rx = cos(rayAngle)
            val ry = sin(rayAngle)
            var minWallDist = lookAhead
            var minSnakeDist = lookAhead

            // Wall ray-cast
            if (rx > 0.001f) {
                val d = (world.arenaWidth - margin - headX) / rx
                if (d < minWallDist) minWallDist = d.coerceAtLeast(0f)
            } else if (rx < -0.001f) {
                val d = (margin - headX) / rx
                if (d < minWallDist) minWallDist = d.coerceAtLeast(0f)
            }
            if (ry > 0.001f) {
                val d = (world.arenaHeight - margin - headY) / ry
                if (d < minWallDist) minWallDist = d.coerceAtLeast(0f)
            } else if (ry < -0.001f) {
                val d = (margin - headY) / ry
                if (d < minWallDist) minWallDist = d.coerceAtLeast(0f)
            }

            // Enemy snake body segment ray-cast (skipped while PHASE_SHIFT is active)
            if (!ignoreSnakeBodies) {
                for (sIdx in nearbySnakesBuffer.indices) {
                    val other = nearbySnakesBuffer[sIdx]
                    val hitBuffer = snake.headRadius + other.bodyRadius + 30f
                    val hitBufferSq = hitBuffer * hitBuffer
                    val segments = other.segments
                    val step = if (segments.size > 40) 2 else 1

                    var segIdx = 0
                    while (segIdx < segments.size) {
                        val seg = segments[segIdx]
                        val toSegX = seg.x - headX
                        val toSegY = seg.y - headY
                        val proj = toSegX * rx + toSegY * ry
                        if (proj > 0f && proj < minSnakeDist) {
                            val perpX = toSegX - rx * proj
                            val perpY = toSegY - ry * proj
                            if (perpX * perpX + perpY * perpY <= hitBufferSq) {
                                minSnakeDist = proj
                            }
                        }
                        segIdx += step
                    }
                }
            }

            val wallClear = (minWallDist / lookAhead).coerceIn(0f, 1f)
            val snakeClear = (minSnakeDist / lookAhead).coerceIn(0f, 1f)
            rayWallClearances[r] = wallClear
            raySnakeClearances[r] = snakeClear
            rayClearances[r] = min(wallClear, snakeClear)
        }
    }

    private fun boosterSeekRangeFor(
        personality: BotPersonality,
        difficulty: BotDifficulty,
    ): Float = when (difficulty) {
        BotDifficulty.EASY -> EASY_BOOSTER_SEEK_RANGE
        BotDifficulty.MEDIUM -> when (personality) {
            BotPersonality.SCAVENGER -> 680f
            BotPersonality.HUNTER -> 600f
            BotPersonality.TACTICIAN -> 500f
        }
        BotDifficulty.HARD -> when (personality) {
            BotPersonality.SCAVENGER -> 860f
            BotPersonality.HUNTER -> 760f
            BotPersonality.TACTICIAN -> 620f
        }
    }

    private fun trySeekNearbyBooster(
        snake: SnakeEntity,
        world: ArenaWorldView,
        maxRange: Float,
    ): ControlInput? {
        val boosters = world.boosters
        if (boosters.isEmpty() || maxRange <= 0f) return null

        var bestBooster: ArenaBoosterPickup? = null
        var bestScore = 0f
        var bestDist = maxRange

        for (i in boosters.indices) {
            val booster = boosters[i]
            if (booster.isCollected || booster.remainingLifeSec <= 0.35f) continue
            if (isPointInCornerOrWallHazard(booster.x, booster.y, world)) continue
            if (snake.remainingBoosterSeconds(booster.type) > booster.type.durationSec * 0.45f) continue

            val dx = booster.x - snake.headX
            val dy = booster.y - snake.headY
            val dist = hypot(dx, dy)
            if (dist > maxRange) continue

            val angle = atan2(dy, dx)
            if (!isAngleSafe(snake, angle)) continue

            val typeWeight = when (personality) {
                BotPersonality.HUNTER -> when (booster.type) {
                    ArenaBoosterType.FREE_TURBO -> 1.45f
                    ArenaBoosterType.PHASE_SHIFT -> 1.38f
                    ArenaBoosterType.SCORE_2X -> 1.25f
                    ArenaBoosterType.MAGNET -> 1.05f
                }
                BotPersonality.SCAVENGER -> when (booster.type) {
                    ArenaBoosterType.MAGNET -> 1.45f
                    ArenaBoosterType.FREE_TURBO -> 1.30f
                    ArenaBoosterType.PHASE_SHIFT -> 1.24f
                    ArenaBoosterType.SCORE_2X -> 1.20f
                }
                BotPersonality.TACTICIAN -> when (booster.type) {
                    ArenaBoosterType.PHASE_SHIFT -> 1.42f
                    ArenaBoosterType.FREE_TURBO -> 1.35f
                    ArenaBoosterType.MAGNET -> 1.25f
                    ArenaBoosterType.SCORE_2X -> 1.15f
                }
            }
            val score = (typeWeight * 500f) / (dist + 60f)
            if (score > bestScore) {
                bestScore = score
                bestBooster = booster
                bestDist = dist
            }
        }

        val target = bestBooster ?: return null
        val angle = atan2(target.y - snake.headY, target.x - snake.headX)
        val nearBoundary = isNearBoundary(snake, world)
        val sprintDist = if (difficulty == BotDifficulty.HARD) 460f else 360f
        if (!nearBoundary &&
            rayWallClearances[0] > 0.78f &&
            difficulty != BotDifficulty.EASY &&
            bestDist < sprintDist &&
            canAffordBoost(snake, reserveSegments = 6)
        ) {
            boostHoldTimerSec = max(boostHoldTimerSec, 0.30f * difficulty.boostDurationScale)
        }
        val useBoost = !nearBoundary &&
            rayWallClearances[0] > 0.74f &&
            (boostHoldTimerSec > 0f || snake.isFreeTurboActive)

        return ControlInput(
            vectorX = cos(angle),
            vectorY = sin(angle),
            isBoostActive = useBoost,
        )
    }

    private fun tryHunterIntercept(
        snake: SnakeEntity,
        world: ArenaWorldView,
        playerRank: Int,
        baseTargetRange: Float = difficulty.senseRadius,
        maxTargetRange: Float = baseTargetRange,
    ): ControlInput? {
        if (!snake.isFreeTurboActive &&
            snake.segments.size < ArenaConfig.MIN_BOOST_SEGMENT_COUNT + difficulty.minBoostSpareSegments
        ) {
            return null
        }
        var bestTarget: SnakeEntity? = null
        var bestActualDist = maxTargetRange
        var bestEffectiveDist = Float.MAX_VALUE
        val isPlayerTopThree = playerRank in 1..3
        val playerRankScale = when (playerRank) {
            1 -> difficulty.leaderPlayerWeightScale
            2, 3 -> difficulty.topThreePlayerWeightScale
            else -> 1.0f
        }

        for (i in nearbySnakesBuffer.indices) {
            val other = nearbySnakesBuffer[i]
            val dx = other.headX - snake.headX
            val dy = other.headY - snake.headY
            val d = hypot(dx, dy)
            val targetMaxRange = if (other.isPlayer) maxTargetRange else baseTargetRange
            if (d !in 110f..targetMaxRange) continue

            // Prevent unnatural 180-degree dogpiles on distant targets moving away behind the bot
            if (d > 600f) {
                val headingDiff = abs(normalizeAngle(atan2(dy, dx) - snake.angleRadians))
                if (headingDiff > 2.15f) continue
            }

            // Priority multiplier scales with difficulty and intensifies when the player enters Top 3 / #1
            val effectiveDist = if (other.isPlayer) {
                d * difficulty.playerPriorityWeight * playerRankScale
            } else {
                d
            }
            if (effectiveDist < bestEffectiveDist) {
                bestEffectiveDist = effectiveDist
                bestActualDist = d
                bestTarget = other
            }
        }
        val target = bestTarget ?: return null

        // Velocity-compensated point ahead of the target's nose to cut off its path
        val interceptorBoostSpeed = ArenaConfig.BASE_SPEED * ArenaConfig.BOOST_SPEED_MULTIPLIER
        val interceptTimeSec = (bestActualDist / interceptorBoostSpeed).coerceIn(0.28f, 0.90f)
        val leadDist = (target.currentSpeed * interceptTimeSec).coerceIn(85f, 260f)
        val interceptPad = min(340f, min(world.arenaWidth, world.arenaHeight) * 0.25f)
        val interceptX = (target.headX + cos(target.angleRadians) * leadDist)
            .coerceIn(interceptPad, world.arenaWidth - interceptPad)
        val interceptY = (target.headY + sin(target.angleRadians) * leadDist)
            .coerceIn(interceptPad, world.arenaHeight - interceptPad)

        if (isPointInCornerOrWallHazard(interceptX, interceptY, world)) return null

        val desiredAngle = atan2(interceptY - snake.headY, interceptX - snake.headX)
        if (!isAngleSafe(snake, desiredAngle)) return null

        val targetRangeBonus = if (target.isPlayer && isPlayerTopThree) {
            difficulty.topThreeInterceptRangeBonus
        } else {
            1f
        }
        val freeTurboScale = if (snake.isFreeTurboActive) 1.4f else 1f
        val boostEngageDistance = 540f * difficulty.interceptRangeFactor * targetRangeBonus * freeTurboScale
        val nearBoundary = isNearBoundary(snake, world)
        if (!nearBoundary &&
            bestActualDist < boostEngageDistance &&
            canAffordBoost(snake, reserveSegments = difficulty.minBoostSpareSegments)
        ) {
            val holdDurationSec = if (snake.segments.size >= ArenaConfig.MIN_BOOST_SEGMENT_COUNT + 12 || snake.isFreeTurboActive) {
                val span = (difficulty.hunterMaxBoostHoldSec - difficulty.hunterMinBoostHoldSec)
                    .coerceAtLeast(0f)
                difficulty.hunterMinBoostHoldSec + random.nextFloat() * span
            } else {
                difficulty.hunterMinBoostHoldSec
            }
            boostHoldTimerSec = max(boostHoldTimerSec, holdDurationSec)
        }

        val useBoost = !nearBoundary && (boostHoldTimerSec > 0f || snake.isFreeTurboActive)
        return ControlInput(
            vectorX = cos(desiredAngle),
            vectorY = sin(desiredAngle),
            isBoostActive = useBoost,
        )
    }

    private fun tryScavengerLootRush(snake: SnakeEntity, world: ArenaWorldView): ControlInput? {
        val searchRadius = if (snake.isMagnetBoosterActive) 620f else 520f
        world.spatialGrid.queryFoodInRadius(snake.headX, snake.headY, searchRadius, foodQueryBuffer)
        var bestOrb: FoodOrb? = null
        var bestScore = 0f

        for (i in foodQueryBuffer.indices) {
            val orb = foodQueryBuffer[i]
            if (orb.isConsumed || (!orb.isLootDrop && orb.points < 45)) continue
            if (isPointInCornerOrWallHazard(orb.x, orb.y, world)) continue
            val dist = hypot(orb.x - snake.headX, orb.y - snake.headY)
            val score = (orb.points * 3.2f) / (dist + 50f)
            if (score > bestScore) {
                val angleToOrb = atan2(orb.y - snake.headY, orb.x - snake.headX)
                if (isAngleSafe(snake, angleToOrb)) {
                    bestScore = score
                    bestOrb = orb
                }
            }
        }
        val targetOrb = bestOrb ?: return null
        val angle = atan2(targetOrb.y - snake.headY, targetOrb.x - snake.headX)
        val dist = hypot(targetOrb.x - snake.headX, targetOrb.y - snake.headY)
        val nearBoundary = isNearBoundary(snake, world)

        if (!nearBoundary &&
            rayWallClearances[0] > 0.78f &&
            (dist < 350f || snake.isFreeTurboActive) &&
            canAffordBoost(snake, reserveSegments = 8)
        ) {
            boostHoldTimerSec = max(boostHoldTimerSec, 0.30f * difficulty.boostDurationScale)
        }

        val useBoost = !nearBoundary && rayWallClearances[0] > 0.74f && (boostHoldTimerSec > 0f || snake.isFreeTurboActive)
        return ControlInput(
            vectorX = cos(angle),
            vectorY = sin(angle),
            isBoostActive = useBoost,
        )
    }

    private fun tryTacticianManeuver(snake: SnakeEntity, world: ArenaWorldView): ControlInput? {
        val nearBoundary = isNearBoundary(snake, world)
        // If an enemy head is charging closely behind/beside us while solid, break sharply toward clear space
        if (!snake.isPhaseIntangible) {
            for (i in nearbySnakesBuffer.indices) {
                val other = nearbySnakesBuffer[i]
                val dist = hypot(other.headX - snake.headX, other.headY - snake.headY)
                if (dist < 220f && other.isBoosting) {
                    val awayAngle = atan2(snake.headY - other.headY, snake.headX - other.headX)
                    if (isAngleSafe(snake, awayAngle)) {
                        if (!nearBoundary && canAffordBoost(snake, reserveSegments = 6)) {
                            boostHoldTimerSec = max(boostHoldTimerSec, 0.25f * difficulty.boostDurationScale)
                        }
                        return ControlInput(
                            vectorX = cos(awayAngle),
                            vectorY = sin(awayAngle),
                            isBoostActive = !nearBoundary && (boostHoldTimerSec > 0f || snake.isFreeTurboActive),
                        )
                    }
                }
            }
        }
        val opportunisticIntercept = tryHunterIntercept(
            snake = snake,
            world = world,
            playerRank = Int.MAX_VALUE,
            maxTargetRange = TACTICIAN_BASE_INTERCEPT_RANGE * difficulty.interceptRangeFactor,
        )
        if (opportunisticIntercept != null) return opportunisticIntercept

        return seekBestFood(snake, world)
    }

    private fun seekBestFood(snake: SnakeEntity, world: ArenaWorldView): ControlInput? {
        val hasMagnet = snake.isMagnetBoosterActive
        val queryRadius = if (hasMagnet) 540f else 390f
        world.spatialGrid.queryFoodInRadius(snake.headX, snake.headY, queryRadius, foodQueryBuffer)
        var bestOrb: FoodOrb? = null
        var bestScore = -1f

        val clusterRadiusSq = (ArenaConfig.MAGNET_BOOSTER_RADIUS * 0.70f).let { it * it }
        for (i in foodQueryBuffer.indices) {
            val orb = foodQueryBuffer[i]
            if (orb.isConsumed) continue
            if (isPointInCornerOrWallHazard(orb.x, orb.y, world)) continue
            val dx = orb.x - snake.headX
            val dy = orb.y - snake.headY
            val dist = hypot(dx, dy)
            val angleToOrb = atan2(dy, dx)
            if (!isAngleSafe(snake, angleToOrb)) continue

            val angleDiff = abs(normalizeAngle(angleToOrb - snake.angleRadians))
            val headingBonus = 1.25f - (angleDiff / PI.toFloat()) * 0.45f
            val lootWeight = if (orb.isLootDrop) 2.6f else 1.0f
            val clusterBonus = if (hasMagnet) {
                var neighborCount = 0
                for (j in foodQueryBuffer.indices) {
                    if (j == i) continue
                    val nOrb = foodQueryBuffer[j]
                    if (nOrb.isConsumed) continue
                    val ndx = nOrb.x - orb.x
                    val ndy = nOrb.y - orb.y
                    if (ndx * ndx + ndy * ndy <= clusterRadiusSq) {
                        neighborCount++
                        if (neighborCount >= 5) break
                    }
                }
                1.0f + neighborCount * 0.25f
            } else {
                1.0f
            }
            val score = (orb.points * lootWeight * headingBonus * clusterBonus) / (dist + 45f)

            if (score > bestScore) {
                bestScore = score
                bestOrb = orb
            }
        }

        val target = bestOrb ?: return null
        val angle = atan2(target.y - snake.headY, target.x - snake.headX)
        val useBoost = !isNearBoundary(snake, world) &&
            rayWallClearances[0] > 0.74f &&
            (boostHoldTimerSec > 0f || snake.isFreeTurboActive)
        return ControlInput(
            vectorX = cos(angle),
            vectorY = sin(angle),
            isBoostActive = useBoost,
        )
    }

    private fun queryNearbySnakes(snake: SnakeEntity, world: ArenaWorldView, radius: Float) {
        nearbySnakesBuffer.clear()
        world.spatialGrid.forEachSnakeInBounds(
            minX = snake.headX - radius,
            minY = snake.headY - radius,
            maxX = snake.headX + radius,
            maxY = snake.headY + radius,
        ) { other ->
            if (other.id != snake.id && other.isAlive && other.spawnProtectionSec <= 0f) {
                nearbySnakesBuffer.add(other)
            }
        }
    }

    private fun isNearBoundary(snake: SnakeEntity, world: ArenaWorldView): Boolean {
        val margin = BOUNDARY_SENSE_MARGIN
        return snake.headX < margin ||
            snake.headX > world.arenaWidth - margin ||
            snake.headY < margin ||
            snake.headY > world.arenaHeight - margin
    }

    private fun isPointInCornerOrWallHazard(
        x: Float,
        y: Float,
        world: ArenaWorldView,
    ): Boolean {
        val minSpan = min(world.arenaWidth, world.arenaHeight)
        val wallMargin = min(FOOD_WALL_HAZARD_MARGIN, minSpan * 0.20f)
        val cornerMargin = min(CORNER_HAZARD_EXCLUSION, minSpan * 0.30f)
        val minX = min(x, world.arenaWidth - x)
        val minY = min(y, world.arenaHeight - y)
        return minX < wallMargin ||
            minY < wallMargin ||
            (minX < cornerMargin && minY < cornerMargin)
    }

    private fun isAngleSafe(snake: SnakeEntity, desiredAngle: Float): Boolean {
        val diff = normalizeAngle(desiredAngle - snake.angleRadians)
        // Map desired angle difference to nearest forward/lateral ray clearance check
        var closestIdx = 0
        var closestDiff = Float.MAX_VALUE
        for (i in RAY_OFFSETS_RAD.indices) {
            val d = abs(diff - RAY_OFFSETS_RAD[i])
            if (d < closestDiff) {
                closestDiff = d
                closestIdx = i
            }
        }
        if (rayClearances[closestIdx] <= SAFE_RAY_CLEARANCE_THRESHOLD) {
            return false
        }

        // Sharp or rear turns (|diff| > 0.92 rad) sweep across the turning side's inner and outer
        // rays, so require extra clearance on both before committing.
        if (abs(diff) > OUTER_RAY_OFFSET_RAD) {
            val innerSideIdx = if (diff < 0f) 1 else 2
            val outerSideIdx = if (diff < 0f) 3 else 4
            return rayClearances[innerSideIdx] > SHARP_TURN_INNER_CLEARANCE_THRESHOLD &&
                rayClearances[outerSideIdx] > SAFE_RAY_CLEARANCE_THRESHOLD
        }
        return true
    }

    private fun computeInwardCruiseAngle(snake: SnakeEntity, world: ArenaWorldView): Float {
        val distL = snake.headX
        val distR = world.arenaWidth - snake.headX
        val distT = snake.headY
        val distB = world.arenaHeight - snake.headY
        val minX = min(distL, distR)
        val minY = min(distT, distB)
        val margin = if (minX < 760f && minY < 760f) 760f else 640f
        return if (
            distL < margin ||
            distR < margin ||
            distT < margin ||
            distB < margin
        ) {
            atan2(world.arenaHeight * 0.5f - snake.headY, world.arenaWidth * 0.5f - snake.headX)
        } else {
            snake.angleRadians
        }
    }

    private fun canAffordBoost(snake: SnakeEntity, reserveSegments: Int): Boolean {
        return snake.isFreeTurboActive ||
            snake.targetLength >= ArenaConfig.MIN_BOOST_SEGMENT_COUNT + reserveSegments
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle
        val twoPi = (2.0 * PI).toFloat()
        while (a > PI) a -= twoPi
        while (a < -PI) a += twoPi
        return a
    }

    companion object {
        private const val TACTICIAN_BASE_INTERCEPT_RANGE = 460f
        private const val EASY_BOOSTER_SEEK_RANGE = 280f
        private const val OUTER_RAY_OFFSET_RAD = 0.92f
        private const val SAFE_RAY_CLEARANCE_THRESHOLD = 0.48f
        private const val SHARP_TURN_INNER_CLEARANCE_THRESHOLD = 0.58f

        private const val WALL_RAY_MARGIN = 95f
        private const val BOUNDARY_SENSE_MARGIN = 380f
        private const val STRAIGHT_WALL_ESCAPE_MARGIN = 310f
        private const val CORNER_WALL_ESCAPE_MARGIN = 400f
        private const val CORNER_DANGER_MARGIN = 460f
        private const val STRAIGHT_BOOST_SUPPRESS_MARGIN = 340f
        private const val CORNER_BOOST_SUPPRESS_MARGIN = 440f
        private const val FOOD_WALL_HAZARD_MARGIN = 220f
        private const val CORNER_HAZARD_EXCLUSION = 380f

        private val RAY_OFFSETS_RAD = floatArrayOf(0f, -0.42f, 0.42f, -0.92f, 0.92f, -1.52f, 1.52f)
        private val ESCAPE_CANDIDATE_OFFSETS_RAD = floatArrayOf(0f, -0.45f, 0.45f, -0.88f, 0.88f)
    }
}
