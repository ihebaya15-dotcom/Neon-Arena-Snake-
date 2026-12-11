package com.example

import com.example.game.audio.AudioCategory
import com.example.game.audio.AudioScene
import com.example.game.audio.AudioSettingsManager
import com.example.game.audio.AudioVolumeSink
import com.example.game.audio.BackgroundMusicController
import com.example.game.audio.MusicTrack
import com.example.game.audio.SoundCue
import com.example.game.audio.SoundManager
import com.example.game.audio.SoundPlayer
import com.example.game.audio.audioCategory
import com.example.game.engine.ArenaEngine
import com.example.game.engine.EngineStepOutcome
import com.example.game.engine.SnakeController
import com.example.game.model.ArenaBoosterPickup
import com.example.game.model.ArenaBoosterType
import com.example.game.model.ArenaConfig
import com.example.game.model.BotDifficulty
import com.example.game.model.ControlInput
import com.example.game.model.DeathReason
import com.example.game.model.DifficultyTuning
import com.example.game.model.EyeStyle
import com.example.game.model.FoodOrb
import com.example.game.model.GamePhase
import com.example.game.model.GameResult
import com.example.game.model.PathRingBuffer
import com.example.game.model.PlayerProgress
import com.example.game.model.SnakeEntity
import com.example.game.model.SnakeSkins
import com.example.game.model.SparksEconomy
import com.example.game.model.TrailStyle
import com.example.game.model.UiAccentPreset
import com.example.game.model.Vec2
import androidx.compose.ui.graphics.luminance
import com.example.ui.components.computePreviewSnakePositions
import com.example.ui.components.isCircleInView
import com.example.ui.theme.forHubText
import com.example.ui.viewmodel.GameViewModel
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ArenaEngineTest {
    @Test
    fun startNewGame_spawnsPlayer17MediumBotsAnd750FoodOrbsInSpatialGrid() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0)

        val player = engine.playerSnake
        assertNotNull(player)
        assertEquals(ArenaConfig.INITIAL_SEGMENT_COUNT, player!!.segments.size)
        assertEquals(ArenaConfig.ARENA_WIDTH / 2f, player.headX, 0.01f)
        assertEquals(ArenaConfig.ARENA_HEIGHT / 2f, player.headY, 0.01f)
        assertEquals(1 + DifficultyTuning.MEDIUM.targetBots, engine.snakes.size)
        assertEquals(DifficultyTuning.MEDIUM.targetFoodCount, engine.foodOrbs.size)

        // Verify all Medium bots spawn safely away from the player
        engine.snakes.filter { !it.isPlayer }.forEach { bot ->
            val d = hypot(bot.headX - player.headX, bot.headY - player.headY)
            assertTrue("Bot spawned too close to player: $d", d >= ArenaConfig.BOT_MIN_DIST_FROM_PLAYER - 1f)
        }

        val hud = engine.buildHudSnapshot(forceRefreshFoodBlips = true)
        assertEquals(3, hud.topThree.size)
        assertEquals(DifficultyTuning.MEDIUM.targetBots, hud.botBlips.size)
        assertEquals(1, hud.botBlips.count { it.isLeader })
    }

    @Test
    fun botElimination_convertsBodyToLootAwardsPlayerAndRespawnsReplacementBot() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)

        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f

        // Register an enemy bot heading straight into the player's body segment at x=3500, y=3620
        val enemySegments = MutableList(16) { idx -> Vec2(3420f - idx * 13.5f, 3620f) }
        val enemy = SnakeEntity(
            id = "bot_test_victim",
            displayName = "TEST-BOT",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 3488f,
            headY = 3620f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 16f,
            score = 120,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = enemySegments,
        )
        engine.registerSnake(
            enemy,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )

        // Step a couple frames until enemy head hits player body
        repeat(4) {
            val res = engine.step(0.03f)
            assertTrue(res is EngineStepOutcome.Running)
        }

        assertTrue("Player should score elimination", player.eliminationsCount >= 1)
        assertTrue("Player should receive elimination bonus", player.score >= ArenaConfig.ELIMINATION_BONUS_POINTS)
        assertTrue("Defeated snake should drop high-value loot orbs", engine.foodOrbs.any { it.isLootDrop })
        // Dead bot is removed immediately and queued for respawn after difficulty delay
        assertEquals(1, engine.snakes.size)
        assertEquals(1, engine.botManager.pendingRespawnCount)
        assertTrue(engine.snakes.none { it.id == "bot_test_victim" })

        // Stepping past Medium respawnDelaySec (0.9s) spawns the queued replacement bot
        repeat(20) {
            val res = engine.step(0.05f)
            assertTrue(res is EngineStepOutcome.Running)
        }
        assertEquals(0, engine.botManager.pendingRespawnCount)
        assertEquals(2, engine.snakes.size)
    }

    @Test
    fun playerHittingEnemyBody_endsRoundWithKillerName() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.SOLAR_GOLD, currentBestScore = 0, spawnBots = false)

        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f

        // Place an enemy bot horizontally right across the player's upward path (y = 3470)
        val enemySegments = MutableList(18) { idx -> Vec2(3560f - idx * 13.5f, 3470f) }
        val enemy = SnakeEntity(
            id = "bot_killer",
            displayName = "APEX-9",
            isPlayer = false,
            skin = SnakeSkins.ULTRAVIOLET,
            headX = 3650f,
            headY = 3470f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 18f,
            score = 500,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = enemySegments,
        )
        engine.registerSnake(
            enemy,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )

        var outcome: EngineStepOutcome = EngineStepOutcome.Running
        repeat(10) {
            if (outcome is EngineStepOutcome.Running) {
                outcome = engine.step(0.03f)
            }
        }

        assertTrue(outcome is EngineStepOutcome.Ended)
        val ended = outcome as EngineStepOutcome.Ended
        assertEquals(DeathReason.ENEMY_BODY_COLLISION, ended.result.deathReason)
        assertEquals("APEX-9", ended.result.killerName)
    }

    @Test
    fun simulationWithSmartBots_maintainsBotCapacityAcross120Frames() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0)

        repeat(120) {
            val outcome = engine.step(0.03f)
            if (outcome is EngineStepOutcome.Ended) return@repeat
        }

        val activeBots = engine.snakes.count { !it.isPlayer && it.isAlive }
        val totalCapacity = activeBots + engine.botManager.pendingRespawnCount
        assertTrue(
            "Active + queued bots ($totalCapacity) must stay in Medium bounds ${DifficultyTuning.MEDIUM.minBots}..${DifficultyTuning.MEDIUM.maxBots}",
            totalCapacity in DifficultyTuning.MEDIUM.minBots..DifficultyTuning.MEDIUM.maxBots,
        )
    }

    @Test
    fun pathRingBuffer_handlesWrapAroundAndGrowCleanly() {
        val buffer = PathRingBuffer(initialCapacity = 16)
        for (i in 0 until 24) {
            buffer.pushNewest(i.toFloat(), i * 2f)
            if (buffer.size > 10) {
                buffer.dropOldest(1)
            }
        }
        assertEquals(10, buffer.size)
        assertEquals(23f, buffer.xFromNewest(0), 0.01f)
        assertEquals(46f, buffer.yFromNewest(0), 0.01f)
        assertEquals(14f, buffer.oldestX(), 0.01f)

        for (i in 24 until 44) {
            buffer.pushNewest(i.toFloat(), i * 2f)
        }
        assertEquals(30, buffer.size)
        assertEquals(43f, buffer.xFromNewest(0), 0.01f)
        assertEquals(14f, buffer.oldestX(), 0.01f)
    }

    @Test
    fun spatialGrid_queriesOnlyLocal500x500Buckets() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)

        val nearOrb = FoodOrb(
            id = 9001,
            x = 260f,
            y = 260f,
            radius = 8f,
            points = 10,
            growthValue = 0.5f,
            colorIndex = 0,
            pulsePhase = 0f,
        )
        val farOrb = FoodOrb(
            id = 9002,
            x = 6400f,
            y = 6400f,
            radius = 8f,
            points = 10,
            growthValue = 0.5f,
            colorIndex = 0,
            pulsePhase = 0f,
        )
        engine.spatialGrid.rebuildFoodGrid(listOf(nearOrb, farOrb))

        val queried = mutableListOf<FoodOrb>()
        engine.spatialGrid.queryFoodInRadius(250f, 250f, 100f, queried)
        assertEquals(1, queried.size)
        assertEquals(9001, queried.first().id)
    }

    @Test
    fun buildHudSnapshot_reusesCachedFoodBlipsAcrossIntermediateFrames() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)

        val first = engine.buildHudSnapshot()
        val second = engine.buildHudSnapshot()
        assertSame(first.foodBlips, second.foodBlips)
    }

    @Test
    fun joystickVector_rotatesSnakeAndBoostStopsAtMinimumLength() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.PLASMA_MAGENTA, currentBestScore = 0, spawnBots = false)

        engine.playerController.updateJoystickVector(1f, 0f)
        val toggledOn = engine.togglePlayerBoost()
        assertTrue(toggledOn)

        repeat(160) {
            engine.step(0.03f)
        }

        val player = engine.playerSnake!!
        assertFalse(player.isBoosting)
        assertFalse(engine.playerController.isBoostEnabled())
        assertTrue(player.segments.size >= ArenaConfig.MIN_BOOST_SEGMENT_COUNT)
        assertTrue(engine.foodOrbs.count { !it.isBoostDrop && !it.isLootDrop } >= ArenaConfig.TARGET_FOOD_COUNT)
    }

    @Test
    fun hittingArenaBoundary_endsRoundWithGameOver() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.TOXIC_LIME, currentBestScore = 0, spawnBots = false)

        var outcome: EngineStepOutcome = EngineStepOutcome.Running
        repeat(600) {
            if (outcome is EngineStepOutcome.Running) {
                outcome = engine.step(0.03f)
            }
        }

        assertTrue(outcome is EngineStepOutcome.Ended)
        val ended = outcome as EngineStepOutcome.Ended
        assertEquals(DeathReason.ARENA_BOUNDARY, ended.result.deathReason)
    }

    @Test
    fun botManager_queuesWallCollidingBotAndRespawnsAfterDifficultyDelay() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = true)

        val initialBots = engine.snakes.filter { !it.isPlayer }
        val initialBotIds = initialBots.map { it.id }.toSet()
        assertEquals(DifficultyTuning.MEDIUM.targetBots, initialBots.size)

        // Drive one bot outside the arena wall so it collides with the boundary
        val doomedBot = initialBots.first()
        val doomedId = doomedBot.id
        doomedBot.headX = 2f
        doomedBot.headY = 3500f
        doomedBot.angleRadians = kotlin.math.PI.toFloat()

        val outcome = engine.step(0.03f)
        assertTrue(outcome is EngineStepOutcome.Running)

        val botsAfterWallHit = engine.snakes.filter { !it.isPlayer && it.isAlive }
        assertTrue("Wall-colliding bot should be removed immediately", botsAfterWallHit.none { it.id == doomedId })
        assertTrue(
            "Eliminated bot should remain queued before 0.9s delay elapses",
            engine.botManager.pendingRespawnCount >= 1,
        )
        assertTrue(
            "Active + queued count must stay in Medium bounds",
            (botsAfterWallHit.size + engine.botManager.pendingRespawnCount) in
                DifficultyTuning.MEDIUM.minBots..DifficultyTuning.MEDIUM.maxBots,
        )

        // Advance simulation time past Medium respawnDelaySec (0.9s) while holding player inside safe area
        repeat(22) { idx ->
            val turnX = if ((idx / 6) % 2 == 0) 1f else -1f
            engine.playerController.updateJoystickVector(turnX, 0.2f)
            val stepOutcome = engine.step(0.05f)
            assertTrue(stepOutcome is EngineStepOutcome.Running)
        }

        val botsAfterDelay = engine.snakes.filter { !it.isPlayer && it.isAlive }
        assertTrue(
            "Active + queued count after delay (${botsAfterDelay.size} + ${engine.botManager.pendingRespawnCount}) must stay in Medium bounds",
            (botsAfterDelay.size + engine.botManager.pendingRespawnCount) in
                DifficultyTuning.MEDIUM.minBots..DifficultyTuning.MEDIUM.maxBots,
        )
        val newlySpawnedBots = botsAfterDelay.filter { it.id !in initialBotIds }
        assertTrue("Queued replacement bot should have spawned after 0.9s delay", newlySpawnedBots.isNotEmpty())
        newlySpawnedBots.forEach { bot ->
            val minMargin = ArenaConfig.BOT_SPAWN_MARGIN - 120f
            assertTrue(bot.headX in minMargin..(ArenaConfig.ARENA_WIDTH - minMargin))
            assertTrue(bot.headY in minMargin..(ArenaConfig.ARENA_HEIGHT - minMargin))
        }
        botsAfterDelay.forEach { bot ->
            assertTrue(bot.headX in 0f..ArenaConfig.ARENA_WIDTH)
            assertTrue(bot.headY in 0f..ArenaConfig.ARENA_HEIGHT)
        }
    }

    @Test
    fun botAiController_evaluatesAngleSafetyUsingCurrentSnakeHeadingBeforeFallback() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val westAngle = kotlin.math.PI.toFloat()
        val bot = SnakeEntity(
            id = "bot_heading_test",
            displayName = "TEST",
            isPlayer = false,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 2000f,
            headY = 2000f,
            angleRadians = westAngle,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx -> Vec2(2000f + idx * ArenaConfig.SEGMENT_SPACING, 2000f) },
        )

        // Obstacle sits 110 units away at westAngle - 1.15 rad: blocks the -0.92 rad ray (~107 units)
        // while staying > 73 units clear of the inner -0.42 rad ray.
        val blockerOffsetAngle = westAngle - 1.15f
        val blockerSegs = MutableList(10) { idx ->
            val dist = 110f + idx * 10f
            Vec2(
                2000f + kotlin.math.cos(blockerOffsetAngle) * dist,
                2000f + kotlin.math.sin(blockerOffsetAngle) * dist,
            )
        }
        val blocker = SnakeEntity(
            id = "enemy_blocker",
            displayName = "BLOCKER",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = blockerSegs.first().x,
            headY = blockerSegs.first().y,
            angleRadians = blockerOffsetAngle,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 10f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = blockerSegs,
        )

        // High-value orb on the blocked -0.92 rad flank (South-West: sin > 0),
        // moderate orb on the safe +0.92 rad flank (North-West: sin < 0).
        val blockedAngle = westAngle - 0.92f
        val blockedLootOrb = FoodOrb(
            id = 1,
            x = 2000f + kotlin.math.cos(blockedAngle) * 210f,
            y = 2000f + kotlin.math.sin(blockedAngle) * 210f,
            radius = 12f,
            points = 120,
            growthValue = 1.5f,
            colorIndex = 0,
            pulsePhase = 0f,
            isLootDrop = true,
        )
        val safeAngle = westAngle + 0.92f
        val safeOrb = FoodOrb(
            id = 2,
            x = 2000f + kotlin.math.cos(safeAngle) * 220f,
            y = 2000f + kotlin.math.sin(safeAngle) * 220f,
            radius = 8f,
            points = 20,
            growthValue = 0.5f,
            colorIndex = 1,
            pulsePhase = 0f,
        )

        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = listOf(blockedLootOrb, safeOrb)
            override val snakes = listOf(bot, blocker)
            override val spatialGrid = grid
        }
        grid.rebuildFoodGrid(world.foodOrbs)
        grid.rebuildSnakeGrid(world.snakes)

        val controller = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            botSlot = 1, // frameCounter becomes 2 -> evaluates on very first sampleInput call
            random = kotlin.random.Random(42),
        )
        val input = controller.sampleInput(bot, world, 0.016f)

        // Must reject the blocked -0.92 rad loot orb (vectorY > 0) and steer toward the safe +0.92 rad orb (vectorY < -0.25)
        assertTrue(
            "Bot heading West must reject blocked -0.92 rad orb and steer North-West (vectorY=${input.vectorY})",
            input.vectorY < -0.25f,
        )
    }

    @Test
    fun botManager_initializesAtLeast75PercentAggressivePersonalities() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = true)

        val bots = engine.snakes.filter { !it.isPlayer }
        val aggressiveCount = bots.count {
            it.personality == com.example.game.model.BotPersonality.HUNTER ||
                it.personality == com.example.game.model.BotPersonality.TACTICIAN
        }
        assertTrue(
            "Expected >= 75% aggressive bots (13/17 in Medium), got $aggressiveCount/${bots.size}",
            aggressiveCount * 4 >= bots.size * 3,
        )
    }

    @Test
    fun hunterBot_prioritizesPlayerWithin900UnitsAndBoostsAtMinPlus4() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val hunterSegmentsCount = ArenaConfig.MIN_BOOST_SEGMENT_COUNT + 4 // 16 segments
        val hunter = SnakeEntity(
            id = "bot_hunter",
            displayName = "HUNTER-1",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 3000f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = hunterSegmentsCount.toFloat(),
            score = 160,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(hunterSegmentsCount) { idx ->
                Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3500f)
            },
        )

        // Rival bot sits 440 units away (below-left), while player sits 510 units ahead-right.
        // Because player gets 0.5x effective distance (255 < 440), hunter must choose the player.
        val rivalBot = SnakeEntity(
            id = "bot_rival",
            displayName = "RIVAL",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 3000f,
            headY = 3940f,
            angleRadians = (kotlin.math.PI / 2.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 150,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx ->
                Vec2(3000f, 3940f - idx * ArenaConfig.SEGMENT_SPACING)
            },
        )
        val player = SnakeEntity(
            id = "local_player",
            displayName = "أنت",
            isPlayer = true,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3510f,
            headY = 3500f,
            angleRadians = (-kotlin.math.PI / 2.0).toFloat(), // moving North
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 24f,
            score = 300,
            foodEatenCount = 5,
            spawnProtectionSec = 0f,
            segments = MutableList(24) { idx ->
                Vec2(3510f, 3500f + idx * ArenaConfig.SEGMENT_SPACING)
            },
        )

        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(hunter, rivalBot, player)
            override val spatialGrid = grid
        }
        grid.rebuildFoodGrid(world.foodOrbs)
        grid.rebuildSnakeGrid(world.snakes)

        val controller = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 1,
            random = kotlin.random.Random(7),
        )
        val input = controller.sampleInput(hunter, world, 0.016f)

        // Should steer East & North (vectorX > 0, vectorY < 0) ahead of the North-moving player, with boost active
        assertTrue("Hunter should steer toward player cutoff (vectorX=${input.vectorX})", input.vectorX > 0.6f)
        assertTrue("Hunter should lead North ahead of player nose (vectorY=${input.vectorY})", input.vectorY < -0.15f)
        assertTrue("Hunter at MIN+4 segments should activate intercept boost", input.isBoostActive)
    }

    @Test
    fun tacticianBot_opportunisticallyInterceptsNearbyPlayer() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val tactician = SnakeEntity(
            id = "bot_tactician",
            displayName = "TACTIC",
            isPlayer = false,
            skin = SnakeSkins.ULTRAVIOLET,
            headX = 3000f,
            headY = 3000f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 22f,
            score = 220,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.TACTICIAN,
            segments = MutableList(22) { idx ->
                Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3000f)
            },
        )
        val player = SnakeEntity(
            id = "local_player",
            displayName = "أنت",
            isPlayer = true,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3360f,
            headY = 3020f,
            angleRadians = (kotlin.math.PI / 2.0).toFloat(), // moving South
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 22f,
            score = 200,
            foodEatenCount = 2,
            spawnProtectionSec = 0f,
            segments = MutableList(22) { idx ->
                Vec2(3360f, 3020f - idx * ArenaConfig.SEGMENT_SPACING)
            },
        )

        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(tactician, player)
            override val spatialGrid = grid
        }
        grid.rebuildFoodGrid(world.foodOrbs)
        grid.rebuildSnakeGrid(world.snakes)

        val controller = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.TACTICIAN,
            botSlot = 1,
            random = kotlin.random.Random(11),
        )
        val input = controller.sampleInput(tactician, world, 0.016f)

        assertTrue("Tactician should intercept ahead of South-moving player (vectorX=${input.vectorX})", input.vectorX > 0.6f)
        assertTrue("Tactician should lead South ahead of player nose (vectorY=${input.vectorY})", input.vectorY > 0.15f)
        assertTrue("Tactician should boost into opportunistic cutoff", input.isBoostActive)
    }

    @Test
    fun difficultyLevels_scaleAggressiveBotMixAcrossEasyMediumHard() {
        val engine = ArenaEngine()

        engine.startNewGame(
            SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = true,
            difficulty = com.example.game.model.BotDifficulty.EASY,
        )
        val easyAggressive = engine.snakes.count {
            !it.isPlayer && (
                it.personality == com.example.game.model.BotPersonality.HUNTER ||
                    it.personality == com.example.game.model.BotPersonality.TACTICIAN
                )
        }
        assertEquals(7, easyAggressive) // 7 of 14 (50%)
        assertEquals(50, com.example.game.model.BotDifficulty.EASY.aggressiveSharePercent)

        engine.startNewGame(
            SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = true,
            difficulty = com.example.game.model.BotDifficulty.MEDIUM,
        )
        val mediumAggressive = engine.snakes.count {
            !it.isPlayer && (
                it.personality == com.example.game.model.BotPersonality.HUNTER ||
                    it.personality == com.example.game.model.BotPersonality.TACTICIAN
                )
        }
        assertEquals(13, mediumAggressive) // 13 of 17 (~76.5%)
        assertEquals(76, com.example.game.model.BotDifficulty.MEDIUM.aggressiveSharePercent)

        engine.startNewGame(
            SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = true,
            difficulty = com.example.game.model.BotDifficulty.HARD,
        )
        val hardAggressive = engine.snakes.count {
            !it.isPlayer && (
                it.personality == com.example.game.model.BotPersonality.HUNTER ||
                    it.personality == com.example.game.model.BotPersonality.TACTICIAN
                )
        }
        assertEquals(18, hardAggressive) // 18 of 20 (90%)
        assertEquals(90, com.example.game.model.BotDifficulty.HARD.aggressiveSharePercent)
    }

    @Test
    fun difficultyLevels_adjustReactionCadenceSenseRangeAndBoostDuration() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val segCount = 26

        fun createHunter(id: String) = SnakeEntity(
            id = id,
            displayName = id,
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 3000f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = segCount.toFloat(),
            score = 260,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(segCount) { idx ->
                Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3500f)
            },
        )

        // Place player 320 units ahead (inside both Easy 388f and Hard 675f boost engage ranges)
        val player = SnakeEntity(
            id = "local_player",
            displayName = "أنت",
            isPlayer = true,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3320f,
            headY = 3500f,
            angleRadians = (-kotlin.math.PI / 2.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 24f,
            score = 300,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(24) { idx ->
                Vec2(3320f, 3500f + idx * ArenaConfig.SEGMENT_SPACING)
            },
        )

        val easyBot = createHunter("easy_hunter")
        val hardBot = createHunter("hard_hunter")
        val easyGrid = com.example.game.engine.ArenaSpatialGrid()
        val hardGrid = com.example.game.engine.ArenaSpatialGrid()

        val easyWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(easyBot, player)
            override val spatialGrid = easyGrid
        }
        val hardWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(hardBot, player)
            override val spatialGrid = hardGrid
        }
        easyGrid.rebuildFoodGrid(easyWorld.foodOrbs)
        easyGrid.rebuildSnakeGrid(easyWorld.snakes)
        hardGrid.rebuildFoodGrid(hardWorld.foodOrbs)
        hardGrid.rebuildSnakeGrid(hardWorld.snakes)

        val easyController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 0,
            difficulty = com.example.game.model.BotDifficulty.EASY,
            random = kotlin.random.Random(1),
        )
        val hardController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 0,
            difficulty = com.example.game.model.BotDifficulty.HARD,
            random = kotlin.random.Random(1),
        )

        // Frame 1 triggers initial boost on both bots because cachedInput starts as IDLE.
        val easyStart = easyController.sampleInput(easyBot, easyWorld, 0.016f)
        val hardStart = hardController.sampleInput(hardBot, hardWorld, 0.016f)
        assertTrue(easyStart.isBoostActive)
        assertTrue(hardStart.isBoostActive)

        // Advance time by 0.75s (beyond Easy max 0.65s, well inside Hard min 0.95s)
        // Use a far player so neither bot re-triggers a fresh boost after initial burst.
        player.headX = 6200f
        easyGrid.rebuildSnakeGrid(easyWorld.snakes)
        hardGrid.rebuildSnakeGrid(hardWorld.snakes)

        val easyAfter750ms = easyController.sampleInput(easyBot, easyWorld, 0.75f)
        val hardAfter750ms = hardController.sampleInput(hardBot, hardWorld, 0.75f)

        assertFalse("Easy boost should expire within <= 0.65s", easyAfter750ms.isBoostActive)
        assertTrue("Hard boost should stay active beyond 0.75s (>= 0.95s)", hardAfter750ms.isBoostActive)

        // Verify Hard re-evaluates every single frame (interval=1) while Easy waits 4 frames
        assertTrue(
            com.example.game.model.BotDifficulty.HARD.reactionIntervalFrames <
                com.example.game.model.BotDifficulty.MEDIUM.reactionIntervalFrames &&
                com.example.game.model.BotDifficulty.MEDIUM.reactionIntervalFrames <
                com.example.game.model.BotDifficulty.EASY.reactionIntervalFrames,
        )
    }

    @Test
    fun sparksEconomy_scalesWithDurationEliminationsAndDifficulty() {
        val baseResult = GameResult(
            finalScore = 500,
            peakLength = 40,
            survivedSeconds = 40,
            foodEaten = 12,
            eliminationsCount = 2,
            bestRank = 3,
            isNewBest = false,
            deathReason = DeathReason.ARENA_BOUNDARY,
        )
        val easySparks = SparksEconomy.calculateMatchReward(baseResult, BotDifficulty.EASY)
        val mediumSparks = SparksEconomy.calculateMatchReward(baseResult, BotDifficulty.MEDIUM)
        val hardSparks = SparksEconomy.calculateMatchReward(baseResult, BotDifficulty.HARD)

        // (40s * 0.5 = 20) + (2 * 15 = 30) = 50 -> Easy=50, Medium=63, Hard=75
        assertEquals(50, easySparks)
        assertEquals(63, mediumSparks)
        assertEquals(75, hardSparks)

        val shortSurvival = baseResult.copy(finalScore = 0, eliminationsCount = 0, survivedSeconds = 10, foodEaten = 0)
        assertEquals(5, SparksEconomy.calculateMatchReward(shortSurvival, BotDifficulty.EASY))

        val instantQuit = baseResult.copy(finalScore = 0, eliminationsCount = 0, survivedSeconds = 0, foodEaten = 0)
        assertEquals(0, SparksEconomy.calculateMatchReward(instantQuit, BotDifficulty.EASY))
    }

    @Test
    fun playerProgress_coordinatedAccentTracksSkinOrExplicitPreset() {
        val synced = PlayerProgress(
            equippedSkinId = SnakeSkins.PLASMA_MAGENTA.id,
            accentPresetId = UiAccentPreset.SYNC_WITH_SKIN.id,
        )
        assertEquals(SnakeSkins.PLASMA_MAGENTA.primaryColor, synced.coordinatedAccentColor)

        val customPreset = synced.copy(accentPresetId = UiAccentPreset.SOLAR_GOLD.id)
        assertEquals(UiAccentPreset.SOLAR_GOLD.color, customPreset.coordinatedAccentColor)
    }

    @Test
    fun gameViewModel_storePurchasesAndCustomizationPropagateToEngine() {
        val viewModel = GameViewModel(persistenceManager = null)
        val initialBalance = viewModel.uiState.value.progress.sparksBalance
        assertEquals(SparksEconomy.INITIAL_STARTER_SPARKS, initialBalance)

        // Purchase Plasma Magenta (120 sparks) -> balance becomes 60, skin equipped
        viewModel.purchaseOrEquipSkin(SnakeSkins.PLASMA_MAGENTA)
        assertEquals(60, viewModel.uiState.value.progress.sparksBalance)
        assertTrue(SnakeSkins.PLASMA_MAGENTA.id in viewModel.uiState.value.progress.unlockedSkinIds)
        assertEquals(SnakeSkins.PLASMA_MAGENTA, viewModel.uiState.value.selectedSkin)
        assertEquals(SnakeSkins.PLASMA_MAGENTA.primaryColor, viewModel.uiState.value.coordinatedAccentColor)

        // Attempting to buy an expensive trail (190 sparks) with only 60 sparks must be rejected
        viewModel.purchaseOrEquipTrail(TrailStyle.PULSE_RINGS)
        assertEquals(60, viewModel.uiState.value.progress.sparksBalance)
        assertFalse(TrailStyle.PULSE_RINGS.id in viewModel.uiState.value.progress.unlockedTrailIds)

        // Start a game and verify selected skin/trail/eye propagate to ArenaEngine playerSnake
        viewModel.purchaseOrEquipEye(EyeStyle.CYBER_ROUND)
        viewModel.startGame(BotDifficulty.MEDIUM)
        val player = viewModel.engine.playerSnake!!
        assertEquals(SnakeSkins.PLASMA_MAGENTA, player.skin)
        assertEquals(TrailStyle.CLASSIC_GLOW, player.trailStyle)
        assertEquals(EyeStyle.CYBER_ROUND, player.eyeStyle)
    }

    @Test
    fun pressAndHoldBoost_continuesWhenJoystickReleasedAndStopsOnFingerUp() {
        val viewModel = GameViewModel(persistenceManager = null)
        viewModel.startGame(BotDifficulty.EASY)

        val player = viewModel.engine.playerSnake!!
        val initialAngle = player.angleRadians

        // 1. Steer East with joystick finger
        viewModel.onJoystickVectorChanged(1f, 0f)
        repeat(8) { viewModel.stepSimulation(0.03f) }
        val steeredAngle = player.angleRadians

        // 2. Place second finger anywhere -> boost activates immediately
        viewModel.onSecondFingerBoostHeldChanged(true)
        assertTrue(viewModel.uiState.value.hudSnapshot.isBoostActive)
        assertTrue(player.isBoosting)

        // 3. Release joystick finger (0, 0) while second finger stays pressed -> boost continues & heading holds
        viewModel.onJoystickVectorChanged(0f, 0f)
        repeat(5) { viewModel.stepSimulation(0.03f) }
        assertTrue("Boost must remain active while second finger is still pressed", player.isBoosting)
        assertTrue(viewModel.uiState.value.hudSnapshot.isBoostActive)
        assertEquals(steeredAngle, player.angleRadians, 0.0001f)
        assertTrue(steeredAngle != initialAngle)

        // 4. Also hold visual indicator, then release second finger -> boost still held via indicator
        viewModel.onIndicatorBoostHeldChanged(true)
        viewModel.onSecondFingerBoostHeldChanged(false)
        assertTrue(viewModel.uiState.value.hudSnapshot.isBoostActive)

        // 5. Release indicator -> boost stops cleanly
        viewModel.onIndicatorBoostHeldChanged(false)
        assertFalse(viewModel.uiState.value.hudSnapshot.isBoostActive)
        assertFalse(player.isBoosting)
    }

    @Test
    fun arenaBoosters_botsAndPlayerCanCollectWhileHudAndSoundsRemainPlayerOnly() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!

        // 12 boosters initialized when bots are enabled
        val botsEngine = ArenaEngine()
        botsEngine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = true)
        assertEquals(ArenaConfig.TARGET_BOOSTER_COUNT, botsEngine.boosters.size)

        // Spawn a SCORE_2X booster directly in front of an enemy bot
        val botStart = Vec2(2500f, 2500f)
        val bot = SnakeEntity(
            id = "bot_booster_collect",
            displayName = "BST-BOT",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = botStart.x,
            headY = botStart.y,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 18f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(18) { idx -> Vec2(botStart.x - idx * ArenaConfig.SEGMENT_SPACING, botStart.y) },
        )
        engine.registerSnake(
            bot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        val botBooster = engine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, botStart.x + 8f, botStart.y)

        engine.step(0.03f)
        val cuesAfterBotCollect = mutableListOf<SoundCue>()
        engine.drainSoundCues(cuesAfterBotCollect)

        assertTrue("Bots must collect arena boosters", botBooster.isCollected)
        assertTrue("Bot must activate collected SCORE_2X booster", bot.isScore2xBoosterActive)
        assertFalse("Bot booster must NOT activate player booster", engine.hasPlayerBooster(ArenaBoosterType.SCORE_2X))
        assertTrue("Bot booster pickup must NOT populate player HUD", engine.buildHudSnapshot().activeBoosters.isEmpty())
        assertFalse("Bot booster pickup must NOT emit player collect sound", cuesAfterBotCollect.contains(SoundCue.BOOSTER_COLLECT))

        // Spawn booster right ahead of player moving North
        val playerBooster = engine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, player.headX, player.headY - 8f)
        engine.step(0.03f)
        val cuesAfterPlayerCollect = mutableListOf<SoundCue>()
        engine.drainSoundCues(cuesAfterPlayerCollect)

        assertTrue("Player must collect booster", playerBooster.isCollected)
        assertTrue(engine.hasPlayerBooster(ArenaBoosterType.SCORE_2X))
        assertTrue(cuesAfterPlayerCollect.contains(SoundCue.BOOSTER_COLLECT))
        val hud = engine.buildHudSnapshot()
        assertEquals(1, hud.activeBoosters.size)
        assertEquals(ArenaBoosterType.SCORE_2X, hud.activeBoosters.first().type)
        assertTrue(hud.activeBoosters.first().remainingSeconds > 9f)
    }

    @Test
    fun magnetBooster_pullsDistantFoodOrbsWithinExpandedRadius() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!

        val distantOrb = FoodOrb(
            id = 9901,
            x = player.headX + 200f,
            y = player.headY,
            radius = 10f,
            points = 25,
            growthValue = 0.75f,
            colorIndex = 0,
            pulsePhase = 0f,
        )
        val mutableOrbs = engine.foodOrbs as MutableList<FoodOrb>
        mutableOrbs.add(distantOrb)
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)

        engine.spawnBoosterPickup(ArenaBoosterType.MAGNET, player.headX, player.headY - 6f)
        engine.step(0.03f)

        assertTrue(engine.hasPlayerBooster(ArenaBoosterType.MAGNET))
        assertTrue(player.isMagnetBoosterActive)
        assertTrue("Magnet booster should pull orb 200u away toward player", distantOrb.x < player.headX + 200f)
    }

    @Test
    fun score2xBooster_doublesFoodAndEliminationPoints() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f

        engine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, player.headX, player.headY - 6f)

        val bonusOrb = FoodOrb(
            id = 9902,
            x = player.headX,
            y = player.headY - 12f,
            radius = 10f,
            points = 25,
            growthValue = 0.75f,
            colorIndex = 1,
            pulsePhase = 0f,
        )
        (engine.foodOrbs as MutableList<FoodOrb>).add(bonusOrb)
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)

        engine.step(0.03f)
        assertTrue(bonusOrb.isConsumed)
        assertTrue("25-point orb must award 50 points with SCORE_2X", player.score >= 50)

        val scoreBeforeKill = player.score
        val victimSegs = MutableList(16) { idx -> Vec2(player.headX - 80f - idx * 13.5f, player.headY + 120f) }
        val victim = SnakeEntity(
            id = "bot_2x_victim",
            displayName = "TARGET",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = player.headX - 10f,
            headY = player.headY + 120f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 16f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = victimSegs,
        )
        engine.registerSnake(
            victim,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        repeat(4) { engine.step(0.03f) }
        assertTrue(
            "Elimination under SCORE_2X must award 2x bonus points",
            player.score >= scoreBeforeKill + ArenaConfig.ELIMINATION_BONUS_POINTS * 2,
        )
    }

    @Test
    fun freeTurboBooster_boostsAtMinimumLengthWithoutDrainingSegments() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        (engine.foodOrbs as MutableList<FoodOrb>).clear()
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)
        player.targetLength = ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat()

        engine.spawnBoosterPickup(ArenaBoosterType.FREE_TURBO, player.headX, player.headY - 6f)
        // Frame 1 moves onto the pickup and collects it; frame 2 applies turbo movement speed
        engine.step(0.03f)
        engine.step(0.03f)

        assertTrue(engine.hasPlayerBooster(ArenaBoosterType.FREE_TURBO))
        assertTrue(player.isBoosting)
        assertEquals(
            ArenaConfig.BASE_SPEED * ArenaConfig.BOOST_SPEED_MULTIPLIER,
            player.currentSpeed,
            1.0f,
        )
        assertEquals(
            ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat(),
            player.targetLength,
            0.001f,
        )

        // Advance beyond FREE_TURBO_DURATION_SEC while turning back toward center so player stays in-bounds
        val stepsToExpire = (ArenaConfig.FREE_TURBO_DURATION_SEC / 0.05f).toInt() + 2
        repeat(stepsToExpire) { idx ->
            val dir = if ((idx / 25) % 2 == 0) 1f else -1f
            engine.playerController.updateJoystickVector(dir, 0.3f)
            val outcome = engine.step(0.05f)
            assertTrue(outcome is EngineStepOutcome.Running)
        }
        assertFalse(engine.hasPlayerBooster(ArenaBoosterType.FREE_TURBO))
        assertFalse(player.isBoosting)
    }

    @Test
    fun soundCues_playOnceOnBoostIgnitionBoosterCollectEliminationAndGameOverRespectingMute() {
        val playedCues = mutableListOf<SoundCue>()
        val viewModel = GameViewModel(
            persistenceManager = null,
            soundPlayer = SoundPlayer { cue -> playedCues.add(cue) },
        )
        viewModel.startGame(BotDifficulty.EASY)

        // 1. Hold second finger -> single BOOST_IGNITION on start, not repeated while held
        viewModel.onSecondFingerBoostHeldChanged(true)
        repeat(4) { viewModel.stepSimulation(0.03f) }
        assertEquals(1, playedCues.count { it == SoundCue.BOOST_IGNITION })
        viewModel.onSecondFingerBoostHeldChanged(false)
        playedCues.clear()

        // 2. Collect MAGNET booster -> emits BOOSTER_COLLECT
        val player = viewModel.engine.playerSnake!!
        player.spawnProtectionSec = 0f
        viewModel.engine.spawnBoosterPickup(ArenaBoosterType.MAGNET, player.headX, player.headY - 6f)
        viewModel.stepSimulation(0.03f)
        assertTrue(SoundCue.BOOSTER_COLLECT in playedCues)
        playedCues.clear()

        // 3. Mute toggles off playback cleanly
        viewModel.toggleSoundMuted()
        assertTrue(viewModel.uiState.value.progress.isSoundMuted)
        viewModel.onSecondFingerBoostHeldChanged(true)
        assertTrue("Muted state must suppress sound playback", playedCues.isEmpty())
        viewModel.onSecondFingerBoostHeldChanged(false)
        viewModel.toggleSoundMuted()
        assertFalse(viewModel.uiState.value.progress.isSoundMuted)

        // 4. Bot elimination -> emits ELIMINATION
        val victimSegs = MutableList(16) { idx -> Vec2(player.headX - 80f - idx * 13.5f, player.headY + 120f) }
        val victim = SnakeEntity(
            id = "bot_sfx_victim",
            displayName = "SFX-BOT",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = player.headX - 10f,
            headY = player.headY + 120f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 16f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = victimSegs,
        )
        viewModel.engine.registerSnake(
            victim,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        repeat(4) { viewModel.stepSimulation(0.03f) }
        assertTrue(SoundCue.ELIMINATION in playedCues)
        playedCues.clear()

        // 5. Player hitting wall -> emits GAME_OVER
        player.headX = 2f
        player.angleRadians = kotlin.math.PI.toFloat()
        viewModel.stepSimulation(0.03f)
        assertTrue(SoundCue.GAME_OVER in playedCues)
    }

    @Test
    fun settingsOverlayAndHapticsToggle_updateUiStateCleanly() {
        val viewModel = GameViewModel(persistenceManager = null)
        assertFalse(viewModel.uiState.value.isSettingsOverlayVisible)
        assertTrue(viewModel.uiState.value.progress.isHapticsEnabled)
        assertFalse(viewModel.uiState.value.progress.isWhiteHubEnabled)

        viewModel.openSettingsOverlay()
        assertTrue(viewModel.uiState.value.isSettingsOverlayVisible)

        viewModel.toggleWhiteHubTheme()
        assertTrue(viewModel.uiState.value.progress.isWhiteHubEnabled)

        viewModel.toggleHapticsEnabled()
        assertFalse(viewModel.uiState.value.progress.isHapticsEnabled)

        viewModel.toggleSoundMuted()
        assertTrue(viewModel.uiState.value.progress.isSoundMuted)

        viewModel.dismissSettingsOverlay()
        assertFalse(viewModel.uiState.value.isSettingsOverlayVisible)
    }

    @Test
    fun boosterSparkParticleSystem_emitsExpandsAndPrunesNeonSparksOnCollection() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!

        assertTrue(engine.sparkParticleSystem.sparkParticles.isEmpty())
        assertTrue(engine.sparkParticleSystem.shockwaveRings.isEmpty())

        val booster = engine.spawnBoosterPickup(
            type = ArenaBoosterType.FREE_TURBO,
            x = player.headX,
            y = player.headY - 6f,
        )
        engine.step(0.03f)

        assertTrue(booster.isCollected)
        val sparks = engine.sparkParticleSystem.sparkParticles
        val rings = engine.sparkParticleSystem.shockwaveRings
        assertEquals(28, sparks.size)
        assertEquals(2, rings.size)
        assertTrue(sparks.all { it.primaryColor == ArenaBoosterType.FREE_TURBO.accentColor })
        assertTrue(sparks.any { it.style == com.example.game.model.NeonSparkStyle.STREAK })
        assertTrue(sparks.any { it.style == com.example.game.model.NeonSparkStyle.EMBER })

        val initialRingRadius = rings.first().radius
        val firstSpark = sparks.first()
        val initialSparkX = firstSpark.x
        val initialSparkY = firstSpark.y

        // Step a few frames and verify shockwaves expand and sparks move outward
        repeat(4) { engine.step(0.03f) }
        assertTrue(rings.first().radius > initialRingRadius)
        assertTrue(hypot(firstSpark.x - initialSparkX, firstSpark.y - initialSparkY) > 1f)

        // Advance past max spark lifetime (~0.75s) -> all temporary particles & rings prune cleanly
        repeat(20) { engine.step(0.05f) }
        assertTrue("All expired neon sparks should be pruned", engine.sparkParticleSystem.sparkParticles.isEmpty())
        assertTrue("All expired shockwave rings should be pruned", engine.sparkParticleSystem.shockwaveRings.isEmpty())

        // Emit again and verify startNewGame resets active particles
        engine.spawnBoosterPickup(ArenaBoosterType.MAGNET, player.headX, player.headY - 6f)
        engine.step(0.03f)
        assertTrue(engine.sparkParticleSystem.sparkParticles.isNotEmpty())
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        assertTrue(engine.sparkParticleSystem.sparkParticles.isEmpty())
        assertTrue(engine.sparkParticleSystem.shockwaveRings.isEmpty())
    }

    @Test
    fun challengeCatalog_strictlyOrderedFromEasiestToHardestWithEscalatingRewards() {
        val challenges = com.example.game.model.ChallengeCatalog.all
        assertEquals(18, challenges.size)
        for (i in 0 until challenges.lastIndex) {
            val current = challenges[i]
            val next = challenges[i + 1]
            assertTrue(
                "Challenge order must increase strictly: ${current.id} -> ${next.id}",
                current.difficultyOrder < next.difficultyOrder,
            )
            assertTrue(
                "Challenge difficulty tier must not regress: ${current.id} -> ${next.id}",
                current.tier.orderRank <= next.tier.orderRank,
            )
            assertTrue(
                "Harder challenges must grant higher Sparks rewards: ${current.id} (${current.rewardSparks}) vs ${next.id} (${next.rewardSparks})",
                current.rewardSparks < next.rewardSparks,
            )
        }
    }

    @Test
    fun arenaEngine_gameResultTracksDifficultyAndBoostersCollected() {
        val engine = ArenaEngine()
        engine.startNewGame(
            playerSkin = SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = false,
            difficulty = BotDifficulty.HARD,
        )
        val player = engine.playerSnake!!

        engine.spawnBoosterPickup(ArenaBoosterType.MAGNET, player.headX, player.headY - 6f)
        engine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, player.headX, player.headY - 12f)
        engine.step(0.03f)
        engine.step(0.03f)

        // Drive into top boundary to end the round
        player.headY = 2f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        val outcome = engine.step(0.03f)

        assertTrue(outcome is EngineStepOutcome.Ended)
        val result = (outcome as EngineStepOutcome.Ended).result
        assertEquals(BotDifficulty.HARD, result.difficulty)
        assertEquals(2, result.boostersCollected)
    }

    @Test
    fun gameViewModel_challengesCompleteViaMatchesAndClaimOnceForSparks() {
        val viewModel = GameViewModel(persistenceManager = null)
        val startingSparks = viewModel.uiState.value.progress.sparksBalance

        // Attempting to claim an incomplete challenge must do nothing
        viewModel.claimChallengeReward("ch_boosters_3")
        assertEquals(startingSparks, viewModel.uiState.value.progress.sparksBalance)
        assertEquals(0, com.example.game.model.ChallengeCatalog.claimableCount(viewModel.uiState.value.progress))

        // Collect 3 boosters in a match and finish the round
        viewModel.startGame(BotDifficulty.EASY)
        val player = viewModel.engine.playerSnake!!
        repeat(3) { idx ->
            viewModel.engine.spawnBoosterPickup(
                ArenaBoosterType.MAGNET,
                player.headX,
                player.headY - 6f - idx * 4f,
            )
            viewModel.stepSimulation(0.03f)
        }
        player.headY = 2f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        viewModel.stepSimulation(0.03f)

        val postMatchState = viewModel.uiState.value
        assertEquals(3, postMatchState.progress.totalBoostersCollected)
        val boosterChallenge = com.example.game.model.ChallengeCatalog.findById("ch_boosters_3")!!
        assertTrue(
            com.example.game.model.ChallengeCatalog.evaluateOne(boosterChallenge, postMatchState.progress).isClaimable,
        )

        val sparksBeforeClaim = postMatchState.progress.sparksBalance
        viewModel.claimChallengeReward("ch_boosters_3")
        assertEquals(sparksBeforeClaim + boosterChallenge.rewardSparks, viewModel.uiState.value.progress.sparksBalance)
        assertTrue("ch_boosters_3" in viewModel.uiState.value.progress.claimedChallengeIds)

        // Second claim must be ignored (one-time reward)
        viewModel.claimChallengeReward("ch_boosters_3")
        assertEquals(sparksBeforeClaim + boosterChallenge.rewardSparks, viewModel.uiState.value.progress.sparksBalance)

        // Claimed Sparks can be spent in the Store immediately
        viewModel.purchaseOrEquipSkin(SnakeSkins.SOLAR_GOLD)
        assertTrue(SnakeSkins.SOLAR_GOLD.id in viewModel.uiState.value.progress.unlockedSkinIds)
    }

    @Test
    fun arenaEngine_tracksCreativeChallengeTelemetryLootBoostComboAndTypes() {
        val engine = ArenaEngine()
        engine.startNewGame(
            playerSkin = SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = false,
            difficulty = BotDifficulty.MEDIUM,
        )
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f

        // 1. Collect all 3 distinct booster types (MAGNET, SCORE_2X, FREE_TURBO)
        engine.spawnBoosterPickup(ArenaBoosterType.MAGNET, player.headX, player.headY - 4f)
        engine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, player.headX, player.headY - 8f)
        engine.spawnBoosterPickup(ArenaBoosterType.FREE_TURBO, player.headX, player.headY - 12f)
        repeat(4) { engine.step(0.03f) }

        // 2. Eat a loot drop orb directly ahead
        val mutableOrbs = engine.foodOrbs as MutableList<FoodOrb>
        mutableOrbs.add(
            FoodOrb(
                id = 9950,
                x = player.headX,
                y = player.headY - 6f,
                radius = 12f,
                points = 45,
                growthValue = 1.0f,
                colorIndex = 0,
                pulsePhase = 0f,
                isLootDrop = true,
            ),
        )
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)
        engine.step(0.03f)

        // 3. Hold boost for > 1.0s while moving straight North near center, then eliminate two bots within 12s
        engine.setPlayerBoostHeld(true)
        engine.playerController.updateJoystickVector(0f, -1f)
        repeat(40) { engine.step(0.03f) }

        fun spawnSacrificeBot(id: String) {
            val targetSeg = player.segments[6]
            val segs = MutableList(16) { idx -> Vec2(targetSeg.x - 10f - idx * 13.5f, targetSeg.y) }
            val bot = SnakeEntity(
                id = id,
                displayName = id,
                isPlayer = false,
                skin = SnakeSkins.SOLAR_GOLD,
                headX = targetSeg.x - 10f,
                headY = targetSeg.y,
                angleRadians = 0f,
                currentSpeed = ArenaConfig.BASE_SPEED,
                targetLength = 16f,
                score = 100,
                foodEatenCount = 0,
                spawnProtectionSec = 0f,
                segments = segs,
            )
            engine.registerSnake(
                bot,
                object : SnakeController {
                    override fun sampleInput(
                        snake: SnakeEntity,
                        world: com.example.game.engine.ArenaWorldView,
                        dtSeconds: Float,
                    ): ControlInput = ControlInput(1f, 0f, false)
                },
            )
        }

        spawnSacrificeBot("combo_bot_1")
        repeat(3) { engine.step(0.03f) }
        spawnSacrificeBot("combo_bot_2")
        repeat(3) { engine.step(0.03f) }

        // End round on right wall
        player.headX = ArenaConfig.ARENA_WIDTH - 2f
        player.angleRadians = 0f
        val outcome = engine.step(0.03f)
        assertTrue(outcome is EngineStepOutcome.Ended)
        val result = (outcome as EngineStepOutcome.Ended).result

        assertEquals(3, result.collectedBoosterTypeNames.size)
        assertTrue(result.lootOrbsEaten >= 1)
        assertTrue(result.boostSecondsUsed >= 1)
        assertTrue("Expected >= 2 boost eliminations, got ${result.boostEliminationsCount}", result.boostEliminationsCount >= 2)
        assertEquals(1, result.doubleKillCombosCount)

        // Verify allModesThirtySecCount and all-achievements challenge tracking
        val partialModes = PlayerProgress(bestSurvivalEasySec = 30, bestSurvivalMediumSec = 35, bestSurvivalHardSec = 29)
        assertEquals(2, partialModes.allModesThirtySecCount)
        val allModes = partialModes.copy(bestSurvivalHardSec = 30)
        assertEquals(3, allModes.allModesThirtySecCount)

        val allAchChallenge = com.example.game.model.ChallengeCatalog.findById("ch_all_achievements")!!
        val threeOfFourAch = PlayerProgress(
            totalEliminations = 5,
            bestScore = 1500,
            totalMatches = 5,
        )
        assertEquals(3, threeOfFourAch.unlockedAchievementsCount)
        assertFalse(com.example.game.model.ChallengeCatalog.evaluateOne(allAchChallenge, threeOfFourAch).isClaimable)

        val fourOfFourAch = threeOfFourAch.copy(
            unlockedSkinIds = setOf(
                SnakeSkins.CYBER_CYAN.id,
                SnakeSkins.PLASMA_MAGENTA.id,
                SnakeSkins.SOLAR_GOLD.id,
            ),
            unlockedTrailIds = setOf(TrailStyle.CLASSIC_GLOW.id, TrailStyle.PLASMA_SPARKS.id),
            unlockedEyeIds = setOf(EyeStyle.CYBER_ROUND.id, EyeStyle.PREDATOR_SLIT.id),
        )
        assertEquals(4, fourOfFourAch.unlockedAchievementsCount)
        val achStatus = com.example.game.model.ChallengeCatalog.evaluateOne(allAchChallenge, fourOfFourAch)
        assertTrue(achStatus.isCompleted)
        assertTrue(achStatus.isClaimable)
        assertEquals(420, achStatus.definition.rewardSparks)
    }

    @Test
    fun difficultyTuning_scalesBotCountsTierSizesFoodAndRespawnDelays() {
        val engine = ArenaEngine()

        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = true, difficulty = BotDifficulty.EASY)
        val easyBots = engine.snakes.filter { !it.isPlayer }
        assertEquals(14, easyBots.size)
        assertEquals(900, engine.foodOrbs.size)
        assertTrue(easyBots.take(1).all { it.segments.size in 115..148 })
        assertTrue(easyBots.drop(1).take(3).all { it.segments.size in 58..96 })
        assertTrue(easyBots.drop(4).take(4).all { it.segments.size in 28..52 })
        assertTrue(easyBots.drop(8).all { it.segments.size in 12..25 })

        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = true, difficulty = BotDifficulty.MEDIUM)
        val mediumBots = engine.snakes.filter { !it.isPlayer }
        assertEquals(17, mediumBots.size)
        assertEquals(750, engine.foodOrbs.size)
        assertTrue(mediumBots.take(2).all { it.segments.size in 145..195 })
        assertTrue(mediumBots.drop(2).take(4).all { it.segments.size in 65..120 })
        assertTrue(mediumBots.drop(11).all { it.segments.size in 12..26 })

        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = true, difficulty = BotDifficulty.HARD)
        val hardBots = engine.snakes.filter { !it.isPlayer }
        assertEquals(20, hardBots.size)
        assertEquals(750, engine.foodOrbs.size)
        assertTrue(hardBots.take(2).all { it.segments.size in 165..230 })
        assertTrue(hardBots.drop(2).take(5).all { it.segments.size in 78..138 })
        assertTrue(hardBots.drop(13).all { it.segments.size in 12..28 })
    }

    @Test
    fun easyHunter_prioritizesEquidistantRivalBotOverPlayer() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val segCount = 20
        val hunter = SnakeEntity(
            id = "easy_hunter",
            displayName = "HUNTER-E",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 3000f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = segCount.toFloat(),
            score = 200,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(segCount) { idx -> Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3500f) },
        )

        // Equidistant targets (~380u): rival bot South (y = 3880), player East (x = 3380).
        // With EASY playerPriorityWeight = 1.20f, player effective dist is 456 > 380 -> targets rival bot.
        val rivalBot = SnakeEntity(
            id = "bot_rival_south",
            displayName = "RIVAL-S",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 3000f,
            headY = 3880f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 150,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx -> Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3880f) },
        )
        val player = SnakeEntity(
            id = "local_player",
            displayName = "أنت",
            isPlayer = true,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3380f,
            headY = 3500f,
            angleRadians = (-kotlin.math.PI / 2.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 150,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx -> Vec2(3380f, 3500f + idx * ArenaConfig.SEGMENT_SPACING) },
        )

        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(hunter, rivalBot, player)
            override val spatialGrid = grid
        }
        grid.rebuildFoodGrid(world.foodOrbs)
        grid.rebuildSnakeGrid(world.snakes)

        val controller = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 1,
            difficulty = BotDifficulty.EASY,
            random = kotlin.random.Random(3),
        )
        val input = controller.sampleInput(hunter, world, 0.016f)

        assertTrue(
            "EASY hunter (playerPriorityWeight=${BotDifficulty.EASY.playerPriorityWeight}) should prefer South rival bot over equidistant East player (vectorY=${input.vectorY})",
            input.vectorY > 0.5f,
        )
    }

    @Test
    fun playerInitialLengthAndBoostRunway_startsAt20AndLastsOverTwoSeconds() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!

        assertEquals(20, player.segments.size)
        assertEquals(10, ArenaConfig.MIN_BOOST_SEGMENT_COUNT)

        engine.setPlayerBoostHeld(true)
        // Step 2.0s while weaving safely away from walls; boost must stay active throughout
        repeat(40) { idx ->
            val vx = if ((idx / 10) % 2 == 0) 0.7f else -0.7f
            engine.playerController.updateJoystickVector(vx, -0.7f)
            engine.step(0.05f)
            if (idx < 39) {
                assertTrue("Player should still have boost runway before 2.0s (idx=$idx, len=${player.targetLength})", player.isBoosting)
            }
        }
        assertTrue(player.targetLength >= 10f)
    }

    @Test
    fun boosterDurations_extendedByTwoSeconds() {
        assertEquals(11.0f, ArenaBoosterType.MAGNET.durationSec, 0.001f)
        assertEquals(12.0f, ArenaBoosterType.SCORE_2X.durationSec, 0.001f)
        assertEquals(9.0f, ArenaBoosterType.FREE_TURBO.durationSec, 0.001f)
        assertEquals(4.0f, ArenaBoosterType.PHASE_SHIFT.durationSec, 0.001f)
        assertEquals(4, ArenaBoosterType.entries.size)
    }

    @Test
    fun arenaEngine_emitsThrottledFoodLootAndBoostBlockedSoundCues() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        val mutableOrbs = engine.foodOrbs as MutableList<FoodOrb>
        mutableOrbs.clear()

        // Two normal food orbs placed right ahead so both are eaten inside 0.03s -> throttled to 1 FOOD_EAT
        mutableOrbs.add(FoodOrb(id = 8801, x = player.headX, y = player.headY - 6f, radius = 10f, points = 12, growthValue = 0.5f, colorIndex = 0, pulsePhase = 0f))
        mutableOrbs.add(FoodOrb(id = 8802, x = player.headX, y = player.headY - 8f, radius = 10f, points = 12, growthValue = 0.5f, colorIndex = 1, pulsePhase = 0f))
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)

        val cues = mutableListOf<SoundCue>()
        engine.step(0.03f)
        engine.drainSoundCues(cues)
        assertEquals(1, cues.count { it == SoundCue.FOOD_EAT })
        cues.clear()

        // Advance beyond the 75ms food throttle window and eat a loot orb -> emits LOOT_EAT
        repeat(3) { engine.step(0.03f) }
        mutableOrbs.add(
            FoodOrb(
                id = 8803,
                x = player.headX,
                y = player.headY - 6f,
                radius = 12f,
                points = 45,
                growthValue = 1.0f,
                colorIndex = 2,
                pulsePhase = 0f,
                isLootDrop = true,
            ),
        )
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)
        engine.step(0.03f)
        engine.drainSoundCues(cues)
        assertTrue(SoundCue.LOOT_EAT in cues)
        cues.clear()

        // Request boost at minimum length without FREE_TURBO -> emits BOOST_BLOCKED
        player.targetLength = ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat()
        engine.setPlayerBoostHeld(true)
        engine.drainSoundCues(cues)
        assertTrue(SoundCue.BOOST_BLOCKED in cues)
    }

    @Test
    fun musicAndUiAudio_tracksSceneTransitionsDuckingTrackSelectionAndUiCues() {
        val playedCues = mutableListOf<SoundCue>()
        val enabledStates = mutableListOf<Boolean>()
        val selectedTracks = mutableListOf<MusicTrack>()
        val scenes = mutableListOf<AudioScene>()
        val ducks = mutableListOf<Long>()

        val fakeMusicController = object : BackgroundMusicController {
            override fun setMusicEnabled(enabled: Boolean) {
                enabledStates.add(enabled)
            }

            override fun selectTrack(track: MusicTrack) {
                selectedTracks.add(track)
            }

            override fun setScene(scene: AudioScene) {
                scenes.add(scene)
            }

            override fun triggerDuck(durationMs: Long) {
                ducks.add(durationMs)
            }
        }

        val viewModel = GameViewModel(
            persistenceManager = null,
            soundPlayer = SoundPlayer { cue -> playedCues.add(cue) },
            musicController = fakeMusicController,
        )

        // Toggle music off, then select a track (auto-enables music + plays UI_TAP)
        viewModel.toggleMusicEnabled()
        assertFalse(viewModel.uiState.value.progress.isMusicEnabled)
        assertEquals(listOf(false), enabledStates)

        viewModel.selectMusicTrack(MusicTrack.VOID_HORIZON)
        assertTrue(viewModel.uiState.value.progress.isMusicEnabled)
        assertEquals(MusicTrack.VOID_HORIZON, viewModel.uiState.value.progress.selectedMusicTrack)
        assertEquals(listOf(MusicTrack.VOID_HORIZON), selectedTracks)
        assertEquals(listOf(false, true), enabledStates)
        assertTrue(SoundCue.UI_TAP in playedCues)
        playedCues.clear()

        // Purchasing an affordable skin emits STORE_PURCHASE
        viewModel.purchaseOrEquipSkin(SnakeSkins.PLASMA_MAGENTA)
        assertTrue(SoundCue.STORE_PURCHASE in playedCues)
        playedCues.clear()

        // Start game -> ARENA scene; collect booster -> triggers duck; die -> GAME_OVER scene; return -> HUB scene
        viewModel.startGame(BotDifficulty.EASY)
        assertEquals(AudioScene.ARENA, scenes.last())

        val player = viewModel.engine.playerSnake!!
        repeat(3) { idx ->
            viewModel.engine.spawnBoosterPickup(
                ArenaBoosterType.MAGNET,
                player.headX,
                player.headY - 6f - idx * 4f,
            )
            viewModel.stepSimulation(0.03f)
        }
        assertTrue(ducks.isNotEmpty())

        player.headY = 2f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        viewModel.stepSimulation(0.03f)
        assertEquals(AudioScene.GAME_OVER, scenes.last())
        assertTrue(650L in ducks)

        viewModel.returnToLobby()
        assertEquals(AudioScene.HUB, scenes.last())

        // Claiming completed ch_boosters_3 emits CHALLENGE_CLAIM + triggers duck
        ducks.clear()
        viewModel.claimChallengeReward("ch_boosters_3")
        assertTrue(SoundCue.CHALLENGE_CLAIM in playedCues)
        assertTrue(420L in ducks)
    }

    @Test
    fun audioSettingsManager_managesIndependentCategoryVolumesMutesAndViewModelSync() {
        // 1. Verify SoundCue -> AudioCategory mapping
        assertEquals(AudioCategory.UI_CLICKS, SoundCue.UI_TAP.audioCategory())
        assertEquals(AudioCategory.UI_CLICKS, SoundCue.STORE_PURCHASE.audioCategory())
        assertEquals(AudioCategory.UI_CLICKS, SoundCue.CHALLENGE_CLAIM.audioCategory())
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.FOOD_EAT.audioCategory())
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.BOOST_IGNITION.audioCategory())
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.ELIMINATION.audioCategory())
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.GAME_OVER.audioCategory())

        var latestUiVol = -1f
        var latestGameVol = -1f
        var latestMusicVol = -1f
        val sink = object : AudioVolumeSink {
            override fun applyCategoryVolumes(
                uiClicksVolume: Float,
                gameEventsVolume: Float,
                backgroundMusicVolume: Float,
            ) {
                latestUiVol = uiClicksVolume
                latestGameVol = gameEventsVolume
                latestMusicVol = backgroundMusicVolume
            }

            override fun setMuted(muted: Boolean) = Unit
            override fun setMusicEnabled(enabled: Boolean) = Unit
            override fun selectTrack(track: MusicTrack) = Unit
        }

        // 2. Standalone AudioSettingsManager clamps & updates categories independently
        val manager = AudioSettingsManager(volumeSink = sink)
        manager.setVolume(AudioCategory.UI_CLICKS, 0.25f, persist = false)
        manager.setVolume(AudioCategory.GAME_EVENTS, 0.72f, persist = false)
        manager.setVolume(AudioCategory.BACKGROUND_MUSIC, 0.40f, persist = false)

        assertEquals(0.25f, latestUiVol, 0.001f)
        assertEquals(0.72f, latestGameVol, 0.001f)
        assertEquals(0.40f, latestMusicVol, 0.001f)
        assertEquals(0.25f, manager.effectiveVolumeForCue(SoundCue.UI_TAP), 0.001f)
        assertEquals(0.72f, manager.effectiveVolumeForCue(SoundCue.ELIMINATION), 0.001f)
        assertEquals(0.40f, manager.effectiveBackgroundMusicVolume(), 0.001f)

        // Muting SFX zeros UI & Game effective volumes while keeping music active
        manager.setSoundMuted(true, persist = false)
        assertEquals(0f, manager.effectiveVolumeForCue(SoundCue.UI_TAP), 0.001f)
        assertEquals(0f, manager.effectiveVolumeForCue(SoundCue.ELIMINATION), 0.001f)
        assertEquals(0.40f, manager.effectiveBackgroundMusicVolume(), 0.001f)

        // Disabling music zeros music effective volume while keeping raw slider value
        manager.setMusicEnabled(false, persist = false)
        assertEquals(0f, manager.effectiveBackgroundMusicVolume(), 0.001f)
        assertEquals(0.40f, manager.settings.value.backgroundMusicVolume, 0.001f)

        // 3. ViewModel integration syncs UI state, AudioVolumeSink, and category cue suppression
        val playedCues = mutableListOf<SoundCue>()
        val viewModel = GameViewModel(
            persistenceManager = null,
            soundPlayer = SoundPlayer { cue -> playedCues.add(cue) },
            audioVolumeSink = sink,
        )
        viewModel.setAudioCategoryVolume(AudioCategory.UI_CLICKS, 0f)
        viewModel.setAudioCategoryVolume(AudioCategory.GAME_EVENTS, 0.65f)
        viewModel.setAudioCategoryVolume(AudioCategory.BACKGROUND_MUSIC, 0.55f)

        assertEquals(0f, viewModel.uiState.value.progress.uiClicksVolume, 0.001f)
        assertEquals(0.65f, viewModel.uiState.value.progress.gameEventsVolume, 0.001f)
        assertEquals(0.55f, viewModel.uiState.value.progress.backgroundMusicVolume, 0.001f)
        assertEquals(0f, latestUiVol, 0.001f)
        assertEquals(0.65f, latestGameVol, 0.001f)
        assertEquals(0.55f, latestMusicVol, 0.001f)

        // UI_TAP is suppressed when UI_CLICKS == 0f, while GAME_EVENTS cues still fire
        viewModel.openSettingsOverlay()
        assertFalse(SoundCue.UI_TAP in playedCues)

        viewModel.startGame(BotDifficulty.EASY)
        viewModel.onSecondFingerBoostHeldChanged(true)
        assertTrue(SoundCue.BOOST_IGNITION in playedCues)

        // Resetting restores all three categories to 1.0f and re-enables UI_TAP
        playedCues.clear()
        viewModel.resetAudioCategoryVolumes()
        assertEquals(1.0f, viewModel.uiState.value.progress.uiClicksVolume, 0.001f)
        assertEquals(1.0f, viewModel.uiState.value.progress.gameEventsVolume, 0.001f)
        assertEquals(1.0f, viewModel.uiState.value.progress.backgroundMusicVolume, 0.001f)
        assertTrue(SoundCue.UI_TAP in playedCues)

        // Committing category sliders emits appropriate audition cues
        playedCues.clear()
        viewModel.commitAudioCategoryVolume(AudioCategory.UI_CLICKS)
        assertEquals(listOf(SoundCue.UI_TAP), playedCues)

        playedCues.clear()
        viewModel.commitAudioCategoryVolume(AudioCategory.GAME_EVENTS)
        assertEquals(listOf(SoundCue.FOOD_EAT), playedCues)

        playedCues.clear()
        viewModel.commitAudioCategoryVolume(AudioCategory.BACKGROUND_MUSIC)
        assertTrue(playedCues.isEmpty())
    }

    @Test
    fun musicPlaylistSystem_assignsHubAndArenaCrossfadeTracksCuratesQueueAndDucksOnEvents() {
        val scenePairs = mutableListOf<Pair<MusicTrack, MusicTrack>>()
        val playlists = mutableListOf<Pair<List<MusicTrack>, Boolean>>()
        val scenes = mutableListOf<AudioScene>()
        val ducks = mutableListOf<Long>()

        val controller = object : BackgroundMusicController {
            override fun setMusicEnabled(enabled: Boolean) = Unit
            override fun selectTrack(track: MusicTrack) = Unit
            override fun setScene(scene: AudioScene) {
                scenes.add(scene)
            }

            override fun triggerDuck(durationMs: Long) {
                ducks.add(durationMs)
            }

            override fun setSceneTracks(hubTrack: MusicTrack, arenaTrack: MusicTrack) {
                scenePairs.add(hubTrack to arenaTrack)
            }

            override fun setPlaylist(tracks: List<MusicTrack>, autoAdvance: Boolean) {
                playlists.add(tracks to autoAdvance)
            }
        }

        val viewModel = GameViewModel(
            persistenceManager = null,
            musicController = controller,
        )

        // Default scene tracks differ so Hub -> Arena triggers crossfade
        assertEquals(MusicTrack.NEON_PULSE to MusicTrack.HYPERDRIVE_GRID, scenePairs.last())
        assertEquals(4, playlists.last().first.size)
        assertTrue(playlists.last().second)

        // Customize Hub and Arena tracks separately
        viewModel.selectHubMusicTrack(MusicTrack.CYBER_DRIFT)
        viewModel.selectArenaMusicTrack(MusicTrack.VOID_HORIZON)
        assertEquals(MusicTrack.CYBER_DRIFT, viewModel.uiState.value.progress.hubMusicTrack)
        assertEquals(MusicTrack.VOID_HORIZON, viewModel.uiState.value.progress.arenaMusicTrack)
        assertEquals(MusicTrack.CYBER_DRIFT to MusicTrack.VOID_HORIZON, scenePairs.last())

        // Curate playlist down to 2 tracks, ensure at least 1 remains
        viewModel.toggleTrackInPlaylist(MusicTrack.NEON_PULSE)
        viewModel.toggleTrackInPlaylist(MusicTrack.HYPERDRIVE_GRID)
        assertEquals(listOf(MusicTrack.CYBER_DRIFT, MusicTrack.VOID_HORIZON), viewModel.uiState.value.progress.activePlaylistTracks)
        viewModel.toggleTrackInPlaylist(MusicTrack.CYBER_DRIFT)
        assertEquals(1, viewModel.uiState.value.progress.playlistTrackIds.size)
        viewModel.toggleTrackInPlaylist(MusicTrack.VOID_HORIZON) // cannot remove last remaining track
        assertEquals(1, viewModel.uiState.value.progress.playlistTrackIds.size)

        // Re-add CYBER_DRIFT, toggle auto-advance off, and skip Arena track in playlist order
        viewModel.toggleTrackInPlaylist(MusicTrack.CYBER_DRIFT)
        viewModel.togglePlaylistAutoAdvance()
        assertFalse(viewModel.uiState.value.progress.isPlaylistAutoAdvance)
        viewModel.skipToNextTrackForScene(AudioScene.ARENA)
        assertEquals(MusicTrack.CYBER_DRIFT, viewModel.uiState.value.progress.arenaMusicTrack)

        // Enter Arena -> ARENA scene; boost & game over trigger automatic ducking; return -> HUB scene
        viewModel.startGame(BotDifficulty.EASY)
        assertEquals(AudioScene.ARENA, scenes.last())

        viewModel.onSecondFingerBoostHeldChanged(true)
        assertTrue(260L in ducks)

        val player = viewModel.engine.playerSnake!!
        player.headY = 2f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        viewModel.stepSimulation(0.03f)
        assertEquals(AudioScene.GAME_OVER, scenes.last())
        assertTrue(650L in ducks)

        viewModel.returnToLobby()
        assertEquals(AudioScene.HUB, scenes.last())

        // Verify balanced 30% automatic ducking factor constant
        assertEquals(0.30f, SoundManager.DUCK_FACTOR, 0.0001f)
    }

    @Test
    fun previewSnakePositions_swimsRightToLeftWithHeadToTailWavePropagation() {
        val width = 400f
        val height = 200f
        val phase0 = computePreviewSnakePositions(width, height, wavePhase = 0f)
        val tail = phase0.first()
        val neck = phase0[phase0.lastIndex - 1]
        val head = phase0.last()

        // Tail sits on the right (~82%) and head leads on the left (~20%)
        assertTrue(tail.x > width * 0.75f)
        assertTrue(head.x < width * 0.25f)
        assertTrue(head.x < neck.x)

        // Head angle points toward the left (negative cosine)
        val headAngle = atan2(head.y - neck.y, head.x - neck.x)
        assertTrue(cos(headAngle) < -0.5f)

        // Advancing wavePhase shifts bends from head (idx = 17, t = 1) toward tail (idx = 0, t = 0).
        // Because k = 4.5f and dtIndex = 1/(17), advancing phase by 4.5f / 17 moves head's y to neck!
        val deltaPhase = 4.5f / 17f
        val phaseNext = computePreviewSnakePositions(width, height, wavePhase = deltaPhase)
        assertEquals(phase0[phase0.lastIndex].y, phaseNext[phaseNext.lastIndex - 1].y, 0.01f)
        assertEquals(phase0[8].y, phaseNext[7].y, 0.01f)
    }

    @Test
    fun boostDropAccumulator_isIsolatedPerSnakeWhenMultipleSnakesBoostSimultaneously() {
        val engine = ArenaEngine()
        engine.startNewGame(
            playerSkin = SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = true,
            difficulty = BotDifficulty.HARD,
        )

        val player = engine.playerSnake!!
        val hunter = engine.snakes.first { !it.isPlayer && it.personality == com.example.game.model.BotPersonality.HUNTER }

        // Ensure both snakes have plenty of segments (both targetLength and segments list)
        // and are ~360f apart so hunter triggers intercept boost cleanly.
        player.targetLength = 50f
        player.headX = ArenaConfig.ARENA_WIDTH * 0.5f
        player.headY = ArenaConfig.ARENA_HEIGHT * 0.5f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        player.spawnProtectionSec = 0f

        hunter.targetLength = 50f
        hunter.headX = player.headX - 360f
        hunter.headY = player.headY + 40f
        hunter.angleRadians = 0f
        hunter.spawnProtectionSec = 0f
        hunter.segments.clear()
        hunter.pathHistory.clear()
        for (idx in 0 until 30) {
            hunter.segments.add(Vec2(hunter.headX - idx * ArenaConfig.SEGMENT_SPACING, hunter.headY))
        }
        val totalDist = 34 * ArenaConfig.SEGMENT_SPACING
        val sampleCount = (totalDist / ArenaConfig.PATH_SAMPLE_STEP).toInt().coerceAtLeast(2)
        for (stepIdx in 0..sampleCount) {
            val d = (sampleCount - stepIdx) * ArenaConfig.PATH_SAMPLE_STEP
            hunter.pathHistory.pushNewest(hunter.headX - d, hunter.headY)
        }

        // Move remaining bots far away so only player and hunter boost together cleanly
        engine.snakes.filter { it !== player && it !== hunter }.forEachIndexed { idx, other ->
            other.headX = 600f + idx * 120f
            other.headY = 600f
            other.segments.forEachIndexed { segIdx, seg ->
                seg.x = other.headX - segIdx * ArenaConfig.SEGMENT_SPACING
                seg.y = other.headY
            }
            other.targetLength = ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat()
        }

        // Warm-up tiny step so spatialGrid indexes the repositioned snakes, then reset accumulators
        engine.step(0.001f)
        player.boostDropAccumulatorSec = 0f
        hunter.boostDropAccumulatorSec = 0f

        engine.playerController.setBoostEnabled(true)

        // Step 50ms: both player and hunter boost; each accumulator must advance by ONLY 0.05f (not 0.10f)
        engine.step(0.05f)
        assertTrue("Player should be boosting", player.isBoosting)
        assertTrue("Hunter should be intercept-boosting", hunter.isBoosting)
        assertEquals(0.05f, player.boostDropAccumulatorSec, 0.0005f)
        assertEquals(0.05f, hunter.boostDropAccumulatorSec, 0.0005f)

        // Disable player boost while hunter keeps boosting for another 50ms
        engine.playerController.setBoostEnabled(false)
        engine.step(0.05f)
        assertFalse(player.isBoosting)
        assertEquals(0f, player.boostDropAccumulatorSec, 0.0001f)
        assertTrue(hunter.isBoosting)
        assertEquals(0.10f, hunter.boostDropAccumulatorSec, 0.0005f)

        // Step 80ms in two 40ms ticks (within MAX_DELTA_TIME_SEC): hunter crosses BOOST_PELLET_DROP_INTERVAL_SEC (0.16s)
        val boostDropCountBefore = engine.foodOrbs.count { it.isBoostDrop }
        engine.step(0.04f)
        engine.step(0.04f)
        assertEquals(0f, player.boostDropAccumulatorSec, 0.0001f)
        assertEquals(0.18f - ArenaConfig.BOOST_PELLET_DROP_INTERVAL_SEC, hunter.boostDropAccumulatorSec, 0.001f)
        assertTrue(engine.foodOrbs.count { it.isBoostDrop } > boostDropCountBefore)
    }

    @Test
    fun backgroundAutoPause_freezesSimulationClearsBoostAndAllowsResumeOrExit() {
        val viewModel = GameViewModel(persistenceManager = null)

        // Backgrounding from Lobby must keep Lobby phase intact
        assertEquals(GamePhase.Lobby, viewModel.uiState.value.phase)
        viewModel.setAppForeground(false)
        assertEquals(GamePhase.Lobby, viewModel.uiState.value.phase)
        viewModel.setAppForeground(true)

        // Start game and hold boost + joystick
        viewModel.startGame(BotDifficulty.EASY)
        assertEquals(GamePhase.Playing, viewModel.uiState.value.phase)
        viewModel.onJoystickVectorChanged(1f, 0f)
        viewModel.onSecondFingerBoostHeldChanged(true)
        assertTrue(viewModel.uiState.value.hudSnapshot.isBoostActive)

        val worldTimeBeforePause = viewModel.engine.worldTimeSeconds
        val headXBeforePause = viewModel.engine.playerSnake!!.headX
        val headYBeforePause = viewModel.engine.playerSnake!!.headY

        // Going to background pauses match and clears held boost
        viewModel.setAppForeground(false)
        assertEquals(GamePhase.Paused, viewModel.uiState.value.phase)
        assertFalse(viewModel.uiState.value.hudSnapshot.isBoostActive)

        // Simulation steps are frozen while Paused
        viewModel.stepSimulation(0.05f)
        assertEquals(worldTimeBeforePause, viewModel.engine.worldTimeSeconds, 0.0001f)
        assertEquals(headXBeforePause, viewModel.engine.playerSnake!!.headX, 0.0001f)
        assertEquals(headYBeforePause, viewModel.engine.playerSnake!!.headY, 0.0001f)

        // Resuming restores Playing phase and simulation advances again
        viewModel.setAppForeground(true)
        assertEquals(GamePhase.Paused, viewModel.uiState.value.phase)
        viewModel.resumeGame()
        assertEquals(GamePhase.Playing, viewModel.uiState.value.phase)
        viewModel.stepSimulation(0.05f)
        assertTrue(viewModel.engine.worldTimeSeconds > worldTimeBeforePause)

        // Pausing and exiting returns cleanly to Lobby
        viewModel.pauseGame()
        assertEquals(GamePhase.Paused, viewModel.uiState.value.phase)
        viewModel.returnToLobby()
        assertEquals(GamePhase.Lobby, viewModel.uiState.value.phase)
    }

    @Test
    fun selectSceneTracks_preservesUserCuratedPlaylistExclusions() {
        val viewModel = GameViewModel(persistenceManager = null)

        // Remove HYPERDRIVE_GRID and VOID_HORIZON from playlist
        viewModel.toggleTrackInPlaylist(MusicTrack.HYPERDRIVE_GRID)
        viewModel.toggleTrackInPlaylist(MusicTrack.VOID_HORIZON)
        val curatedBefore = viewModel.uiState.value.progress.playlistTrackIds
        assertFalse(MusicTrack.HYPERDRIVE_GRID.id in curatedBefore)
        assertFalse(MusicTrack.VOID_HORIZON.id in curatedBefore)

        // Selecting excluded tracks for Hub or Arena must NOT re-add them to playlistTrackIds
        viewModel.selectHubMusicTrack(MusicTrack.HYPERDRIVE_GRID)
        assertEquals(MusicTrack.HYPERDRIVE_GRID, viewModel.uiState.value.progress.hubMusicTrack)
        assertEquals(curatedBefore, viewModel.uiState.value.progress.playlistTrackIds)

        viewModel.selectArenaMusicTrack(MusicTrack.VOID_HORIZON)
        assertEquals(MusicTrack.VOID_HORIZON, viewModel.uiState.value.progress.arenaMusicTrack)
        assertEquals(curatedBefore, viewModel.uiState.value.progress.playlistTrackIds)
    }

    @Test
    fun viewportCulling_excludesCirclesOutsideViewMarginAndKeepsBoundaryCircles() {
        val left = 100f
        val right = 500f
        val top = 200f
        val bottom = 600f
        val pad = 40f

        assertTrue(isCircleInView(300f, 400f, pad, left, right, top, bottom))
        assertTrue(isCircleInView(65f, 400f, pad, left, right, top, bottom))
        assertFalse(isCircleInView(59f, 400f, pad, left, right, top, bottom))
        assertFalse(isCircleInView(541f, 400f, pad, left, right, top, bottom))
        assertFalse(isCircleInView(300f, 159f, pad, left, right, top, bottom))
        assertFalse(isCircleInView(300f, 641f, pad, left, right, top, bottom))
    }

    @Test
    fun spatialGrid_rebuildDeduplicatesCellReentryAndRefreshesStamps() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val cell0X = 100f
        val cell1X = grid.cellSize + 100f
        val y = 100f
        // Loop back from cell (0,0) -> (1,0) -> (0,0)
        val snake = SnakeEntity(
            id = "loop_snake",
            displayName = "LOOP",
            isPlayer = false,
            skin = SnakeSkins.CYBER_CYAN,
            headX = cell0X,
            headY = y,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 6f,
            score = 0,
            foodEatenCount = 0,
            segments = mutableListOf(
                Vec2(cell0X, y),
                Vec2(cell1X, y),
                Vec2(cell0X + 20f, y),
            ),
        )

        grid.rebuildSnakeGrid(listOf(snake))
        assertEquals(1, grid.snakeBucketAt(0, 0).size)
        assertEquals(1, grid.snakeBucketAt(0, 1).size)

        // Rebuild again and ensure cell stamps refresh cleanly on subsequent frames
        grid.rebuildSnakeGrid(listOf(snake))
        assertEquals(1, grid.snakeBucketAt(0, 0).size)
        assertEquals(1, grid.snakeBucketAt(0, 1).size)
    }

    @Test
    fun botAiController_reusesCachedInputInstanceWhenBoostUnchanged() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val bot = SnakeEntity(
            id = "cached_bot",
            displayName = "CACHE",
            isPlayer = false,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3500f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 100,
            foodEatenCount = 0,
            segments = MutableList(12) { idx -> Vec2(3500f - idx * ArenaConfig.SEGMENT_SPACING, 3500f) },
        )
        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(bot)
            override val spatialGrid = grid
        }
        grid.rebuildSnakeGrid(world.snakes)

        // EASY difficulty evaluates every 4 frames; slot 0 reevaluates on frame 4, skips frames 1..3 & 5..7
        val controller = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            difficulty = BotDifficulty.EASY,
            botSlot = 3, // initial frameCounter=3 -> first call increments to 4 (evaluates)
            random = kotlin.random.Random(7),
        )
        val evaluated = controller.sampleInput(bot, world, 0.016f)
        val skipped1 = controller.sampleInput(bot, world, 0.016f)
        val skipped2 = controller.sampleInput(bot, world, 0.016f)

        assertTrue("Non-reevaluated frame should reuse exact ControlInput instance", skipped1 === evaluated)
        assertTrue("Subsequent non-reevaluated frame should reuse exact ControlInput instance", skipped2 === evaluated)
    }

    @Test
    fun parallaxStarfield_wrapsSmoothlyWithinViewportMarginAndScalesWithDepth() {
        val viewSpan = 1080f
        val margin = 60f

        val farAt0 = com.example.ui.components.wrapParallaxCoord(0.5f, cameraWorld = 0f, parallaxFactor = 0.16f, viewSpan = viewSpan, margin = margin)
        val farAt100 = com.example.ui.components.wrapParallaxCoord(0.5f, cameraWorld = 100f, parallaxFactor = 0.16f, viewSpan = viewSpan, margin = margin)
        val midAt100 = com.example.ui.components.wrapParallaxCoord(0.5f, cameraWorld = 100f, parallaxFactor = 0.34f, viewSpan = viewSpan, margin = margin)

        // Mid depth layer scrolls faster than far depth layer for the same camera delta
        assertTrue((farAt0 - farAt100) in 15.9f..16.1f)
        assertTrue((farAt0 - midAt100) in 33.9f..34.1f)

        // Coordinates always wrap cleanly inside [-margin, viewSpan + margin) even for large/negative camera positions
        val wrappedLarge = com.example.ui.components.wrapParallaxCoord(0.25f, cameraWorld = 6950f, parallaxFactor = 0.34f, viewSpan = viewSpan, margin = margin)
        val wrappedNeg = com.example.ui.components.wrapParallaxCoord(0.25f, cameraWorld = -420f, parallaxFactor = 0.16f, viewSpan = viewSpan, margin = margin)
        assertTrue(wrappedLarge >= -margin && wrappedLarge < viewSpan + margin)
        assertTrue(wrappedNeg >= -margin && wrappedNeg < viewSpan + margin)
    }

    @Test
    fun boostSpeedLineState_rampsUpAndFadesSmoothlyWithoutSnap() {
        val state = com.example.ui.components.BoostSpeedLineState()
        assertEquals(0f, state.intensity, 0.0001f)

        // Ramps up smoothly over time while boosting
        val step1 = state.step(isBoosting = true, worldTimeSec = 1.00f)
        val step2 = state.step(isBoosting = true, worldTimeSec = 1.04f)
        assertTrue(step1 > 0f && step1 < 1f)
        assertTrue(step2 > step1)

        // Reaches full intensity cleanly
        var t = 1.04f
        repeat(10) {
            t += 0.04f
            state.step(isBoosting = true, worldTimeSec = t)
        }
        assertEquals(1f, state.intensity, 0.0001f)

        // Freezes cleanly when world time is paused
        val frozen = state.step(isBoosting = false, worldTimeSec = t)
        assertEquals(1f, frozen, 0.0001f)

        // Fades smoothly back to 0 when boost stops and time advances
        val fade1 = state.step(isBoosting = false, worldTimeSec = t + 0.04f)
        assertTrue(fade1 in 0.01f..0.99f)
        repeat(12) {
            t += 0.04f
            state.step(isBoosting = false, worldTimeSec = t)
        }
        assertEquals(0f, state.intensity, 0.0001f)

        // Edge alpha envelope starts & ends soft and stays bounded
        assertEquals(0f, com.example.ui.components.edgeSpeedLineAlpha(0f, 1f, 0.4f), 0.0001f)
        assertTrue(com.example.ui.components.edgeSpeedLineAlpha(0.4f, 1f, 0.4f) > 0.2f)
        assertEquals(0f, com.example.ui.components.edgeSpeedLineAlpha(1f, 1f, 0.4f), 0.0001f)
    }

    @Test
    fun wallProximity_pulsesAtCalmAdaptiveCadenceAndDoesNotDuckMusic() {
        // 1. Category & interval curve checks
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.WALL_PROXIMITY.audioCategory())
        val outerInterval = ArenaEngine.wallPulseIntervalForDistance(ArenaConfig.WALL_WARNING_DISTANCE)
        val midInterval = ArenaEngine.wallPulseIntervalForDistance(ArenaConfig.WALL_WARNING_DISTANCE * 0.5f)
        val innerInterval = ArenaEngine.wallPulseIntervalForDistance(20f)
        assertEquals(ArenaConfig.WALL_PULSE_INTERVAL_MAX_SEC, outerInterval, 0.0001f)
        assertTrue(midInterval < outerInterval && innerInterval < midInterval)
        assertTrue(innerInterval >= ArenaConfig.WALL_PULSE_INTERVAL_MIN_SEC)

        // 2. Engine emits calm spaced pulses only while inside 450u warning distance
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        val cues = mutableListOf<SoundCue>()

        // Safely away from walls -> no WALL_PROXIMITY pulse
        engine.step(0.05f)
        engine.drainSoundCues(cues)
        assertFalse(SoundCue.WALL_PROXIMITY in cues)

        // Enter warning zone near left wall (margin ~14.45 -> dist ~360u < 450u), heading North parallel to wall
        player.headX = 375f
        player.headY = 3500f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        cues.clear()
        engine.step(0.03f)
        engine.drainSoundCues(cues)
        assertEquals(1, cues.count { it == SoundCue.WALL_PROXIMITY })

        // Subsequent short frame (~100ms total) must stay silent due to calm ~0.82s spacing
        cues.clear()
        repeat(3) {
            engine.step(0.03f)
        }
        engine.drainSoundCues(cues)
        assertEquals(0, cues.count { it == SoundCue.WALL_PROXIMITY })

        // Advance past ~0.85s -> emits second spaced pulse
        repeat(30) {
            engine.step(0.03f)
        }
        engine.drainSoundCues(cues)
        assertTrue(cues.count { it == SoundCue.WALL_PROXIMITY } >= 1)

        // Move back safely away from walls -> pulses stop immediately
        player.headX = 2500f
        cues.clear()
        repeat(40) {
            engine.step(0.03f)
        }
        engine.drainSoundCues(cues)
        assertFalse(SoundCue.WALL_PROXIMITY in cues)

        // 3. ViewModel routing plays WALL_PROXIMITY when GAME_EVENTS > 0, respects mute, and never triggers ducking
        val played = mutableListOf<SoundCue>()
        val ducks = mutableListOf<Long>()
        val viewModel = GameViewModel(
            persistenceManager = null,
            soundPlayer = SoundPlayer { cue -> played.add(cue) },
            musicController = object : BackgroundMusicController {
                override fun setMusicEnabled(enabled: Boolean) = Unit
                override fun selectTrack(track: MusicTrack) = Unit
                override fun setScene(scene: AudioScene) = Unit
                override fun triggerDuck(durationMs: Long) {
                    ducks.add(durationMs)
                }
            },
        )
        viewModel.startGame(BotDifficulty.EASY)
        val vmPlayer = viewModel.engine.playerSnake!!
        vmPlayer.headX = 360f
        vmPlayer.headY = 3500f
        vmPlayer.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        played.clear()
        ducks.clear()

        viewModel.stepSimulation(0.03f)
        assertTrue(SoundCue.WALL_PROXIMITY in played)
        assertTrue("WALL_PROXIMITY must NOT trigger music ducking", ducks.isEmpty())

        // Respects GAME_EVENTS category volume = 0f
        viewModel.setAudioCategoryVolume(AudioCategory.GAME_EVENTS, 0f)
        played.clear()
        repeat(35) {
            viewModel.stepSimulation(0.03f)
        }
        assertFalse(SoundCue.WALL_PROXIMITY in played)
    }

    @Test
    fun wallProximityEdgeGlow_scalesCalmlyWithinWarningDistance() {
        assertEquals(0f, com.example.ui.components.wallProximityIntensity(600f), 0.0001f)
        assertEquals(0f, com.example.ui.components.wallProximityIntensity(ArenaConfig.WALL_WARNING_DISTANCE), 0.0001f)

        val mid = com.example.ui.components.wallProximityIntensity(225f)
        val near = com.example.ui.components.wallProximityIntensity(45f)
        val touch = com.example.ui.components.wallProximityIntensity(0f)

        assertTrue(mid > 0.25f && mid < 0.50f)
        assertTrue(near > mid && near < touch)
        assertEquals(1f, touch, 0.0001f)
    }

    @Test
    fun combatRebalance_naturalOrbsLoweredAndLootRaised() {
        val spawner = com.example.game.engine.FoodSpawner(kotlin.random.Random(42))
        val orbs = mutableListOf<FoodOrb>()
        spawner.populateInitialFood(orbs, targetFoodCount = 300)

        val naturalPoints = orbs.map { it.points }.toSet()
        assertEquals(
            setOf(
                ArenaConfig.NATURAL_ORB_SMALL_POINTS,
                ArenaConfig.NATURAL_ORB_MEDIUM_POINTS,
                ArenaConfig.NATURAL_ORB_LARGE_POINTS,
            ),
            naturalPoints,
        )
        assertEquals(5, ArenaConfig.NATURAL_ORB_SMALL_POINTS)
        assertEquals(12, ArenaConfig.NATURAL_ORB_MEDIUM_POINTS)
        assertEquals(25, ArenaConfig.NATURAL_ORB_LARGE_POINTS)

        val boostOrb = spawner.createBoostDropOrb(1000f, 1000f, 0)
        assertEquals(ArenaConfig.BOOST_DROP_ORB_POINTS, boostOrb.points)
        assertTrue(boostOrb.points < ArenaConfig.NATURAL_ORB_SMALL_POINTS)

        val lootOrb = spawner.createLootOrb(1000f, 1000f, 0)
        assertEquals(80, lootOrb.points)
        assertTrue(lootOrb.points > ArenaConfig.NATURAL_ORB_LARGE_POINTS * 3)
    }

    @Test
    fun eliminationRewards_includeVictimShareLeaderBountyAndFullScore2xMultiplier() {
        val engine = ArenaEngine(foodSpawner = com.example.game.engine.FoodSpawner(kotlin.random.Random(101)))
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f
        (engine.foodOrbs as MutableList<FoodOrb>).clear()
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)

        fun spawnStaticHeadingVictim(id: String, name: String, score: Int, isLeader: Boolean, segIndex: Int): SnakeEntity {
            (engine.foodOrbs as MutableList<FoodOrb>).clear()
            engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)
            val targetSeg = player.segments[segIndex]
            val segs = MutableList(16) { idx -> Vec2(targetSeg.x - 10f - idx * 13.5f, targetSeg.y) }
            return SnakeEntity(
                id = id,
                displayName = name,
                isPlayer = false,
                skin = SnakeSkins.SOLAR_GOLD,
                headX = targetSeg.x - 10f,
                headY = targetSeg.y,
                angleRadians = 0f,
                currentSpeed = ArenaConfig.BASE_SPEED,
                targetLength = 16f,
                score = score,
                foodEatenCount = 0,
                spawnProtectionSec = 0f,
                isLeader = isLeader,
                segments = segs,
            ).also { bot ->
                engine.registerSnake(
                    bot,
                    object : SnakeController {
                        override fun sampleInput(
                            snake: SnakeEntity,
                            world: com.example.game.engine.ArenaWorldView,
                            dtSeconds: Float,
                        ): ControlInput = ControlInput(1f, 0f, false)
                    },
                )
            }
        }

        // 1. Standard non-leader kill: 220 + 20% of 500 (=100) = 320
        spawnStaticHeadingVictim("victim_regular", "BOT-REG", score = 500, isLeader = false, segIndex = 4)
        repeat(4) { engine.step(0.03f) }
        assertEquals(320, player.score)
        val regularHud = engine.buildHudSnapshot()
        assertEquals(320, regularHud.latestPlayerKill?.rewardPoints)
        assertEquals(false, regularHud.latestPlayerKill?.isLeaderBounty)

        // 2. Leader (#1) kill without SCORE_2X: (220 * 2) + 20% of 1000 (=200) = 640
        val beforeLeaderKill = player.score
        spawnStaticHeadingVictim("victim_leader", "KING-1", score = 1000, isLeader = true, segIndex = 9)
        repeat(4) { engine.step(0.03f) }
        assertEquals(beforeLeaderKill + 640, player.score)
        val leaderHud = engine.buildHudSnapshot()
        assertEquals(640, leaderHud.latestPlayerKill?.rewardPoints)
        assertEquals(true, leaderHud.latestPlayerKill?.isLeaderBounty)

        // 3. Leader (#1) kill WITH SCORE_2X: ((220 * 2) + 20% of 500 (=100)) * 2 = 1080
        engine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, player.headX, player.headY - 6f)
        engine.step(0.03f)
        assertTrue(engine.hasPlayerBooster(ArenaBoosterType.SCORE_2X))

        val beforeDoubleLeaderKill = player.score
        spawnStaticHeadingVictim("victim_leader_2x", "APEX-1", score = 500, isLeader = true, segIndex = 14)
        repeat(4) { engine.step(0.03f) }
        assertEquals(beforeDoubleLeaderKill + 1080, player.score)
        val doubleLeaderHud = engine.buildHudSnapshot()
        assertEquals(1080, doubleLeaderHud.latestPlayerKill?.rewardPoints)
        assertEquals(true, doubleLeaderHud.latestPlayerKill?.isLeaderBounty)
    }

    @Test
    fun hunterBot_escalatesPriorityWhenPlayerReachesTopThreeOrLeader() {
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val segCount = 20
        val hunter = SnakeEntity(
            id = "hunter_rank_probe",
            displayName = "HUNTER",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 3000f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = segCount.toFloat(),
            score = 200,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(segCount) { idx -> Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3500f) },
        )
        val rivalBot = SnakeEntity(
            id = "bot_rival_south",
            displayName = "RIVAL-S",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 3000f,
            headY = 3880f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 150,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx -> Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3880f) },
        )
        val player = SnakeEntity(
            id = "local_player",
            displayName = "أنت",
            isPlayer = true,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3380f,
            headY = 3500f,
            angleRadians = (-kotlin.math.PI / 2.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 150,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx -> Vec2(3380f, 3500f + idx * ArenaConfig.SEGMENT_SPACING) },
        )

        var simulatedRank = 1
        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(hunter, rivalBot, player)
            override val spatialGrid = grid
            override val playerRank: Int get() = simulatedRank
        }
        grid.rebuildFoodGrid(world.foodOrbs)
        grid.rebuildSnakeGrid(world.snakes)

        // When player is #1 Leader even on EASY, 1.20 * 0.82 = 0.984 < 1.0 so hunter locks onto equidistant East player
        val easyHunter = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 1,
            difficulty = BotDifficulty.EASY,
            random = kotlin.random.Random(3),
        )
        val leaderInput = easyHunter.sampleInput(hunter, world, 0.016f)
        assertTrue(
            "EASY hunter should pivot to #1 Leader East player (vectorX=${leaderInput.vectorX})",
            leaderInput.vectorX > 0.5f,
        )

        // On MEDIUM, Top-3 extends HUNTER sense radius beyond base 900u (960u < 900 * 1.12 = 1008u)
        player.headX = 3960f
        player.headY = 3500f
        player.segments.forEachIndexed { idx, seg ->
            seg.x = 3960f
            seg.y = 3500f + idx * ArenaConfig.SEGMENT_SPACING
        }
        grid.rebuildSnakeGrid(listOf(hunter, player))
        val mediumWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(hunter, player)
            override val spatialGrid = grid
            override val playerRank: Int get() = simulatedRank
        }

        simulatedRank = 6
        val medOutsideTop3 = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 2,
            difficulty = BotDifficulty.MEDIUM,
            random = kotlin.random.Random(7),
        )
        val outsideInput = medOutsideTop3.sampleInput(hunter, mediumWorld, 0.016f)
        assertFalse("Outside Top-3 at 960u should not engage intercept boost", outsideInput.isBoostActive)

        simulatedRank = 2
        val medInsideTop3 = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 2,
            difficulty = BotDifficulty.MEDIUM,
            random = kotlin.random.Random(7),
        )
        val top3Input = medInsideTop3.sampleInput(hunter, mediumWorld, 0.016f)
        assertTrue(
            "Top-3 player at 960u should fall inside extended MEDIUM hunter intercept sense range (vectorX=${top3Input.vectorX})",
            top3Input.vectorX > 0.7f,
        )
    }

    @Test
    fun leaderboardAndCrown_rankBySegmentLengthOverHigherScore() {
        val engine = ArenaEngine(foodSpawner = com.example.game.engine.FoodSpawner(kotlin.random.Random(55)))
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.score = 2500

        val longestBot = SnakeEntity(
            id = "bot_longest",
            displayName = "TITAN",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 1800f,
            headY = 1800f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 42f,
            score = 150,
            foodEatenCount = 0,
            segments = MutableList(42) { idx -> Vec2(1800f - idx * ArenaConfig.SEGMENT_SPACING, 1800f) },
        )
        val midBot = SnakeEntity(
            id = "bot_mid",
            displayName = "VIPER",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 5200f,
            headY = 1800f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 30f,
            score = 800,
            foodEatenCount = 0,
            segments = MutableList(30) { idx -> Vec2(5200f - idx * ArenaConfig.SEGMENT_SPACING, 1800f) },
        )
        val idleController = object : SnakeController {
            override fun sampleInput(
                snake: SnakeEntity,
                world: com.example.game.engine.ArenaWorldView,
                dtSeconds: Float,
            ): ControlInput = ControlInput(1f, 0f, false)
        }
        engine.registerSnake(longestBot, idleController)
        engine.registerSnake(midBot, idleController)

        repeat(6) { engine.step(0.03f) }

        val hud = engine.buildHudSnapshot()
        assertTrue("Longest snake must wear the #1 crown despite lower score", longestBot.isLeader)
        assertFalse(midBot.isLeader)
        assertFalse("Higher-score shorter player must not hold crown", player.isLeader)
        assertEquals(3, engine.playerRank)
        assertEquals(listOf("bot_longest", "bot_mid", ArenaEngine.PLAYER_ID), hud.topThree.map { it.snakeId })
        assertEquals(
            listOf(longestBot.segments.size, midBot.segments.size, player.segments.size),
            hud.topThree.map { it.length },
        )
        assertTrue("Player score must remain preserved for match scoring and Sparks", hud.score >= 2500)
    }

    @Test
    fun leaderCrown_transfersWhenCurrentLeaderDrainsLengthViaBoost() {
        val engine = ArenaEngine(foodSpawner = com.example.game.engine.FoodSpawner(kotlin.random.Random(77)))
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.score = 1200
        player.targetLength = 36f
        val startX = player.headX
        val startY = player.headY
        player.segments.clear()
        repeat(36) { idx ->
            player.segments.add(Vec2(startX, startY + idx * ArenaConfig.SEGMENT_SPACING))
        }
        player.pathHistory.clear()
        val totalPathDist = 40f * ArenaConfig.SEGMENT_SPACING
        val samples = (totalPathDist / ArenaConfig.PATH_SAMPLE_STEP).toInt()
        for (s in 0..samples) {
            val d = (samples - s) * ArenaConfig.PATH_SAMPLE_STEP
            player.pathHistory.pushNewest(startX, startY + d)
        }

        val rivalBot = SnakeEntity(
            id = "bot_rival",
            displayName = "APEX",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = 1800f,
            headY = 5200f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 30f,
            score = 300,
            foodEatenCount = 0,
            segments = MutableList(30) { idx -> Vec2(1800f - idx * ArenaConfig.SEGMENT_SPACING, 5200f) },
        )
        engine.registerSnake(
            rivalBot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )

        // Initially player is longer (36 > 30) and wears the #1 crown
        repeat(6) { engine.step(0.03f) }
        assertTrue(player.isLeader)
        assertFalse(rivalBot.isLeader)
        assertEquals(1, engine.playerRank)

        // Boost drains player's segments below rivalBot's 30 segments
        engine.setPlayerBoostHeld(true)
        repeat(60) {
            if (it % 6 == 0) {
                (engine.foodOrbs as MutableList<FoodOrb>).clear()
                engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)
            }
            engine.step(0.03f)
        }

        assertTrue(
            "Player should shrink below rivalBot length (player=${player.segments.size}, rival=${rivalBot.segments.size})",
            player.segments.size < rivalBot.segments.size,
        )
        val hudAfterDrain = engine.buildHudSnapshot()
        assertFalse("Player must lose #1 crown after boosting shorter than rival", player.isLeader)
        assertTrue("Rival snake must claim #1 crown as longest snake", rivalBot.isLeader)
        assertEquals(2, engine.playerRank)
        assertEquals("bot_rival", hudAfterDrain.topThree.first().snakeId)
        assertTrue(hudAfterDrain.topThree[1].isPlayer)

        // End round on boundary -> GameResult must report the peak length (36) even after boost shrinkage
        player.headX = ArenaConfig.ARENA_WIDTH - 2f
        player.angleRadians = 0f
        val endOutcome = engine.step(0.03f)
        assertTrue(endOutcome is EngineStepOutcome.Ended)
        val result = (endOutcome as EngineStepOutcome.Ended).result
        assertEquals(36, result.peakLength)
        assertEquals(player.score, result.finalScore)
        assertEquals(player.eliminationsCount, result.eliminationsCount)
    }

    @Test
    fun organicSnakeRibbon_keepsUniformBodyWithSmoothTailTaperAndReusesBuffer() {
        // 1. Main body stays strictly uniform (1.0f) while final 6 segments taper smoothly to tip
        for (distFromTail in 6..40) {
            assertEquals(1.0f, com.example.ui.components.computeBodyRadiusMultiplier(distFromTail), 0.0001f)
        }
        val tailFactors = (0..5).map { com.example.ui.components.computeBodyRadiusMultiplier(it) }
        for (i in 0 until tailFactors.lastIndex) {
            assertTrue("Tail taper must increase strictly from tip toward body", tailFactors[i] < tailFactors[i + 1])
        }
        assertTrue("Rounded tail tip should stay within 0.26f..0.30f (got ${tailFactors.first()})", tailFactors.first() in 0.26f..0.30f)
        assertTrue(tailFactors.last() in 0.90f..0.99f)

        // 2. Arena segment loader populates finite unit normals and reuses backing arrays
        val buffer = com.example.ui.components.SnakeRibbonBuffer(initialCapacity = 32)
        val initialBackingArray = buffer.xs
        val segs = List(20) { idx -> Vec2(1000f - idx * 13.5f, 1200f + idx * 1.5f) }
        buffer.loadFromArenaSegments(
            segments = segs,
            startIndex = 0,
            endIndex = segs.lastIndex,
            bodyRadius = 14.5f,
            headX = 1000f,
            headY = 1200f,
        )
        assertEquals(20, buffer.pointCount)
        assertSame("Ribbon backing array should be reused without reallocation", initialBackingArray, buffer.xs)
        assertEquals(14.5f, buffer.radii[0], 0.001f)
        assertEquals(14.5f, buffer.radii[13], 0.001f)
        assertTrue(buffer.radii[19] < buffer.radii[15])
        for (i in 0 until buffer.pointCount) {
            val normLen = hypot(buffer.normX[i], buffer.normY[i])
            assertEquals(1.0f, normLen, 0.01f)
        }

        // 3. Preview wave loader aligns head-to-tail smoothly into the same buffer
        buffer.loadFromPreviewWave(width = 360f, height = 140f, wavePhase = 0.8f, bodyRadius = 13.5f)
        assertEquals(18, buffer.pointCount)
        assertTrue("Head should be near left side of preview while tail trails right", buffer.xs[0] < buffer.xs[17])
        assertEquals(13.5f, buffer.radii[0], 0.001f)
        assertTrue(buffer.radii[17] < buffer.radii[12])
    }

    @Test
    fun storeSkinPreviewAndPalette_keepsDistinctColorsHighWhiteHubContrastAndBoundedWave() {
        // 1. All 8 skins preserve IDs/prices and distinct chromatic identities
        assertEquals(8, SnakeSkins.all.size)
        assertEquals(8, SnakeSkins.all.map { it.primaryColor }.toSet().size)
        assertNotEquals(SnakeSkins.TOXIC_LIME.secondaryColor, SnakeSkins.EMERALD_MATRIX.primaryColor)
        assertNotEquals(SnakeSkins.CYBER_CYAN.glowColor, SnakeSkins.ARCTIC_PRISM.glowColor)

        // 2. Cyber-White Hub adaptive text/border contrast cleanly darkens ultra-bright skins while preserving dark mode
        val limeWhiteHub = SnakeSkins.TOXIC_LIME.primaryColor.forHubText(isWhiteHub = true)
        val goldWhiteHub = SnakeSkins.SOLAR_GOLD.primaryColor.forHubText(isWhiteHub = true)
        assertEquals(SnakeSkins.TOXIC_LIME.primaryColor, SnakeSkins.TOXIC_LIME.primaryColor.forHubText(isWhiteHub = false))
        assertTrue("TOXIC_LIME on white hub must darken for clear legibility (lum=${limeWhiteHub.luminance()})", limeWhiteHub.luminance() < 0.25f)
        assertTrue("SOLAR_GOLD on white hub must darken for clear legibility (lum=${goldWhiteHub.luminance()})", goldWhiteHub.luminance() < 0.25f)

        // 3. Store compact static wave keeps amplitude bounded inside 76.dp card for full glow clearance
        val buffer = com.example.ui.components.SnakeRibbonBuffer(initialCapacity = 32)
        val cardHeightPx = 152f // ~76.dp @ 2x density
        buffer.loadFromPreviewWave(
            width = 300f,
            height = cardHeightPx,
            wavePhase = 0.85f,
            bodyRadius = 19f,
            segmentCount = 16,
            amplitudeFraction = 0.13f,
            headXFraction = 0.23f,
            tailXFraction = 0.85f,
        )
        assertEquals(16, buffer.pointCount)
        assertTrue("Store skin preview head must face left", buffer.xs[0] < buffer.xs[15])
        val maxExcursion = (0 until buffer.pointCount).maxOf { kotlin.math.abs(buffer.ys[it] - cardHeightPx * 0.5f) }
        assertTrue(
            "Bounded store card amplitude must stay within 13% of card height (excursion=$maxExcursion)",
            maxExcursion <= cardHeightPx * 0.131f,
        )
    }

    @Test
    fun hudRankHelpers_resolveTopThreeAndOutsideRankAndComputeDeltaDirection() {
        val topThreeSnapshot = com.example.game.model.ArenaHudSnapshot(
            topThree = listOf(
                com.example.game.model.LeaderboardEntry("bot_1", "APEX", 900, 1, com.example.ui.theme.SolarGold, false, length = 50),
                com.example.game.model.LeaderboardEntry("player", "أنت", 700, 2, com.example.ui.theme.NeonCyan, true, length = 34),
                com.example.game.model.LeaderboardEntry("bot_2", "VIPER", 500, 3, com.example.ui.theme.ToxicLime, false, length = 28),
            ),
            playerRankEntry = null,
        )
        assertEquals(2, com.example.ui.components.resolvePlayerRank(topThreeSnapshot))

        val outsideTopThreeSnapshot = com.example.game.model.ArenaHudSnapshot(
            topThree = listOf(
                com.example.game.model.LeaderboardEntry("bot_1", "APEX", 900, 1, com.example.ui.theme.SolarGold, false, length = 50),
                com.example.game.model.LeaderboardEntry("bot_2", "VIPER", 500, 2, com.example.ui.theme.ToxicLime, false, length = 34),
                com.example.game.model.LeaderboardEntry("bot_3", "NOVA", 400, 3, com.example.ui.theme.PlasmaMagenta, false, length = 28),
            ),
            playerRankEntry = com.example.game.model.LeaderboardEntry("player", "أنت", 300, 5, com.example.ui.theme.NeonCyan, true, length = 22),
        )
        assertEquals(5, com.example.ui.components.resolvePlayerRank(outsideTopThreeSnapshot))
        assertEquals(null, com.example.ui.components.resolvePlayerRank(com.example.game.model.ArenaHudSnapshot()))

        // Climbing up (#5 -> #2) produces positive delta; dropping (#1 -> #3) produces negative delta
        assertEquals(3, com.example.ui.components.computeRankDelta(previousRank = 5, currentRank = 2))
        assertEquals(-2, com.example.ui.components.computeRankDelta(previousRank = 1, currentRank = 3))
        assertEquals(0, com.example.ui.components.computeRankDelta(previousRank = 2, currentRank = 2))
        assertEquals(0, com.example.ui.components.computeRankDelta(previousRank = null, currentRank = 2))
    }

    @Test
    fun twinTailGeometryAndStoreTrailPreview_bifurcatesCleanlyAndStaysBounded() {
        // 1. Catalog expanded cleanly to 17 total items (8 skins + 5 trails + 4 eyes)
        assertEquals(17, PlayerProgress().totalCatalogItemsCount)

        // 2. Twin-tail keeps a compact 5..9 segment fork in gameplay (even on 150-segment snakes)
        val mediumSplit = com.example.ui.components.computeTwinTailSplitIndex(totalSegments = 40, isTrailCardPreview = false)
        assertEquals(7, 40 - mediumSplit)
        val longSnakeSplit = com.example.ui.components.computeTwinTailSplitIndex(totalSegments = 150, isTrailCardPreview = false)
        assertEquals(9, 150 - longSnakeSplit)

        val cardSplit = com.example.ui.components.computeTwinTailSplitIndex(totalSegments = 22, isTrailCardPreview = true)
        assertTrue("Store card twin split should sit near center (splitIdx=$cardSplit)", cardSplit in 8..12)

        // 3. Store trail card wave enters left border and tapers cleanly toward right tip inside 76.dp bounds
        val buffer = com.example.ui.components.SnakeRibbonBuffer(initialCapacity = 32)
        val cardWidth = 680f
        val cardHeight = 152f
        buffer.loadFromTrailCardWave(
            width = cardWidth,
            height = cardHeight,
            bodyRadius = 20f,
            isTwinTail = true,
            segmentCount = 22,
        )
        assertEquals(22, buffer.pointCount)
        assertTrue("Left trunk must enter smoothly off the left border", buffer.xs[0] < 0f)
        assertTrue("Right tip must extend smoothly toward right showcase edge", buffer.xs[21] > cardWidth * 0.80f)

        val trunkCount = buffer.prepareTwinTailBranches(
            startSegmentIndex = 0,
            totalSegments = 22,
            splitGlobalIdx = cardSplit,
            maxSpread = 42f,
        )
        assertEquals(cardSplit + 1, trunkCount)
        assertTrue("Twin branches must cover remaining segments", buffer.branchPointCount >= 10)
        val bLast = buffer.branchPointCount - 1
        assertTrue(
            "Upper and lower twin tails must diverge symmetrically around spine",
            buffer.branchUpperYs[bLast] > buffer.branchLowerYs[bLast] + 20f ||
                buffer.branchUpperYs[bLast] < buffer.branchLowerYs[bLast] - 20f,
        )
        assertTrue("Twin branch radii must taper toward rounded tips", buffer.branchRadii[bLast] < buffer.branchRadii[0])
        assertTrue(
            "Twin branch tip multiplier must stay rounded in 0.26f..0.30f",
            com.example.ui.components.computeTwinBranchRadiusMultiplier(1f) in 0.26f..0.30f,
        )
    }

    @Test
    fun snakeRibbonBuffer_growsWorkArraysAndMaintainsSafeCardPreviewCache() {
        val buffer = com.example.ui.components.SnakeRibbonBuffer(initialCapacity = 16)
        buffer.ensureCapacity(40)
        assertTrue(buffer.workHalfWidths.size >= buffer.xs.size)
        buffer.ensureBranchCapacity(48)
        assertTrue(buffer.workBranchHalfWidths.size >= buffer.branchUpperXs.size)

        // Non-twin trail preview reuses cached geometry without recomputation when size is unchanged
        buffer.loadFromTrailCardWave(width = 640f, height = 152f, bodyRadius = 20f, isTwinTail = false, segmentCount = 16)
        val cachedNormalX = buffer.normX[4]
        buffer.normX[4] = 999f
        buffer.loadFromTrailCardWave(width = 640f, height = 152f, bodyRadius = 20f, isTwinTail = false, segmentCount = 16)
        assertEquals(999f, buffer.normX[4], 0.0001f)

        // Twin-tail mutation sets radiiMutatedByTwin, ensuring fresh geometry if reused later
        buffer.loadFromTrailCardWave(width = 640f, height = 152f, bodyRadius = 20f, isTwinTail = true, segmentCount = 22)
        val split = com.example.ui.components.computeTwinTailSplitIndex(totalSegments = 22, isTrailCardPreview = true)
        buffer.prepareTwinTailBranches(startSegmentIndex = 0, totalSegments = 22, splitGlobalIdx = split, maxSpread = 40f)
        buffer.radii[0] = -123f
        buffer.loadFromTrailCardWave(width = 640f, height = 152f, bodyRadius = 20f, isTwinTail = true, segmentCount = 22)
        assertEquals(20f, buffer.radii[0], 0.01f)
        assertNotEquals(999f, cachedNormalX)

        // Eye card neck preview also hits cache on identical parameters
        buffer.loadFromEyeCardNeck(width = 320f, height = 152f, bodyRadius = 20f, segmentCount = 8)
        buffer.xs[2] = -777f
        buffer.loadFromEyeCardNeck(width = 320f, height = 152f, bodyRadius = 20f, segmentCount = 8)
        assertEquals(-777f, buffer.xs[2], 0.0001f)
    }

    @Test
    fun botAi_escapesAllFourCornersAcrossAllDifficultiesEvenWithCornerLootBait() {
        val corners = listOf(
            Triple(6640f, 6640f, (kotlin.math.PI / 4.0).toFloat()),          // Bottom-Right heading SE
            Triple(360f, 6640f, (3.0 * kotlin.math.PI / 4.0).toFloat()),     // Bottom-Left heading SW
            Triple(360f, 360f, (-3.0 * kotlin.math.PI / 4.0).toFloat()),     // Top-Left heading NW
            Triple(6640f, 360f, (-kotlin.math.PI / 4.0).toFloat()),          // Top-Right heading NE
        )

        for (difficulty in BotDifficulty.entries) {
            for ((cornerIdx, startState) in corners.withIndex()) {
                val (startX, startY, startAngle) = startState
                val engine = ArenaEngine(foodSpawner = com.example.game.engine.FoodSpawner(kotlin.random.Random(100 + cornerIdx)))
                engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false, difficulty = difficulty)
                engine.playerController.updateJoystickVector(0f, -1f)

                val baitX = if (startX > 3500f) ArenaConfig.ARENA_WIDTH - 120f else 120f
                val baitY = if (startY > 3500f) ArenaConfig.ARENA_HEIGHT - 120f else 120f
                val mutableOrbs = engine.foodOrbs as MutableList<FoodOrb>
                mutableOrbs.clear()
                mutableOrbs.add(
                    FoodOrb(
                        id = 9501,
                        x = baitX,
                        y = baitY,
                        radius = ArenaConfig.LOOT_ORB_RADIUS,
                        points = ArenaConfig.LOOT_ORB_POINTS,
                        growthValue = ArenaConfig.LOOT_ORB_GROWTH,
                        colorIndex = 2,
                        pulsePhase = 0f,
                        isLootDrop = true,
                    ),
                )

                val botSegments = MutableList(30) { idx ->
                    Vec2(
                        startX - kotlin.math.cos(startAngle) * idx * ArenaConfig.SEGMENT_SPACING,
                        startY - kotlin.math.sin(startAngle) * idx * ArenaConfig.SEGMENT_SPACING,
                    )
                }
                val bot = SnakeEntity(
                    id = "corner_bot_${difficulty.name}_$cornerIdx",
                    displayName = "CORNER-$cornerIdx",
                    isPlayer = false,
                    skin = SnakeSkins.PLASMA_MAGENTA,
                    headX = startX,
                    headY = startY,
                    angleRadians = startAngle,
                    currentSpeed = ArenaConfig.BASE_SPEED * ArenaConfig.BOOST_SPEED_MULTIPLIER,
                    targetLength = 30f,
                    score = 300,
                    foodEatenCount = 0,
                    isBoosting = true,
                    spawnProtectionSec = 0f,
                    personality = com.example.game.model.BotPersonality.SCAVENGER,
                    segments = botSegments,
                )
                val controller = com.example.game.engine.BotAiController(
                    personality = com.example.game.model.BotPersonality.SCAVENGER,
                    botSlot = 1,
                    difficulty = difficulty,
                    random = kotlin.random.Random(42),
                )
                engine.registerSnake(bot, controller)

                var sawBoostSuppressedNearCorner = false
                repeat(180) {
                    val outcome = engine.step(1f / 60f)
                    assertTrue(outcome is EngineStepOutcome.Running)
                    assertTrue(
                        "Bot ($difficulty corner=$cornerIdx) suicided at (${bot.headX}, ${bot.headY})",
                        bot.isAlive,
                    )
                    if (!bot.isBoosting) {
                        sawBoostSuppressedNearCorner = true
                    }
                }
                assertTrue(
                    "Bot ($difficulty corner=$cornerIdx) should suppress boost near corner",
                    sawBoostSuppressedNearCorner,
                )
                val distFromEdgeX = minOf(bot.headX, ArenaConfig.ARENA_WIDTH - bot.headX)
                val distFromEdgeY = minOf(bot.headY, ArenaConfig.ARENA_HEIGHT - bot.headY)
                assertTrue(
                    "Bot ($difficulty corner=$cornerIdx) should steer cleanly out of corner (x=${bot.headX}, y=${bot.headY})",
                    distFromEdgeX > 260f && distFromEdgeY > 260f,
                )
            }
        }
    }

    @Test
    fun botAi_headOnWallUturnAndCornerLootExclusion_preventsWallSlamAndOscillation() {
        val engine = ArenaEngine(foodSpawner = com.example.game.engine.FoodSpawner(kotlin.random.Random(77)))
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false, difficulty = BotDifficulty.HARD)

        // Place HUNTER bot heading dead-on East (0 rad) at x=6760 toward right wall
        val wallBot = SnakeEntity(
            id = "wall_uturn_bot",
            displayName = "UTURN",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = 6760f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED * ArenaConfig.BOOST_SPEED_MULTIPLIER,
            targetLength = 28f,
            score = 280,
            foodEatenCount = 0,
            isBoosting = true,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(28) { idx -> Vec2(6760f - idx * ArenaConfig.SEGMENT_SPACING, 3500f) },
        )
        val controller = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 0,
            difficulty = BotDifficulty.HARD,
            random = kotlin.random.Random(9),
        )
        engine.registerSnake(wallBot, controller)

        // First sample must immediately kill boost and initiate a decisive turn away from East wall
        repeat(150) {
            engine.step(1f / 60f)
            assertTrue("Head-on wall bot died at x=${wallBot.headX}, y=${wallBot.headY}", wallBot.isAlive)
        }
        assertTrue(
            "Bot should complete U-turn away from East wall (x=${wallBot.headX})",
            wallBot.headX < 6500f,
        )

        // Corner loot exclusion check: bot near (6500, 6500) must ignore 80pt corner bait at (6850, 6850)
        // and prefer safe interior food at (6220, 6220)
        val grid = com.example.game.engine.ArenaSpatialGrid()
        val cornerBait = FoodOrb(id = 9601, x = 6850f, y = 6850f, radius = 13f, points = 80, growthValue = 1.35f, colorIndex = 1, pulsePhase = 0f, isLootDrop = true)
        val interiorOrb = FoodOrb(id = 9602, x = 6260f, y = 6260f, radius = 9f, points = 12, growthValue = 0.7f, colorIndex = 2, pulsePhase = 0f)
        val scavenger = SnakeEntity(
            id = "scav_corner",
            displayName = "SCAV",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 6500f,
            headY = 6500f,
            angleRadians = (-3.0 * kotlin.math.PI / 4.0).toFloat(), // Facing inward NW
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 22f,
            score = 120,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            segments = MutableList(22) { idx -> Vec2(6500f + idx * 9.5f, 6500f + idx * 9.5f) },
        )
        val world = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = listOf(cornerBait, interiorOrb)
            override val snakes = listOf(scavenger)
            override val spatialGrid = grid
        }
        grid.rebuildFoodGrid(world.foodOrbs)
        grid.rebuildSnakeGrid(world.snakes)

        val scavController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            botSlot = 1,
            difficulty = BotDifficulty.MEDIUM,
            random = kotlin.random.Random(15),
        )
        val decision = scavController.sampleInput(scavenger, world, 0.016f)
        assertFalse("Bot must not boost toward corner bait", decision.isBoostActive)
        assertTrue(
            "Bot must steer inward toward safe orb instead of corner bait (vx=${decision.vectorX}, vy=${decision.vectorY})",
            decision.vectorX < -0.3f && decision.vectorY < -0.3f,
        )
    }

    @Test
    fun initialBotPyramid_deliversWideLengthSpreadAndDistinctVisualGirthFromFirstSecond() {
        val engine = ArenaEngine()
        engine.startNewGame(
            SnakeSkins.CYBER_CYAN,
            currentBestScore = 0,
            spawnBots = true,
            difficulty = BotDifficulty.MEDIUM,
        )
        val player = engine.playerSnake!!
        assertEquals(20, player.segments.size)
        assertEquals(ArenaConfig.BASE_BODY_RADIUS, player.bodyRadius, 0.001f)
        assertEquals(ArenaConfig.BASE_HEAD_RADIUS, player.headRadius, 0.001f)

        val bots = engine.snakes.filter { !it.isPlayer }
        val minBotLen = bots.minOf { it.segments.size }
        val maxBotLen = bots.maxOf { it.segments.size }
        assertTrue("Smallest starting bots should start near 12..18 (got $minBotLen)", minBotLen in 12..18)
        assertTrue("Apex starting giant on Medium should exceed 170+ segments (got $maxBotLen)", maxBotLen >= 170)
        assertTrue("Spread across initial bots should be >= 150 segments (got ${maxBotLen - minBotLen})", (maxBotLen - minBotLen) >= 150)

        val smallBot = bots.minBy { it.segments.size }
        val giantBot = bots.maxBy { it.segments.size }
        assertTrue("Small bot should appear visibly slimmer than player (${smallBot.bodyRadius} < ${player.bodyRadius})", smallBot.bodyRadius < player.bodyRadius - 0.5f)
        assertTrue("Giant bot should appear visibly thicker than player (${giantBot.bodyRadius} >= 22.5)", giantBot.bodyRadius >= 22.5f)

        // Step 1 frame and verify giant keeps full length & consistent bodyRadius without shrinking
        val giantInitialLen = giantBot.segments.size
        val giantInitialRadius = giantBot.bodyRadius
        engine.step(1f / 60f)
        assertEquals(giantInitialLen, giantBot.segments.size)
        assertEquals(giantInitialRadius, giantBot.bodyRadius, 0.001f)

        // Top 3 leaderboard at start should reflect clear hierarchy rather than clustered identical sizes
        val hud = engine.buildHudSnapshot(forceRefreshFoodBlips = true)
        assertEquals(3, hud.topThree.size)
        assertTrue(
            "Leaderboard #1 (${hud.topThree[0].length}) should clearly lead #3 (${hud.topThree[2].length})",
            hud.topThree[0].length >= hud.topThree[2].length + 45,
        )
    }

    @Test
    fun botBoosters_magnetFreeTurboAndScore2xApplyRealEffectsToBots() {
        // 1. MAGNET on bot pulls distant orb within MAGNET_BOOSTER_RADIUS
        val magnetEngine = ArenaEngine()
        magnetEngine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        (magnetEngine.foodOrbs as MutableList<FoodOrb>).clear()
        val magnetBot = SnakeEntity(
            id = "bot_magnet",
            displayName = "MAG-BOT",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 2200f,
            headY = 2200f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 22f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(22) { idx -> Vec2(2200f - idx * ArenaConfig.SEGMENT_SPACING, 2200f) },
        )
        magnetEngine.registerSnake(
            magnetBot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        val distantOrb = FoodOrb(id = 9701, x = 2200f, y = 2390f, radius = 10f, points = 25, growthValue = 0.7f, colorIndex = 0, pulsePhase = 0f)
        (magnetEngine.foodOrbs as MutableList<FoodOrb>).add(distantOrb)
        magnetEngine.spatialGrid.rebuildFoodGrid(magnetEngine.foodOrbs)
        magnetEngine.spawnBoosterPickup(ArenaBoosterType.MAGNET, 2208f, 2200f)
        magnetEngine.step(0.03f)
        assertTrue("Bot must activate MAGNET", magnetBot.isMagnetBoosterActive)
        assertFalse("Player must NOT receive bot MAGNET", magnetEngine.hasPlayerBooster(ArenaBoosterType.MAGNET))
        assertTrue("Bot MAGNET should pull orb 190u away toward bot", distantOrb.y < 2390f)

        // 2. SCORE_2X on bot doubles both orb points and elimination bonus for the bot
        val scoreEngine = ArenaEngine()
        scoreEngine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        (scoreEngine.foodOrbs as MutableList<FoodOrb>).clear()
        val killerBot = SnakeEntity(
            id = "bot_2x_killer",
            displayName = "K2X",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = 2600f,
            headY = 2600f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 30f,
            score = 0,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(30) { idx -> Vec2(2600f - idx * ArenaConfig.SEGMENT_SPACING, 2600f) },
        )
        scoreEngine.registerSnake(
            killerBot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        val orb25 = FoodOrb(id = 9702, x = 2612f, y = 2600f, radius = 10f, points = 25, growthValue = 0.7f, colorIndex = 1, pulsePhase = 0f)
        (scoreEngine.foodOrbs as MutableList<FoodOrb>).add(orb25)
        scoreEngine.spatialGrid.rebuildFoodGrid(scoreEngine.foodOrbs)
        scoreEngine.spawnBoosterPickup(ArenaBoosterType.SCORE_2X, 2606f, 2600f)
        scoreEngine.step(0.03f)
        assertTrue(orb25.isConsumed)
        assertEquals("SCORE_2X bot should receive 50 points for 25pt orb", 50, killerBot.score)

        val prey = SnakeEntity(
            id = "bot_2x_prey",
            displayName = "PREY",
            isPlayer = false,
            skin = SnakeSkins.ARCTIC_PRISM,
            headX = 2550f,
            headY = 2624f,
            angleRadians = (-kotlin.math.PI / 2.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 16f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(16) { idx -> Vec2(2550f, 2624f + idx * ArenaConfig.SEGMENT_SPACING) },
        )
        scoreEngine.registerSnake(
            prey,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(0f, -1f, false)
            },
        )
        val scoreBeforeKill = killerBot.score
        repeat(4) { scoreEngine.step(0.03f) }
        assertFalse(prey.isAlive)
        assertTrue(
            "Bot SCORE_2X elimination must double kill bonus",
            killerBot.score >= scoreBeforeKill + ArenaConfig.ELIMINATION_BONUS_POINTS * 2,
        )

        // 3. FREE_TURBO on bot allows free boosting at MIN_BOOST_SEGMENT_COUNT without draining segments
        val turboEngine = ArenaEngine()
        turboEngine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        (turboEngine.foodOrbs as MutableList<FoodOrb>).clear()
        turboEngine.spatialGrid.rebuildFoodGrid(turboEngine.foodOrbs)
        val turboBot = SnakeEntity(
            id = "bot_turbo",
            displayName = "TURBO",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 2200f,
            headY = 2200f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat(),
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(ArenaConfig.MIN_BOOST_SEGMENT_COUNT) { idx ->
                Vec2(2200f - idx * ArenaConfig.SEGMENT_SPACING, 2200f)
            },
        )
        val aiController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 0,
            difficulty = BotDifficulty.MEDIUM,
            random = kotlin.random.Random(5),
        )
        turboEngine.registerSnake(turboBot, aiController)
        turboEngine.spawnBoosterPickup(ArenaBoosterType.FREE_TURBO, 2206f, 2200f)
        turboEngine.step(0.03f)
        // ensureNaturalFoodCount runs at the end of step 1; clear any food spawned right ahead of turboBot before step 2
        (turboEngine.foodOrbs as MutableList<FoodOrb>).removeAll { orb ->
            val dx = orb.x - turboBot.headX
            val dy = orb.y - turboBot.headY
            dx * dx + dy * dy < 160f * 160f
        }
        turboEngine.spatialGrid.rebuildFoodGrid(turboEngine.foodOrbs)
        turboEngine.step(0.03f)
        assertTrue("Bot must activate FREE_TURBO", turboBot.isFreeTurboActive)
        assertTrue("Bot at minimum length with FREE_TURBO must boost in open arena", turboBot.isBoosting)
        assertEquals(ArenaConfig.BASE_SPEED * ArenaConfig.BOOST_SPEED_MULTIPLIER, turboBot.currentSpeed, 1.0f)
        assertEquals(ArenaConfig.MIN_BOOST_SEGMENT_COUNT.toFloat(), turboBot.targetLength, 0.001f)
    }

    @Test
    fun botAiController_seeksSafeNearbyBoostersByDifficultyAndRespectsCornerSafetyWithTurbo() {
        val grid = com.example.game.engine.ArenaSpatialGrid()

        // 1. Medium SCAVENGER ignores corner-hazard booster at (6850, 6850) and steers toward safe booster 500u North
        val scavenger = SnakeEntity(
            id = "bot_scav_seek",
            displayName = "SCAV",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 6500f,
            headY = 6500f,
            angleRadians = (-kotlin.math.PI / 2.0).toFloat(), // Facing North
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 24f,
            score = 200,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            segments = MutableList(24) { idx -> Vec2(6500f, 6500f + idx * ArenaConfig.SEGMENT_SPACING) },
        )
        val cornerBooster = com.example.game.model.ArenaBoosterPickup(id = 1, type = ArenaBoosterType.MAGNET, x = 6850f, y = 6850f)
        val safeBooster = com.example.game.model.ArenaBoosterPickup(id = 2, type = ArenaBoosterType.MAGNET, x = 6500f, y = 6020f)
        val cornerWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(scavenger)
            override val spatialGrid = grid
            override val boosters = listOf(cornerBooster, safeBooster)
        }
        grid.rebuildFoodGrid(cornerWorld.foodOrbs)
        grid.rebuildSnakeGrid(cornerWorld.snakes)

        val medScavController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            botSlot = 1,
            difficulty = BotDifficulty.MEDIUM,
            random = kotlin.random.Random(10),
        )
        val medDecision = medScavController.sampleInput(scavenger, cornerWorld, 0.016f)
        assertTrue("MEDIUM scavenger should steer North toward safe booster (vy=${medDecision.vectorY})", medDecision.vectorY < -0.7f)

        // 2. EASY bot ignores booster at 420u away (> 280u), but seeks one 220u away
        val openBot = SnakeEntity(
            id = "bot_easy_seek",
            displayName = "EASY-B",
            isPlayer = false,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3000f,
            headY = 3000f,
            angleRadians = 0f, // Facing East
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 24f,
            score = 150,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            segments = MutableList(24) { idx -> Vec2(3000f - idx * ArenaConfig.SEGMENT_SPACING, 3000f) },
        )
        val farBooster = com.example.game.model.ArenaBoosterPickup(id = 3, type = ArenaBoosterType.FREE_TURBO, x = 3000f, y = 2580f) // 420u North
        val easyFarWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(openBot)
            override val spatialGrid = grid
            override val boosters = listOf(farBooster)
        }
        grid.rebuildSnakeGrid(easyFarWorld.snakes)
        val easyController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            botSlot = 0,
            difficulty = BotDifficulty.EASY,
            random = kotlin.random.Random(12),
        )
        val easyFarDecision = easyController.sampleInput(openBot, easyFarWorld, 0.016f)
        assertTrue("EASY bot should NOT chase booster 420u away (vy=${easyFarDecision.vectorY})", kotlin.math.abs(easyFarDecision.vectorY) < 0.6f)

        val closeBooster = com.example.game.model.ArenaBoosterPickup(id = 4, type = ArenaBoosterType.FREE_TURBO, x = 3000f, y = 2780f) // 220u North
        val easyCloseWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(openBot)
            override val spatialGrid = grid
            override val boosters = listOf(closeBooster)
        }
        val easyCloseController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.SCAVENGER,
            botSlot = 0,
            difficulty = BotDifficulty.EASY,
            random = kotlin.random.Random(12),
        )
        val easyCloseDecision = easyCloseController.sampleInput(openBot, easyCloseWorld, 0.016f)
        assertTrue("EASY bot should seek nearby booster at 220u North (vy=${easyCloseDecision.vectorY})", easyCloseDecision.vectorY < -0.7f)

        // 3. Corner/wall safety overrides FREE_TURBO boost temporarily when bot enters corner danger
        val cornerTurboBot = SnakeEntity(
            id = "bot_corner_turbo",
            displayName = "CTB",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 6680f,
            headY = 6680f,
            angleRadians = (kotlin.math.PI / 4.0).toFloat(), // Heading straight SE into corner
            currentSpeed = ArenaConfig.BASE_SPEED * ArenaConfig.BOOST_SPEED_MULTIPLIER,
            targetLength = 24f,
            score = 200,
            foodEatenCount = 0,
            isFreeTurboActive = true,
            freeTurboRemainingSec = 6.0f,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.HUNTER,
            segments = MutableList(24) { idx -> Vec2(6680f - idx * 9.5f, 6680f - idx * 9.5f) },
        )
        val cornerTurboWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(cornerTurboBot)
            override val spatialGrid = grid
            override val boosters = emptyList<ArenaBoosterPickup>()
        }
        grid.rebuildSnakeGrid(cornerTurboWorld.snakes)
        val turboController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.HUNTER,
            botSlot = 0,
            difficulty = BotDifficulty.HARD,
            random = kotlin.random.Random(19),
        )
        val cornerDecision = turboController.sampleInput(cornerTurboBot, cornerTurboWorld, 0.016f)
        assertFalse("Corner safety must temporarily disable FREE_TURBO near walls", cornerDecision.isBoostActive)
        assertTrue(
            "Corner escape must steer away from SE corner (vx=${cornerDecision.vectorX}, vy=${cornerDecision.vectorY})",
            (cornerDecision.vectorX < -0.3f || cornerDecision.vectorY < -0.3f) &&
                !(cornerDecision.vectorX > 0f && cornerDecision.vectorY > 0f),
        )
    }

    @Test
    fun phaseShiftBooster_playerAndBotCollectAndPassMutuallyThroughBodiesWithoutDeath() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f
        (engine.foodOrbs as MutableList<FoodOrb>).clear()

        val enemyBot = SnakeEntity(
            id = "phase_enemy_bot",
            displayName = "WALL-BOT",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = player.headX + 80f,
            headY = player.headY - 24f,
            angleRadians = kotlin.math.PI.toFloat(), // Heading West directly across player's North path
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 32f,
            score = 200,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(32) { idx ->
                Vec2(player.headX + 80f + idx * ArenaConfig.SEGMENT_SPACING, player.headY - 24f)
            },
        )
        engine.registerSnake(
            enemyBot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(-1f, 0f, false)
            },
        )

        val phaseOrb = FoodOrb(
            id = 9951,
            x = player.headX,
            y = player.headY - 24f,
            radius = 10f,
            points = 25,
            growthValue = 0.5f,
            colorIndex = 0,
            pulsePhase = 0f,
        )
        (engine.foodOrbs as MutableList<FoodOrb>).add(phaseOrb)
        engine.spatialGrid.rebuildFoodGrid(engine.foodOrbs)

        val pickup = engine.spawnBoosterPickup(ArenaBoosterType.PHASE_SHIFT, player.headX, player.headY - 6f)
        repeat(8) {
            val outcome = engine.step(0.03f)
            assertTrue("Phase shift crossing must not end match", outcome is EngineStepOutcome.Running)
        }

        assertTrue("Player should collect PHASE_SHIFT pickup", pickup.isCollected)
        assertTrue("Player should have PHASE_SHIFT active", player.isPhaseShiftActive)
        assertTrue("Player should be intangible during PHASE_SHIFT", player.isPhaseIntangible)
        assertTrue("Both player and crossing enemy bot must survive mutual pass-through", player.isAlive && enemyBot.isAlive)
        assertTrue("Food orb must still be eaten normally during PHASE_SHIFT", phaseOrb.isConsumed)

        val hudBoosters = engine.buildHudSnapshot().activeBoosters
        assertTrue("HUD should display active PHASE_SHIFT badge", hudBoosters.any { it.type == ArenaBoosterType.PHASE_SHIFT })

        // Now test a bot collecting PHASE_SHIFT and passing through player's body without affecting player HUD
        val botEngine = ArenaEngine()
        botEngine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val solidPlayer = botEngine.playerSnake!!
        solidPlayer.spawnProtectionSec = 0f
        (botEngine.foodOrbs as MutableList<FoodOrb>).clear()
        botEngine.spatialGrid.rebuildFoodGrid(botEngine.foodOrbs)

        val ghostBot = SnakeEntity(
            id = "ghost_bot",
            displayName = "GHOST-1",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = solidPlayer.headX - 18f,
            headY = solidPlayer.headY + 6 * ArenaConfig.SEGMENT_SPACING,
            angleRadians = 0f, // Crossing East right through solidPlayer's mid-body
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx ->
                Vec2(solidPlayer.headX - 18f - idx * ArenaConfig.SEGMENT_SPACING, solidPlayer.headY + 6 * ArenaConfig.SEGMENT_SPACING)
            },
        )
        botEngine.registerSnake(
            ghostBot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        botEngine.spawnBoosterPickup(ArenaBoosterType.PHASE_SHIFT, ghostBot.headX + 6f, ghostBot.headY)
        repeat(6) {
            val outcome = botEngine.step(0.03f)
            assertTrue(outcome is EngineStepOutcome.Running)
        }
        assertTrue("Bot must activate PHASE_SHIFT", ghostBot.isPhaseShiftActive)
        assertFalse("Bot PHASE_SHIFT must NOT leak into player HUD", botEngine.hasPlayerBooster(ArenaBoosterType.PHASE_SHIFT))
        assertTrue("Bot and player must survive mutual crossing", ghostBot.isAlive && solidPlayer.isAlive)
    }

    @Test
    fun phaseShiftBooster_arenaWallsRemainLethal() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f
        player.activateBooster(ArenaBoosterType.PHASE_SHIFT)
        player.headX = ArenaConfig.ARENA_WIDTH * 0.5f
        player.headY = player.headRadius + 2f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        engine.playerController.updateJoystickVector(0f, -1f)

        var endedOutcome: EngineStepOutcome.Ended? = null
        repeat(5) {
            val res = engine.step(0.03f)
            if (res is EngineStepOutcome.Ended) {
                endedOutcome = res
                return@repeat
            }
        }
        assertNotNull("Arena boundary must remain lethal during PHASE_SHIFT", endedOutcome)
        assertEquals(DeathReason.ARENA_BOUNDARY, endedOutcome!!.result.deathReason)
    }

    @Test
    fun phaseShiftBooster_overlapExitGraceProtects035sAndAutoExtendsUpTo1sMax() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f
        player.headX = 2000f
        player.headY = 2000f
        player.angleRadians = 0f
        for (idx in player.segments.indices) {
            player.segments[idx].x = 2000f - idx * ArenaConfig.SEGMENT_SPACING
            player.segments[idx].y = 2000f
        }
        engine.playerController.updateJoystickVector(1f, 0f)

        // Stationary-ish wide enemy snake placed directly at (3000, 3000), and test bot overlapping its mid-body
        val wallSnake = SnakeEntity(
            id = "grace_wall_snake",
            displayName = "WALL",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = 3200f,
            headY = 3000f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 60f,
            score = 500,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(60) { idx ->
                Vec2(3200f - idx * ArenaConfig.SEGMENT_SPACING, 3000f)
            },
        )
        engine.registerSnake(
            wallSnake,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )

        // Bot moving in exact lockstep inside wallSnake's mid-body, with PHASE_SHIFT about to expire
        val trappedBot = SnakeEntity(
            id = "grace_trapped_bot",
            displayName = "TRAPPED",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 2900f,
            headY = 3000f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 20f,
            score = 100,
            foodEatenCount = 0,
            isPhaseShiftActive = true,
            phaseShiftRemainingSec = 0.02f,
            spawnProtectionSec = 0f,
            segments = MutableList(20) { idx ->
                Vec2(2900f - idx * ArenaConfig.SEGMENT_SPACING, 3000f)
            },
        )
        engine.registerSnake(
            trappedBot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )

        // Step 1: 0.02s timer expires while overlapping wallSnake -> triggers 0.35s exit grace
        engine.step(0.03f)
        assertFalse("Main PHASE_SHIFT timer should have expired", trappedBot.isPhaseShiftActive)
        assertEquals(ArenaConfig.PHASE_SHIFT_EXIT_GRACE_SEC, trappedBot.phaseExitGraceSec, 0.001f)
        assertTrue("Overlap exit grace must keep bot alive and intangible", trappedBot.isAlive && trappedBot.isPhaseIntangible)

        // Step through 0.50s (past initial 0.35s): since lockstep overlap continues, grace auto-extends!
        repeat(16) {
            engine.step(0.03f)
        }
        assertTrue("Bot still overlapping before 1.0s cap must remain protected via auto-extension", trappedBot.isAlive && trappedBot.isPhaseIntangible)

        // Step past the 1.0s max cap -> grace ends and lethal collision resolves
        repeat(22) {
            if (trappedBot.isAlive) engine.step(0.03f)
        }
        assertFalse("Once 1.0s max exit grace cap is reached while still overlapping, normal collision must resolve", trappedBot.isAlive)
    }

    @Test
    fun botAiController_seeksPhaseShiftAndIgnoresEnemyBodiesWhileKeepingWallSafety() {
        val grid = com.example.game.engine.ArenaSpatialGrid()

        // 1. Solid TACTICIAN seeks safe nearby PHASE_SHIFT booster
        val tactician = SnakeEntity(
            id = "bot_phase_seek",
            displayName = "TACT",
            isPlayer = false,
            skin = SnakeSkins.CYBER_CYAN,
            headX = 3500f,
            headY = 3500f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 24f,
            score = 200,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            personality = com.example.game.model.BotPersonality.TACTICIAN,
            segments = MutableList(24) { idx -> Vec2(3500f - idx * ArenaConfig.SEGMENT_SPACING, 3500f) },
        )
        val phasePickup = ArenaBoosterPickup(id = 10, type = ArenaBoosterType.PHASE_SHIFT, x = 3500f, y = 3100f) // 400u North
        val seekWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(tactician)
            override val spatialGrid = grid
            override val boosters = listOf(phasePickup)
        }
        grid.rebuildFoodGrid(seekWorld.foodOrbs)
        grid.rebuildSnakeGrid(seekWorld.snakes)
        val seekController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.TACTICIAN,
            botSlot = 0,
            difficulty = BotDifficulty.MEDIUM,
            random = kotlin.random.Random(33),
        )
        val seekDecision = seekController.sampleInput(tactician, seekWorld, 0.016f)
        assertTrue("TACTICIAN should steer North toward PHASE_SHIFT pickup (vy=${seekDecision.vectorY})", seekDecision.vectorY < -0.7f)

        // 2. Enemy snake body blocking directly East in front of phasing bot; target food orb lies beyond it East
        val blocker = SnakeEntity(
            id = "blocking_wall_bot",
            displayName = "BLOCKER",
            isPlayer = false,
            skin = SnakeSkins.SOLAR_GOLD,
            headX = 3620f,
            headY = 3380f,
            angleRadians = (kotlin.math.PI / 2.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 30f,
            score = 300,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(30) { idx ->
                Vec2(3620f, 3380f + idx * ArenaConfig.SEGMENT_SPACING)
            },
        )
        val beyondOrb = FoodOrb(
            id = 9980,
            x = 3740f,
            y = 3500f,
            radius = 13f,
            points = 80,
            growthValue = 1.35f,
            colorIndex = 0,
            pulsePhase = 0f,
            isLootDrop = true,
        )
        tactician.activateBooster(ArenaBoosterType.PHASE_SHIFT)
        val phaseWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = listOf(beyondOrb)
            override val snakes = listOf(tactician, blocker)
            override val spatialGrid = grid
            override val boosters = emptyList<ArenaBoosterPickup>()
        }
        grid.rebuildFoodGrid(phaseWorld.foodOrbs)
        grid.rebuildSnakeGrid(phaseWorld.snakes)
        val phasingController = com.example.game.engine.BotAiController(
            personality = com.example.game.model.BotPersonality.TACTICIAN,
            botSlot = 0,
            difficulty = BotDifficulty.HARD,
            random = kotlin.random.Random(44),
        )
        val phaseDecision = phasingController.sampleInput(tactician, phaseWorld, 0.016f)
        assertTrue(
            "Bot with PHASE_SHIFT must ignore blocking snake body and steer straight East toward loot (vx=${phaseDecision.vectorX})",
            phaseDecision.vectorX > 0.85f,
        )

        // 3. Even during PHASE_SHIFT, wall/corner safety still steers inward away from arena walls
        val wallPhasingBot = SnakeEntity(
            id = "wall_phase_bot",
            displayName = "WALL-PH",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 6820f,
            headY = 6820f,
            angleRadians = (kotlin.math.PI / 4.0).toFloat(),
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 24f,
            score = 100,
            foodEatenCount = 0,
            isPhaseShiftActive = true,
            phaseShiftRemainingSec = 3.0f,
            spawnProtectionSec = 0f,
            segments = MutableList(24) { idx -> Vec2(6820f - idx * 9.5f, 6820f - idx * 9.5f) },
        )
        val wallPhaseWorld = object : com.example.game.engine.ArenaWorldView {
            override val arenaWidth = ArenaConfig.ARENA_WIDTH
            override val arenaHeight = ArenaConfig.ARENA_HEIGHT
            override val foodOrbs = emptyList<FoodOrb>()
            override val snakes = listOf(wallPhasingBot)
            override val spatialGrid = grid
            override val boosters = emptyList<ArenaBoosterPickup>()
        }
        grid.rebuildSnakeGrid(wallPhaseWorld.snakes)
        val wallDecision = phasingController.sampleInput(wallPhasingBot, wallPhaseWorld, 0.016f)
        assertTrue(
            "Bot with PHASE_SHIFT must still avoid SE corner walls (vx=${wallDecision.vectorX}, vy=${wallDecision.vectorY})",
            (wallDecision.vectorX < -0.3f || wallDecision.vectorY < -0.3f) &&
                !(wallDecision.vectorX > 0f && wallDecision.vectorY > 0f),
        )
    }

    @Test
    fun phaseShiftBooster_bidirectionalBodyOverlapGrantsGraceAndWallsStayLethalDuringGrace() {
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        player.spawnProtectionSec = 0f
        player.headX = 3200f
        player.headY = 3000f
        player.angleRadians = 0f
        player.isPhaseShiftActive = true
        player.phaseShiftRemainingSec = 0.02f
        for (idx in player.segments.indices) {
            player.segments[idx].x = 3200f - idx * ArenaConfig.SEGMENT_SPACING
            player.segments[idx].y = 3000f
        }
        player.pathHistory.clear()
        val totalDist = (player.segments.size + 4) * ArenaConfig.SEGMENT_SPACING
        val sampleCount = (totalDist / ArenaConfig.PATH_SAMPLE_STEP).toInt().coerceAtLeast(2)
        for (stepIdx in 0..sampleCount) {
            val d = (sampleCount - stepIdx) * ArenaConfig.PATH_SAMPLE_STEP
            player.pathHistory.pushNewest(3200f - d, 3000f)
        }
        engine.playerController.updateJoystickVector(1f, 0f)

        // Solid enemy bot whose head overlaps player's mid-body (while player's head is clear ahead)
        val overlappingEnemy = SnakeEntity(
            id = "enemy_head_in_body",
            displayName = "MID-CROSS",
            isPlayer = false,
            skin = SnakeSkins.PLASMA_MAGENTA,
            headX = 3050f,
            headY = 3000f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 14f,
            score = 100,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(14) { idx -> Vec2(3050f - idx * ArenaConfig.SEGMENT_SPACING, 3000f) },
        )
        engine.registerSnake(
            overlappingEnemy,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )

        val stepOutcome = engine.step(0.03f)
        assertTrue(stepOutcome is EngineStepOutcome.Running)
        assertFalse("Main PHASE_SHIFT should have expired", player.isPhaseShiftActive)
        assertEquals(ArenaConfig.PHASE_SHIFT_EXIT_GRACE_SEC, player.phaseExitGraceSec, 0.001f)
        assertTrue("Both snakes must survive when enemy head overlaps phased snake's body on expiry", player.isAlive && overlappingEnemy.isAlive)

        // Arena walls remain lethal even during active phaseExitGraceSec
        player.headY = player.headRadius + 2f
        player.angleRadians = (-kotlin.math.PI / 2.0).toFloat()
        engine.playerController.updateJoystickVector(0f, -1f)
        var endedOutcome: EngineStepOutcome.Ended? = null
        repeat(4) {
            val res = engine.step(0.03f)
            if (res is EngineStepOutcome.Ended) {
                endedOutcome = res
                return@repeat
            }
        }
        assertNotNull("Arena boundary must remain lethal during phaseExitGraceSec", endedOutcome)
        assertEquals(DeathReason.ARENA_BOUNDARY, endedOutcome!!.result.deathReason)
    }

    @Test
    fun phaseShiftAudio_emitsDistinctActivateAndFinalWarningCuesAndRoutesCleanly() {
        // 1. Both new cues belong to GAME_EVENTS
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.PHASE_SHIFT_ACTIVATE.audioCategory())
        assertEquals(AudioCategory.GAME_EVENTS, SoundCue.PHASE_SHIFT_WARNING.audioCategory())

        // 2. Engine emits PHASE_SHIFT_ACTIVATE on player pickup, not on bot pickup, and emits spaced warning pulses in final second
        val engine = ArenaEngine()
        engine.startNewGame(SnakeSkins.CYBER_CYAN, currentBestScore = 0, spawnBots = false)
        val player = engine.playerSnake!!
        val cues = mutableListOf<SoundCue>()

        val bot = SnakeEntity(
            id = "phase_audio_bot",
            displayName = "BOT-PA",
            isPlayer = false,
            skin = SnakeSkins.TOXIC_LIME,
            headX = 2000f,
            headY = 2000f,
            angleRadians = 0f,
            currentSpeed = ArenaConfig.BASE_SPEED,
            targetLength = 18f,
            score = 0,
            foodEatenCount = 0,
            spawnProtectionSec = 0f,
            segments = MutableList(18) { idx -> Vec2(2000f - idx * ArenaConfig.SEGMENT_SPACING, 2000f) },
        )
        engine.registerSnake(
            bot,
            object : SnakeController {
                override fun sampleInput(
                    snake: SnakeEntity,
                    world: com.example.game.engine.ArenaWorldView,
                    dtSeconds: Float,
                ): ControlInput = ControlInput(1f, 0f, false)
            },
        )
        engine.spawnBoosterPickup(ArenaBoosterType.PHASE_SHIFT, bot.headX + 6f, bot.headY)
        engine.step(0.03f)
        engine.drainSoundCues(cues)
        assertFalse("Bot PHASE_SHIFT pickup must not emit player activate cue", SoundCue.PHASE_SHIFT_ACTIVATE in cues)
        assertFalse("Bot PHASE_SHIFT must not emit warning cue", SoundCue.PHASE_SHIFT_WARNING in cues)
        cues.clear()

        // Player collects PHASE_SHIFT -> emits PHASE_SHIFT_ACTIVATE (distinct from BOOSTER_COLLECT)
        engine.spawnBoosterPickup(ArenaBoosterType.PHASE_SHIFT, player.headX, player.headY - 6f)
        engine.step(0.03f)
        engine.drainSoundCues(cues)
        assertTrue(SoundCue.PHASE_SHIFT_ACTIVATE in cues)
        assertFalse(SoundCue.BOOSTER_COLLECT in cues)
        assertFalse("Should not emit warning immediately at ~3.97s remaining", SoundCue.PHASE_SHIFT_WARNING in cues)
        cues.clear()

        // Advance safely while > 1.0s remaining -> still no warning cue
        repeat(40) { engine.step(0.05f) } // ~2.0s elapsed (~1.97s remaining)
        engine.drainSoundCues(cues)
        assertFalse("Should remain silent before final warning second", SoundCue.PHASE_SHIFT_WARNING in cues)
        cues.clear()

        // Enter final 1.0s warning window and advance until Phase Shift expires -> emits >= 3 spaced pulses
        repeat(42) { engine.step(0.05f) } // 2.1s elapsed (crosses entire final 1.0s down to 0s)
        engine.drainSoundCues(cues)
        val warningCount = cues.count { it == SoundCue.PHASE_SHIFT_WARNING }
        assertTrue("Expected >= 3 spaced warning pulses in final second (got $warningCount)", warningCount >= 3)
        cues.clear()

        // Once solidified, no further PHASE_SHIFT_WARNING cues emit
        assertFalse(player.isPhaseIntangible)
        repeat(10) { engine.step(0.05f) }
        engine.drainSoundCues(cues)
        assertFalse("Warning pulses must stop once Phase Shift ends", SoundCue.PHASE_SHIFT_WARNING in cues)

        // 3. ViewModel ducks music on PHASE_SHIFT_ACTIVATE, does NOT duck on PHASE_SHIFT_WARNING, and honors GAME_EVENTS volume
        val played = mutableListOf<SoundCue>()
        val ducks = mutableListOf<Long>()
        val viewModel = GameViewModel(
            persistenceManager = null,
            soundPlayer = SoundPlayer { cue -> played.add(cue) },
            musicController = object : BackgroundMusicController {
                override fun setMusicEnabled(enabled: Boolean) = Unit
                override fun selectTrack(track: MusicTrack) = Unit
                override fun setScene(scene: AudioScene) = Unit
                override fun triggerDuck(durationMs: Long) {
                    ducks.add(durationMs)
                }
            },
        )
        viewModel.startGame(BotDifficulty.EASY)
        val vmPlayer = viewModel.engine.playerSnake!!
        viewModel.engine.spawnBoosterPickup(ArenaBoosterType.PHASE_SHIFT, vmPlayer.headX, vmPlayer.headY - 6f)
        played.clear()
        ducks.clear()

        viewModel.stepSimulation(0.03f)
        assertTrue(SoundCue.PHASE_SHIFT_ACTIVATE in played)
        assertTrue("PHASE_SHIFT_ACTIVATE should duck music cleanly", 420L in ducks)

        // Move into final warning window -> emits PHASE_SHIFT_WARNING without ducking music
        vmPlayer.phaseShiftRemainingSec = 0.6f
        played.clear()
        ducks.clear()
        viewModel.stepSimulation(0.03f)
        assertTrue(SoundCue.PHASE_SHIFT_WARNING in played)
        assertTrue("PHASE_SHIFT_WARNING must NOT duck background music", ducks.isEmpty())

        // Zeroing GAME_EVENTS volume suppresses both Phase Shift cues
        viewModel.setAudioCategoryVolume(AudioCategory.GAME_EVENTS, 0f)
        vmPlayer.phaseShiftRemainingSec = 0.25f
        played.clear()
        repeat(8) { viewModel.stepSimulation(0.05f) }
        assertFalse(SoundCue.PHASE_SHIFT_WARNING in played)
    }
}

