# Difficulty & Bot Population Discovery (`DIFFICULTY_DISCOVERY.md`)

Audit of the current codebase state for `BotManager`, bot population bounds, respawn queue mechanics, difficulty scaling (`DifficultyTuning` / `BotDifficulty`), UI strings/comments, and unit tests.

---

## 1. `BotManager` Instantiation & Lifecycle Call Sites

| Symbol / Call Site | File & Line | Current Behavior / Notes |
| --- | --- | --- |
| `class BotManager(...)` | `app/src/main/java/com/example/game/engine/BotManager.kt:21-26` | Accepts optional nullable overrides (`minBotsOverride`, `targetBotsOverride`, `maxBotsOverride`, `random`). Defaults to `DifficultyTuning.MEDIUM` (`15 / 17 / 19`) until `initializeBots` applies the match difficulty profile. |
| `val botManager: BotManager = BotManager()` | `app/src/main/java/com/example/game/engine/ArenaEngine.kt:44` | Single `BotManager` instance owned by `ArenaEngine` (created once at `GameViewModel` initialization and reused across matches). **No other instantiation sites exist in `app/src`.** |
| `botManager.clearPendingRespawns()` | `app/src/main/java/com/example/game/engine/ArenaEngine.kt:152` | Invoked in `ArenaEngine.startNewGame(...)` to flush queued respawns from the previous match. |
| `botManager.initializeBots(...)` | `app/src/main/java/com/example/game/engine/ArenaEngine.kt:204-210` | Invoked in `ArenaEngine.startNewGame(...)` when `spawnBots == true`, passing `difficulty`. Updates `activeMinBots`, `activeTargetBots`, `activeMaxBots`, clears `pendingRespawns`, and spawns 3 Tier-1, 7 Tier-2, and remaining Tier-3 bots. Note: skipped when `spawnBots == false` (test isolation mode). |
| `botManager.tickRespawnQueue(...)` | `app/src/main/java/com/example/game/engine/ArenaEngine.kt:392-398` | Invoked every frame in `ArenaEngine.step(dtSeconds)` after snake movement & collision resolution. Decrements `remainingDelaySec` by `dt` and spawns replacements once `<= 0f`. |
| `botManager.ensurePopulationInRange(...)` | `app/src/main/java/com/example/game/engine/ArenaEngine.kt:399-406` | Invoked every frame in `ArenaEngine.step(dtSeconds)` when `botsEnabled == true`, immediately after `tickRespawnQueue`. Counts `activeBotCount(snakes) + pendingRespawns.size` (`projectedTotal`) so pending delayed respawns are respected and not bypassed by instant backfill. |
| `botManager.respawnEliminatedBot(...)` | `app/src/main/java/com/example/game/engine/ArenaEngine.kt:564-570` | Invoked by `ArenaEngine.eliminateSnakeAndRespawnBot(...)` on wall hits (line 328) and snake-vs-snake kills (line 371). Immediately removes the dead bot from `snakes`, `controllers`, and `botSlotById` and enqueues `PendingBotRespawn(slot, delaySec)` (or spawns immediately if `delaySec <= 0f`) when `activeBotCount + pendingRespawns.size < activeMaxBots`. |

---

## 2. `BotManager` Internal Logic (`BotManager.kt`)

- **Dynamic Difficulty Bounds (`BotManager.kt:36-45, 64-74`)**:
  - `activeMinBots`, `activeTargetBots`, `activeMaxBots` are updated per match inside `initializeBots(...)` via `DifficultyTuning.profileFor(difficulty)` unless explicit non-null constructor overrides are supplied.
  - Exposes `currentMinBots`, `currentTargetBots`, `currentMaxBots`, and `pendingRespawnCount`.
- **Timed Respawn Delay Queue (`BotManager.kt:27-30, 40, 109-174`)**:
  - `PendingBotRespawn(val slot: Int, var remainingDelaySec: Float)` stored in `pendingRespawns`.
  - Uses simulation delta time (`dtSeconds`) rather than wall-clock timestamps for deterministic simulation and testing.
  - Note in `ArenaEngine.kt:332-334`: `while (i < _snakes.size)` only increments `i` if `_snakes.getOrNull(i) === snake`, preventing frame-skipping when `respawnEliminatedBot` removes a wall-colliding bot mid-iteration.
