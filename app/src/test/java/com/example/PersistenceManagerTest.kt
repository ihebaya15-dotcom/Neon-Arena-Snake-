package com.example

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.PersistenceManager
import com.example.game.audio.AudioCategory
import com.example.game.audio.MusicTrack
import com.example.game.economy.EconomyManager
import com.example.game.economy.PurchaseValidationResult
import com.example.game.model.BotDifficulty
import com.example.game.model.ChallengeCatalog
import com.example.game.model.DeathReason
import com.example.game.model.EyeStyle
import com.example.game.model.GameResult
import com.example.game.model.SnakeSkins
import com.example.game.model.SparksEconomy
import com.example.game.model.TrailStyle
import com.example.game.model.UiAccentPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PersistenceManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun persistenceManager_savesSparksUnlockedItemsAndHighScoresAcrossInstances() = runBlocking {
        val backingFile = File(tempFolder.root, "neon_snake_test.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore1 = PreferenceDataStoreFactory.create(
            scope = scope1,
            produceFile = { backingFile },
        )
        val manager1 = PersistenceManager(dataStore1, EconomyManager())

        // Initial defaults
        val initial = manager1.getSnapshot()
        assertEquals(SparksEconomy.INITIAL_STARTER_SPARKS, initial.sparksBalance)
        assertEquals(0, initial.bestScore)
        assertEquals(setOf(SnakeSkins.CYBER_CYAN.id), initial.unlockedSkinIds)
        assertFalse(initial.isWhiteHubEnabled)
        assertTrue(initial.isMusicEnabled)
        assertEquals(MusicTrack.NEON_PULSE.id, initial.selectedMusicTrackId)
        assertEquals(MusicTrack.HYPERDRIVE_GRID.id, initial.arenaMusicTrackId)
        assertEquals(MusicTrack.defaultPlaylistIds, initial.playlistTrackIds)
        assertTrue(initial.isPlaylistAutoAdvance)
        assertEquals(1.0f, initial.uiClicksVolume, 0.001f)
        assertEquals(1.0f, initial.gameEventsVolume, 0.001f)
        assertEquals(1.0f, initial.backgroundMusicVolume, 0.001f)

        // Record a match earning Sparks and a new high score
        val matchResult = GameResult(
            finalScore = 1650,
            peakLength = 52,
            survivedSeconds = 60,
            foodEaten = 30,
            eliminationsCount = 3,
            bestRank = 1,
            isNewBest = true,
            deathReason = DeathReason.ARENA_BOUNDARY,
        )
        manager1.recordMatchResult(matchResult, earnedSparks = 75)

        // Purchase a skin and eye style, and update UI accent preset
        val skinPurchase = manager1.purchaseSkin(SnakeSkins.PLASMA_MAGENTA) // 120 sparks
        assertTrue(skinPurchase is PurchaseValidationResult.Valid)

        val eyePurchase = manager1.purchaseEye(EyeStyle.PREDATOR_SLIT) // 90 sparks
        assertTrue(eyePurchase is PurchaseValidationResult.Valid)

        // Attempt purchase exceeding remaining balance (180 + 75 - 120 - 90 = 45 < 190)
        val blockedTrail = manager1.purchaseTrail(TrailStyle.PULSE_RINGS)
        assertTrue(blockedTrail is PurchaseValidationResult.InsufficientFunds)

        manager1.selectAccentPreset(UiAccentPreset.SOLAR_GOLD.id)
        manager1.setSoundMuted(true)
        manager1.setMusicEnabled(false)
        manager1.selectMusicTrack(MusicTrack.HYPERDRIVE_GRID.id)
        manager1.selectArenaMusicTrack(MusicTrack.VOID_HORIZON.id)
        manager1.setPlaylistTrackIds(setOf(MusicTrack.HYPERDRIVE_GRID.id, MusicTrack.VOID_HORIZON.id))
        manager1.setPlaylistAutoAdvance(false)
        manager1.setAudioCategoryVolume(AudioCategory.UI_CLICKS, 0.35f)
        manager1.setAudioCategoryVolume(AudioCategory.GAME_EVENTS, 0.8f)
        manager1.setAudioCategoryVolume(AudioCategory.BACKGROUND_MUSIC, 1.5f) // clamped to 1.0f
        manager1.setAudioCategoryVolume(AudioCategory.BACKGROUND_MUSIC, 0.45f)
        manager1.setHapticsEnabled(false)
        manager1.setWhiteHubEnabled(true)
        manager1.updateHighScore(2100)
        manager1.updateHighScore(900) // Lower score must not overwrite high score

        scope1.cancel()

        // Re-open with a brand-new DataStore & PersistenceManager on the same file to verify offline persistence
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore2 = PreferenceDataStoreFactory.create(
            scope = scope2,
            produceFile = { backingFile },
        )
        val manager2 = PersistenceManager(dataStore2, EconomyManager())

        val reloaded = manager2.getSnapshot()
        assertEquals(45, reloaded.sparksBalance)
        assertEquals(SparksEconomy.INITIAL_STARTER_SPARKS + 75, reloaded.totalSparksEarned)
        assertEquals(2100, reloaded.bestScore)
        assertEquals(1, reloaded.totalMatches)
        assertEquals(3, reloaded.totalEliminations)
        assertEquals(1, reloaded.bestRank)
        assertTrue(SnakeSkins.PLASMA_MAGENTA.id in reloaded.unlockedSkinIds)
        assertTrue(EyeStyle.PREDATOR_SLIT.id in reloaded.unlockedEyeIds)
        assertFalse(TrailStyle.PULSE_RINGS.id in reloaded.unlockedTrailIds)
        assertEquals(SnakeSkins.PLASMA_MAGENTA.id, reloaded.equippedSkinId)
        assertEquals(EyeStyle.PREDATOR_SLIT.id, reloaded.equippedEyeId)
        assertEquals(UiAccentPreset.SOLAR_GOLD.id, reloaded.accentPresetId)
        assertTrue(reloaded.isSoundMuted)
        assertFalse(reloaded.isMusicEnabled)
        assertEquals(MusicTrack.HYPERDRIVE_GRID.id, reloaded.selectedMusicTrackId)
        assertEquals(MusicTrack.HYPERDRIVE_GRID, reloaded.selectedMusicTrack)
        assertEquals(MusicTrack.VOID_HORIZON.id, reloaded.arenaMusicTrackId)
        assertEquals(MusicTrack.VOID_HORIZON, reloaded.arenaMusicTrack)
        assertEquals(setOf(MusicTrack.HYPERDRIVE_GRID.id, MusicTrack.VOID_HORIZON.id), reloaded.playlistTrackIds)
        assertFalse(reloaded.isPlaylistAutoAdvance)
        assertEquals(0.35f, reloaded.uiClicksVolume, 0.001f)
        assertEquals(0.8f, reloaded.gameEventsVolume, 0.001f)
        assertEquals(0.45f, reloaded.backgroundMusicVolume, 0.001f)
        assertFalse(reloaded.isHapticsEnabled)
        assertTrue(reloaded.isWhiteHubEnabled)

        scope2.cancel()
    }

    @Test
    fun persistenceManager_tracksPerDifficultySurvivalBoostersAndOneTimeChallengeClaims() = runBlocking {
        val backingFile = File(tempFolder.root, "neon_snake_challenges_test.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore1 = PreferenceDataStoreFactory.create(
            scope = scope1,
            produceFile = { backingFile },
        )
        val manager1 = PersistenceManager(dataStore1, EconomyManager())

        // Complete EASY 30s survival and creative milestones across matches
        manager1.recordMatchResult(
            GameResult(
                finalScore = 900,
                peakLength = 48,
                survivedSeconds = 35,
                foodEaten = 25,
                eliminationsCount = 3,
                bestRank = 2,
                isNewBest = true,
                deathReason = DeathReason.ARENA_BOUNDARY,
                difficulty = BotDifficulty.EASY,
                boostersCollected = 2,
                lootOrbsEaten = 7,
                boostSecondsUsed = 11,
                collectedBoosterTypeNames = setOf("MAGNET", "SCORE_2X"),
                boostEliminationsCount = 1,
                doubleKillCombosCount = 1,
                pacifistSurvivalSeconds = 20,
            ),
            earnedSparks = 40,
        )
        manager1.recordMatchResult(
            GameResult(
                finalScore = 1400,
                peakLength = 36,
                survivedSeconds = 65,
                foodEaten = 18,
                eliminationsCount = 0,
                bestRank = 1,
                isNewBest = true,
                deathReason = DeathReason.ENEMY_BODY_COLLISION,
                difficulty = BotDifficulty.HARD,
                boostersCollected = 1,
                lootOrbsEaten = 4,
                boostSecondsUsed = 6,
                collectedBoosterTypeNames = setOf("FREE_TURBO"),
                boostEliminationsCount = 0,
                doubleKillCombosCount = 0,
                pacifistSurvivalSeconds = 65,
            ),
            earnedSparks = 55,
        )

        val easyChallenge = ChallengeCatalog.findById("ch_survive_easy_30")!!
        val awardedFirst = manager1.claimChallengeReward(easyChallenge.id)
        assertEquals(easyChallenge.rewardSparks, awardedFirst)

        val doubleKillChallenge = ChallengeCatalog.findById("ch_double_kill_window")!!
        val awardedDoubleKill = manager1.claimChallengeReward(doubleKillChallenge.id)
        assertEquals(doubleKillChallenge.rewardSparks, awardedDoubleKill)

        // Duplicate claim must award 0
        val awardedDuplicate = manager1.claimChallengeReward(easyChallenge.id)
        assertEquals(0, awardedDuplicate)

        // Uncompleted challenge (90s Hard survival) must award 0
        assertEquals(0, manager1.claimChallengeReward("ch_survive_hard_90"))

        scope1.cancel()

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore2 = PreferenceDataStoreFactory.create(
            scope = scope2,
            produceFile = { backingFile },
        )
        val manager2 = PersistenceManager(dataStore2, EconomyManager())
        val reloaded = manager2.getSnapshot()

        assertEquals(35, reloaded.bestSurvivalEasySec)
        assertEquals(0, reloaded.bestSurvivalMediumSec)
        assertEquals(65, reloaded.bestSurvivalHardSec)
        assertEquals(48, reloaded.bestPeakLength)
        assertEquals(3, reloaded.bestMatchEliminations)
        assertEquals(3, reloaded.totalBoostersCollected)
        assertEquals(11, reloaded.totalLootOrbsEaten)
        assertEquals(17, reloaded.totalBoostSecondsUsed)
        assertEquals(setOf("MAGNET", "SCORE_2X", "FREE_TURBO"), reloaded.collectedBoosterTypes)
        assertEquals(65, reloaded.bestPacifistSurvivalSec)
        assertEquals(1, reloaded.totalBoostEliminations)
        assertEquals(1, reloaded.totalDoubleKillCombos)
        assertEquals(2, reloaded.allModesThirtySecCount)
        assertTrue(easyChallenge.id in reloaded.claimedChallengeIds)
        assertTrue(doubleKillChallenge.id in reloaded.claimedChallengeIds)
        assertEquals(
            SparksEconomy.INITIAL_STARTER_SPARKS + 40 + 55 + easyChallenge.rewardSparks + doubleKillChallenge.rewardSparks,
            reloaded.sparksBalance,
        )

        scope2.cancel()
    }

    @Test
    fun persistenceManager_selectingSceneTrackDoesNotReAddRemovedPlaylistTrack() = runBlocking {
        val backingFile = File(tempFolder.root, "neon_snake_playlist_decouple_test.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { backingFile },
        )
        val manager = PersistenceManager(dataStore, EconomyManager())

        manager.setPlaylistTrackIds(setOf(MusicTrack.NEON_PULSE.id))
        manager.selectMusicTrack(MusicTrack.HYPERDRIVE_GRID.id)
        manager.selectArenaMusicTrack(MusicTrack.VOID_HORIZON.id)

        val snapshot = manager.getSnapshot()
        assertEquals(MusicTrack.HYPERDRIVE_GRID, snapshot.selectedMusicTrack)
        assertEquals(MusicTrack.VOID_HORIZON, snapshot.arenaMusicTrack)
        assertEquals(setOf(MusicTrack.NEON_PULSE.id), snapshot.playlistTrackIds)

        scope.cancel()
    }

    @Test
    fun persistenceManager_persistsTwinTailUnlockAndEquipAcrossRestarts() = runBlocking {
        val backingFile = File(tempFolder.root, "neon_snake_twin_tail_test.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore1 = PreferenceDataStoreFactory.create(
            scope = scope1,
            produceFile = { backingFile },
        )
        val manager1 = PersistenceManager(dataStore1, EconomyManager())

        // Earn enough Sparks to unlock TWIN_TAIL (180 starter + 220 earned = 400 >= 360)
        manager1.recordMatchResult(
            GameResult(
                finalScore = 1200,
                peakLength = 42,
                survivedSeconds = 80,
                foodEaten = 24,
                eliminationsCount = 4,
                bestRank = 1,
                isNewBest = true,
                deathReason = DeathReason.ARENA_BOUNDARY,
            ),
            earnedSparks = 220,
        )
        val purchase = manager1.purchaseTrail(TrailStyle.TWIN_TAIL)
        assertTrue(purchase is PurchaseValidationResult.Valid)
        manager1.equipTrail(TrailStyle.TWIN_TAIL.id)

        scope1.cancel()
        scope1.coroutineContext[kotlinx.coroutines.Job]?.join()

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore2 = PreferenceDataStoreFactory.create(
            scope = scope2,
            produceFile = { backingFile },
        )
        val manager2 = PersistenceManager(dataStore2, EconomyManager())
        val reloaded = manager2.getSnapshot()

        assertEquals(40, reloaded.sparksBalance)
        assertTrue(TrailStyle.TWIN_TAIL.id in reloaded.unlockedTrailIds)
        assertEquals(TrailStyle.TWIN_TAIL, reloaded.equippedTrail)
        assertEquals(17, reloaded.totalCatalogItemsCount)

        scope2.cancel()
    }
}