- **Replacement Sizing (`BotManager.kt:223-241`)**:
  - `createReplacementBot` scales segment length by active difficulty: `profile.tier3MinSize .. (profile.tier2MinSize + 6)` (`EASY`: `14..28`, `MEDIUM`: `16..34`, `HARD`: `16..44`), with `withSpawnShield = true`.
- **Personality Rosters (`BotManager.kt:360-424`)**:
  - `EASY_PERSONALITIES` (list size 20; first 14 slots used by Easy -> 7/14 = **50%** aggressive).
  - `MEDIUM_PERSONALITIES` (4-element cycle; first 17 slots used by Medium -> 13/17 = **76.5%** aggressive).
  - `HARD_PERSONALITIES` (list size 20; all 20 slots used by Hard -> 18/20 = **90%** aggressive).
  - *Discrepancy note*: Comments at `BotManager.kt:370, 394` still describe legacy 20-bot shares (`"45% ... across 20 bots"`, `"75% ... across 20 bots"`), and `BotDifficulty.EASY.aggressiveSharePercent` (`45`) / `MEDIUM.aggressiveSharePercent` (`75`) in `GameEntities.kt:93, 104` (displayed in `DifficultySelectionOverlay.kt:353`) reflect those nominal percentages rather than exact `7/14` (50%) and `13/17` (76%).

---

## 3. Hardcoded Counts (18 / 20 / 22), Sizes & Tuning Constants

### Configuration & Model Files
- `app/src/main/java/com/example/game/model/ArenaConfig.kt`:
  - `TARGET_FOOD_COUNT = 750` (line 9) — baseline food target used by `MEDIUM` and `HARD` (`EASY` overrides to `900`).
  - `INITIAL_SEGMENT_COUNT = 20` (line 24) & `MIN_BOOST_SEGMENT_COUNT = 10` (line 25) — rebalanced player start length and boost floor (~2.38s initial boost runway).
  - `MIN_BOT_COUNT = 18`, `TARGET_BOT_COUNT = 20`, `MAX_BOT_COUNT = 22` (lines 36–38) — retained as legacy/Hard baseline constants; no longer read by `BotManager` or `ArenaEngine` at runtime (superseded by `DifficultyTuning`).
  - `DifficultyTuning` (lines 72–122):
    - `EASY`: `targetBots = 14` (`min = 12`, `max = 16`), Tier 1 `34..42`, Tier 2 `22..28`, Tier 3 `14..19`, `respawnDelaySec = 1.8f`, `targetFoodCount = 900`.
    - `MEDIUM`: `targetBots = 17` (`min = 15`, `max = 19`), Tier 1 `50..62`, Tier 2 `28..38`, Tier 3 `16..24`, `respawnDelaySec = 0.9f`, `targetFoodCount = 750`.
    - `HARD`: `targetBots = 20` (`min = 18`, `max = 22`), Tier 1 `75..95`, Tier 2 `38..52`, Tier 3 `16..27`, `respawnDelaySec = 0.25f`, `targetFoodCount = 750`.
- `app/src/main/java/com/example/game/model/GameEntities.kt`:
  - `BotDifficulty` (lines 77–121): `playerPriorityWeight` is `1.20f` (`EASY`), `0.70f` (`MEDIUM`), `0.45f` (`HARD`); `minBoostSpareSegments` is `7` (`EASY`), `4` (`MEDIUM`/`HARD`).

### Strings, Comments & UI
- `app/src/main/res/values/strings.xml`:
  - Line 7 (`lobby_controls_hint`): `"منافسون أذكياء في الساحة • اسحب للتوجيه 360°"` — already decoupled from hardcoded `"20 منافساً"`.
  - Line 104 (`ch_food_20_desc`): `"اجمع 20 كرة طاقة إجمالاً داخل الساحة"` — challenge threshold (unrelated to bot count).
- `app/src/main/java/com/example/ui/components/MiniMap.kt`:
  - Line 131: Stale comment `// 20 AI Bots blips` (rendering loops dynamically over `botBlips.indices`).
- `app/src/main/java/com/example/ui/components/DifficultySelectionOverlay.kt`:
  - Line 353: Displays `difficulty.aggressiveSharePercent` (`45%` / `75%` / `90%`) from `BotDifficulty`.

---

## 4. Tests Referencing Bot Counts, Respawns, or Segment Sizes

All test occurrences reside in `app/src/test/java/com/example/ArenaEngineTest.kt`:

1. **`startNewGame_spawnsPlayer17MediumBotsAnd750FoodOrbsInSpatialGrid` (lines 35–57)**
   - Asserts `player.segments.size == ArenaConfig.INITIAL_SEGMENT_COUNT` (20), `engine.snakes.size == 1 + DifficultyTuning.MEDIUM.targetBots` (18 total), `engine.foodOrbs.size == 750`, and `hud.botBlips.size == 17`.
2. **`botElimination_convertsBodyToLootAwardsPlayerAndRespawnsReplacementBot` (lines 60–118)**
   - Uses `spawnBots = false` (default `MEDIUM` delay `0.9s`). Asserts immediate removal (`snakes.size == 1`, `pendingRespawnCount == 1`) and post-delay respawn after `20 * 0.05s = 1.0s` (`snakes.size == 2`, `pendingRespawnCount == 0`).
3. **`playerHittingEnemyBody_endsRoundWithKillerName` (lines 120–167)**
   - Manually constructs an isolated 18-segment test bot (`targetLength = 18f`, `segments = MutableList(18)`).
4. **`simulationWithSmartBots_maintainsBotCapacityAcross120Frames` (lines 169–184)**
   - Asserts `activeBots + pendingRespawnCount` stays within `DifficultyTuning.MEDIUM.minBots..maxBots` (`15..19`).
5. **`botManager_queuesWallCollidingBotAndRespawnsAfterDifficultyDelay` (lines 288–337)**
   - Asserts initial `17` Medium bots, immediate removal + queued count `>= 1` on boundary collision, and capacity preservation in `15..19` after `22 * 0.05s = 1.1s`.
6. **`botManager_initializesAtLeast75PercentAggressivePersonalities` (lines 435–448)**
   - Line 445 failure message string still mentions `"(15/20)"`, while the assertion `aggressiveCount * 4 >= bots.size * 3` dynamically checks `13/17` (~76.5%).
7. **`hunterBot_prioritizesPlayerWithin900UnitsAndBoostsAtMinPlus4` (lines 451–531)**
   - Line 453 comment still says `// 16 segments` next to `ArenaConfig.MIN_BOOST_SEGMENT_COUNT + 4` (now evaluates to `10 + 4 = 14` segments). Rival bot uses hardcoded 20 segments.
8. **`difficultyLevels_scaleAggressiveBotMixAcrossEasyMediumHard` (lines 595–639)**
   - Asserts exact aggressive bot counts across difficulties: `7` (`EASY` / 14 bots), `13` (`MEDIUM` / 17 bots), `18` (`HARD` / 20 bots).
9. **`difficultyTuning_scalesBotCountsTierSizesFoodAndRespawnDelays` (lines 1390–1411)**
   - Verifies `EASY` (`14` bots, `900` food, Tier 1 `34..42`, Tier 2 `22..28`), `MEDIUM` (`17` bots, `750` food, Tier 1 `50..62`), and `HARD` (`20` bots, `750` food, Tier 1 `75..95`).
10. **`easyHunter_prioritizesEquidistantRivalBotOverPlayer` (lines 1413–1488)**
    - Verifies `BotDifficulty.EASY` (`playerPriorityWeight = 1.20f`) targets an equidistant rival bot over the player (uses 20-segment synthetic snakes).
11. **`playerInitialLengthAndBoostRunway_startsAt20AndLastsOverTwoSeconds` (lines 1490–1509)**
    - Asserts player starts at `20` segments, `MIN_BOOST_SEGMENT_COUNT == 10`, and boost remains active across 2.0s.
12. **Other synthetic test fixtures (`ArenaEngineTest.kt`)**
    - Lines 351–355, 545–567, 869–873 use explicit synthetic bot/snake lengths (`18`, `20`, `22`) independent of `DifficultyTuning`.
    - Line 1176 (`assertEquals(18, challenges.size)`) tests `ChallengeCatalog` size, unrelated to bot count.
