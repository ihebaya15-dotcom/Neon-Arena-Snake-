package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.game.audio.AudioCategory
import com.example.game.audio.AudioSettingsManager
import com.example.game.audio.AudioSettingsStorage
import com.example.game.audio.MusicTrack
import com.example.game.economy.EconomyManager
import com.example.game.economy.PurchaseValidationResult
import com.example.game.model.BotDifficulty
import com.example.game.model.ChallengeCatalog
import com.example.game.model.EyeStyle
import com.example.game.model.GameResult
import com.example.game.model.PlayerProgress
import com.example.game.model.SnakeSkin
import com.example.game.model.SnakeSkins
import com.example.game.model.SparksEconomy
import com.example.game.model.TrailStyle
import com.example.game.model.UiAccentPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.neonSnakePreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "neon_snake_progress",
)

/**
 * Offline-first local persistence layer backed by Jetpack DataStore Preferences.
 *
 * Manages durable on-device storage for:
 * - Earned & spendable Neon Sparks currency
 * - Unlocked & equipped customization items (skins/colors, trails, eyes, UI accent sync)
 * - High scores and lifetime arena statistics
 */
class PersistenceManager(
    private val dataStore: DataStore<Preferences>,
    private val economyManager: EconomyManager = EconomyManager(),
) : AudioSettingsStorage {
    constructor(
        context: Context,
        economyManager: EconomyManager = EconomyManager(),
    ) : this(
        dataStore = context.applicationContext.neonSnakePreferencesDataStore,
        economyManager = economyManager,
    )

    val progressFlow: Flow<PlayerProgress> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> mapPreferencesToProgress(prefs) }

    suspend fun getSnapshot(): PlayerProgress = progressFlow.first()

    suspend fun addSparks(amount: Int) {
        val safeAmount = amount.coerceAtLeast(0)
        if (safeAmount == 0) return
        dataStore.edit { prefs ->
            val currentBalance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            val currentTotalEarned = prefs[KEY_TOTAL_SPARKS_EARNED] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            prefs[KEY_SPARKS_BALANCE] = currentBalance + safeAmount
            prefs[KEY_TOTAL_SPARKS_EARNED] = currentTotalEarned + safeAmount
        }
    }

    suspend fun updateHighScore(score: Int) {
        val safeScore = score.coerceAtLeast(0)
        dataStore.edit { prefs ->
            val currentBest = prefs[KEY_BEST_SCORE] ?: 0
            if (safeScore > currentBest) {
                prefs[KEY_BEST_SCORE] = safeScore
            }
        }
    }

    suspend fun equipSkin(skinId: String) {
        dataStore.edit { prefs ->
            val unlocked = (prefs[KEY_UNLOCKED_SKINS] ?: emptySet()) + SnakeSkins.CYBER_CYAN.id
            if (skinId in unlocked) {
                prefs[KEY_EQUIPPED_SKIN] = skinId
            }
        }
    }

    suspend fun equipTrail(trailId: String) {
        dataStore.edit { prefs ->
            val unlocked = (prefs[KEY_UNLOCKED_TRAILS] ?: emptySet()) + TrailStyle.CLASSIC_GLOW.id
            if (trailId in unlocked) {
                prefs[KEY_EQUIPPED_TRAIL] = trailId
            }
        }
    }

    suspend fun equipEye(eyeId: String) {
        dataStore.edit { prefs ->
            val unlocked = (prefs[KEY_UNLOCKED_EYES] ?: emptySet()) + EyeStyle.CYBER_ROUND.id
            if (eyeId in unlocked) {
                prefs[KEY_EQUIPPED_EYE] = eyeId
            }
        }
    }

    suspend fun selectAccentPreset(presetId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_ACCENT_PRESET] = UiAccentPreset.byId(presetId).id
        }
    }

    override suspend fun setSoundMuted(muted: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUND_MUTED] = muted
        }
    }

    override suspend fun setMusicEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_MUSIC_ENABLED] = enabled
        }
    }

    override suspend fun selectMusicTrack(trackId: String) {
        dataStore.edit { prefs ->
            val resolvedId = MusicTrack.byId(trackId).id
            prefs[KEY_SELECTED_MUSIC_TRACK] = resolvedId
            val currentPlaylist = prefs[KEY_PLAYLIST_TRACKS] ?: MusicTrack.defaultPlaylistIds
            prefs[KEY_PLAYLIST_TRACKS] = currentPlaylist + resolvedId
        }
    }

    suspend fun selectArenaMusicTrack(trackId: String) {
        dataStore.edit { prefs ->
            val resolvedId = MusicTrack.byId(trackId).id
            prefs[KEY_ARENA_MUSIC_TRACK] = resolvedId
            val currentPlaylist = prefs[KEY_PLAYLIST_TRACKS] ?: MusicTrack.defaultPlaylistIds
            prefs[KEY_PLAYLIST_TRACKS] = currentPlaylist + resolvedId
        }
    }

    suspend fun setPlaylistTrackIds(trackIds: Set<String>) {
        val valid = trackIds.filter { candidate -> MusicTrack.entries.any { it.id == candidate } }.toSet()
        val nonEmpty = valid.ifEmpty { setOf(MusicTrack.NEON_PULSE.id) }
        dataStore.edit { prefs ->
            prefs[KEY_PLAYLIST_TRACKS] = nonEmpty
        }
    }

    suspend fun setPlaylistAutoAdvance(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_PLAYLIST_AUTO_ADVANCE] = enabled
        }
    }

    override suspend fun setAudioCategoryVolume(category: AudioCategory, volume: Float) {
        val clamped = AudioSettingsManager.clampVolume(volume)
        dataStore.edit { prefs ->
            prefs[preferenceKeyFor(category)] = clamped
        }
    }

    override suspend fun setAudioCategoryVolumes(
        uiClicksVolume: Float,
        gameEventsVolume: Float,
        backgroundMusicVolume: Float,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_UI_CLICKS_VOLUME] = AudioSettingsManager.clampVolume(uiClicksVolume)
            prefs[KEY_GAME_EVENTS_VOLUME] = AudioSettingsManager.clampVolume(gameEventsVolume)
            prefs[KEY_BACKGROUND_MUSIC_VOLUME] = AudioSettingsManager.clampVolume(backgroundMusicVolume)
        }
    }

    private fun preferenceKeyFor(category: AudioCategory): Preferences.Key<Float> = when (category) {
        AudioCategory.UI_CLICKS -> KEY_UI_CLICKS_VOLUME
        AudioCategory.GAME_EVENTS -> KEY_GAME_EVENTS_VOLUME
        AudioCategory.BACKGROUND_MUSIC -> KEY_BACKGROUND_MUSIC_VOLUME
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAPTICS_ENABLED] = enabled
        }
    }

    suspend fun setWhiteHubEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_WHITE_HUB_ENABLED] = enabled
        }
    }

    suspend fun purchaseSkin(skin: SnakeSkin): PurchaseValidationResult {
        var result: PurchaseValidationResult = PurchaseValidationResult.InvalidCost(skin.id, skin.priceSparks)
        dataStore.edit { prefs ->
            val unlocked = (prefs[KEY_UNLOCKED_SKINS] ?: emptySet()) + SnakeSkins.CYBER_CYAN.id
            val balance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            val validation = economyManager.validatePurchase(
                itemId = skin.id,
                priceSparks = skin.priceSparks,
                isAlreadyOwned = skin.id in unlocked,
                currentBalance = balance,
            )
            result = validation
            when (validation) {
                is PurchaseValidationResult.AlreadyOwned -> {
                    prefs[KEY_EQUIPPED_SKIN] = skin.id
                }
                is PurchaseValidationResult.Valid -> {
                    prefs[KEY_SPARKS_BALANCE] = validation.remainingBalance
                    prefs[KEY_UNLOCKED_SKINS] = unlocked + skin.id
                    prefs[KEY_EQUIPPED_SKIN] = skin.id
                }
                is PurchaseValidationResult.InsufficientFunds,
                is PurchaseValidationResult.InvalidCost -> Unit
            }
        }
        return result
    }

    suspend fun purchaseTrail(trail: TrailStyle): PurchaseValidationResult {
        var result: PurchaseValidationResult = PurchaseValidationResult.InvalidCost(trail.id, trail.priceSparks)
        dataStore.edit { prefs ->
            val unlocked = (prefs[KEY_UNLOCKED_TRAILS] ?: emptySet()) + TrailStyle.CLASSIC_GLOW.id
            val balance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            val validation = economyManager.validatePurchase(
                itemId = trail.id,
                priceSparks = trail.priceSparks,
                isAlreadyOwned = trail.id in unlocked,
                currentBalance = balance,
            )
            result = validation
            when (validation) {
                is PurchaseValidationResult.AlreadyOwned -> {
                    prefs[KEY_EQUIPPED_TRAIL] = trail.id
                }
                is PurchaseValidationResult.Valid -> {
                    prefs[KEY_SPARKS_BALANCE] = validation.remainingBalance
                    prefs[KEY_UNLOCKED_TRAILS] = unlocked + trail.id
                    prefs[KEY_EQUIPPED_TRAIL] = trail.id
                }
                is PurchaseValidationResult.InsufficientFunds,
                is PurchaseValidationResult.InvalidCost -> Unit
            }
        }
        return result
    }

    suspend fun purchaseEye(eye: EyeStyle): PurchaseValidationResult {
        var result: PurchaseValidationResult = PurchaseValidationResult.InvalidCost(eye.id, eye.priceSparks)
        dataStore.edit { prefs ->
            val unlocked = (prefs[KEY_UNLOCKED_EYES] ?: emptySet()) + EyeStyle.CYBER_ROUND.id
            val balance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            val validation = economyManager.validatePurchase(
                itemId = eye.id,
                priceSparks = eye.priceSparks,
                isAlreadyOwned = eye.id in unlocked,
                currentBalance = balance,
            )
            result = validation
            when (validation) {
                is PurchaseValidationResult.AlreadyOwned -> {
                    prefs[KEY_EQUIPPED_EYE] = eye.id
                }
                is PurchaseValidationResult.Valid -> {
                    prefs[KEY_SPARKS_BALANCE] = validation.remainingBalance
                    prefs[KEY_UNLOCKED_EYES] = unlocked + eye.id
                    prefs[KEY_EQUIPPED_EYE] = eye.id
                }
                is PurchaseValidationResult.InsufficientFunds,
                is PurchaseValidationResult.InvalidCost -> Unit
            }
        }
        return result
    }

    suspend fun recordMatchResult(result: GameResult, earnedSparks: Int) {
        val safeEarned = earnedSparks.coerceAtLeast(0)
        dataStore.edit { prefs ->
            val prevBalance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            val prevTotalEarned = prefs[KEY_TOTAL_SPARKS_EARNED] ?: SparksEconomy.INITIAL_STARTER_SPARKS
            val prevBest = prefs[KEY_BEST_SCORE] ?: 0
            val prevMatches = prefs[KEY_TOTAL_MATCHES] ?: 0
            val prevKills = prefs[KEY_TOTAL_ELIMINATIONS] ?: 0
            val prevFood = prefs[KEY_TOTAL_FOOD_EATEN] ?: 0
            val prevRank = prefs[KEY_BEST_RANK] ?: 0
            val prevPeakLength = prefs[KEY_BEST_PEAK_LENGTH] ?: 0
            val prevMatchKills = prefs[KEY_BEST_MATCH_KILLS] ?: 0
            val prevBoosters = prefs[KEY_TOTAL_BOOSTERS] ?: 0
            val prevLootOrbs = prefs[KEY_TOTAL_LOOT_ORBS] ?: 0
            val prevBoostSec = prefs[KEY_TOTAL_BOOST_SECONDS] ?: 0
            val prevBoosterTypes = prefs[KEY_COLLECTED_BOOSTER_TYPES] ?: emptySet()
            val prevPacifist = prefs[KEY_BEST_PACIFIST_SURVIVAL] ?: 0
            val prevBoostKills = prefs[KEY_TOTAL_BOOST_ELIMINATIONS] ?: 0
            val prevDoubleKills = prefs[KEY_TOTAL_DOUBLE_KILL_COMBOS] ?: 0

            val matchPacifistSec = maxOf(
                result.pacifistSurvivalSeconds,
                if (result.eliminationsCount == 0) result.survivedSeconds else 0,
            )

            prefs[KEY_SPARKS_BALANCE] = prevBalance + safeEarned
            prefs[KEY_TOTAL_SPARKS_EARNED] = prevTotalEarned + safeEarned
            prefs[KEY_BEST_SCORE] = maxOf(prevBest, result.finalScore)
            prefs[KEY_TOTAL_MATCHES] = prevMatches + 1
            prefs[KEY_TOTAL_ELIMINATIONS] = prevKills + result.eliminationsCount
            prefs[KEY_TOTAL_FOOD_EATEN] = prevFood + result.foodEaten
            prefs[KEY_BEST_RANK] = if (prevRank == 0) result.bestRank else minOf(prevRank, result.bestRank)
            prefs[KEY_BEST_PEAK_LENGTH] = maxOf(prevPeakLength, result.peakLength)
            prefs[KEY_BEST_MATCH_KILLS] = maxOf(prevMatchKills, result.eliminationsCount)
            prefs[KEY_TOTAL_BOOSTERS] = prevBoosters + result.boostersCollected.coerceAtLeast(0)
            prefs[KEY_TOTAL_LOOT_ORBS] = prevLootOrbs + result.lootOrbsEaten.coerceAtLeast(0)
            prefs[KEY_TOTAL_BOOST_SECONDS] = prevBoostSec + result.boostSecondsUsed.coerceAtLeast(0)
            prefs[KEY_COLLECTED_BOOSTER_TYPES] = prevBoosterTypes + result.collectedBoosterTypeNames
            prefs[KEY_BEST_PACIFIST_SURVIVAL] = maxOf(prevPacifist, matchPacifistSec)
            prefs[KEY_TOTAL_BOOST_ELIMINATIONS] = prevBoostKills + result.boostEliminationsCount.coerceAtLeast(0)
            prefs[KEY_TOTAL_DOUBLE_KILL_COMBOS] = prevDoubleKills + result.doubleKillCombosCount.coerceAtLeast(0)

            when (result.difficulty) {
                BotDifficulty.EASY -> {
                    val prevEasy = prefs[KEY_BEST_SURVIVAL_EASY] ?: 0
                    prefs[KEY_BEST_SURVIVAL_EASY] = maxOf(prevEasy, result.survivedSeconds)
                }
                BotDifficulty.MEDIUM -> {
                    val prevMedium = prefs[KEY_BEST_SURVIVAL_MEDIUM] ?: 0
                    prefs[KEY_BEST_SURVIVAL_MEDIUM] = maxOf(prevMedium, result.survivedSeconds)
                }
                BotDifficulty.HARD -> {
                    val prevHard = prefs[KEY_BEST_SURVIVAL_HARD] ?: 0
                    prefs[KEY_BEST_SURVIVAL_HARD] = maxOf(prevHard, result.survivedSeconds)
                }
            }
        }
    }

    suspend fun claimChallengeReward(challengeId: String): Int {
        val challenge = ChallengeCatalog.findById(challengeId) ?: return 0
        var awardedSparks = 0
        dataStore.edit { prefs ->
            val currentProgress = mapPreferencesToProgress(prefs)
            val status = ChallengeCatalog.evaluateOne(challenge, currentProgress)
            if (status.isClaimable) {
                val prevBalance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS
                val prevTotalEarned = prefs[KEY_TOTAL_SPARKS_EARNED] ?: SparksEconomy.INITIAL_STARTER_SPARKS
                val prevClaimed = prefs[KEY_CLAIMED_CHALLENGES] ?: emptySet()
                prefs[KEY_SPARKS_BALANCE] = prevBalance + challenge.rewardSparks
                prefs[KEY_TOTAL_SPARKS_EARNED] = prevTotalEarned + challenge.rewardSparks
                prefs[KEY_CLAIMED_CHALLENGES] = prevClaimed + challenge.id
                awardedSparks = challenge.rewardSparks
            }
        }
        return awardedSparks
    }

    suspend fun clearAll() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private fun mapPreferencesToProgress(prefs: Preferences): PlayerProgress {
        val unlockedSkins = (prefs[KEY_UNLOCKED_SKINS] ?: emptySet()) + SnakeSkins.CYBER_CYAN.id
        val unlockedTrails = (prefs[KEY_UNLOCKED_TRAILS] ?: emptySet()) + TrailStyle.CLASSIC_GLOW.id
        val unlockedEyes = (prefs[KEY_UNLOCKED_EYES] ?: emptySet()) + EyeStyle.CYBER_ROUND.id

        val rawEquippedSkin = prefs[KEY_EQUIPPED_SKIN] ?: SnakeSkins.CYBER_CYAN.id
        val rawEquippedTrail = prefs[KEY_EQUIPPED_TRAIL] ?: TrailStyle.CLASSIC_GLOW.id
        val rawEquippedEye = prefs[KEY_EQUIPPED_EYE] ?: EyeStyle.CYBER_ROUND.id

        return PlayerProgress(
            sparksBalance = prefs[KEY_SPARKS_BALANCE] ?: SparksEconomy.INITIAL_STARTER_SPARKS,
            totalSparksEarned = prefs[KEY_TOTAL_SPARKS_EARNED] ?: SparksEconomy.INITIAL_STARTER_SPARKS,
            unlockedSkinIds = unlockedSkins,
            unlockedTrailIds = unlockedTrails,
            unlockedEyeIds = unlockedEyes,
            equippedSkinId = if (rawEquippedSkin in unlockedSkins) rawEquippedSkin else SnakeSkins.CYBER_CYAN.id,
            equippedTrailId = if (rawEquippedTrail in unlockedTrails) rawEquippedTrail else TrailStyle.CLASSIC_GLOW.id,
            equippedEyeId = if (rawEquippedEye in unlockedEyes) rawEquippedEye else EyeStyle.CYBER_ROUND.id,
            accentPresetId = prefs[KEY_ACCENT_PRESET] ?: UiAccentPreset.SYNC_WITH_SKIN.id,
            bestScore = prefs[KEY_BEST_SCORE] ?: 0,
            totalMatches = prefs[KEY_TOTAL_MATCHES] ?: 0,
            totalEliminations = prefs[KEY_TOTAL_ELIMINATIONS] ?: 0,
            totalFoodEaten = prefs[KEY_TOTAL_FOOD_EATEN] ?: 0,
            bestRank = prefs[KEY_BEST_RANK] ?: 0,
            bestSurvivalEasySec = prefs[KEY_BEST_SURVIVAL_EASY] ?: 0,
            bestSurvivalMediumSec = prefs[KEY_BEST_SURVIVAL_MEDIUM] ?: 0,
            bestSurvivalHardSec = prefs[KEY_BEST_SURVIVAL_HARD] ?: 0,
            bestPeakLength = prefs[KEY_BEST_PEAK_LENGTH] ?: 0,
            bestMatchEliminations = prefs[KEY_BEST_MATCH_KILLS] ?: 0,
            totalBoostersCollected = prefs[KEY_TOTAL_BOOSTERS] ?: 0,
            totalLootOrbsEaten = prefs[KEY_TOTAL_LOOT_ORBS] ?: 0,
            totalBoostSecondsUsed = prefs[KEY_TOTAL_BOOST_SECONDS] ?: 0,
            collectedBoosterTypes = prefs[KEY_COLLECTED_BOOSTER_TYPES] ?: emptySet(),
            bestPacifistSurvivalSec = prefs[KEY_BEST_PACIFIST_SURVIVAL] ?: 0,
            totalBoostEliminations = prefs[KEY_TOTAL_BOOST_ELIMINATIONS] ?: 0,
            totalDoubleKillCombos = prefs[KEY_TOTAL_DOUBLE_KILL_COMBOS] ?: 0,
            claimedChallengeIds = prefs[KEY_CLAIMED_CHALLENGES] ?: emptySet(),
            isSoundMuted = prefs[KEY_SOUND_MUTED] ?: false,
            isMusicEnabled = prefs[KEY_MUSIC_ENABLED] ?: true,
            selectedMusicTrackId = MusicTrack.byId(
                prefs[KEY_SELECTED_MUSIC_TRACK] ?: MusicTrack.NEON_PULSE.id,
            ).id,
            arenaMusicTrackId = MusicTrack.byId(
                prefs[KEY_ARENA_MUSIC_TRACK] ?: MusicTrack.HYPERDRIVE_GRID.id,
            ).id,
            playlistTrackIds = (prefs[KEY_PLAYLIST_TRACKS] ?: MusicTrack.defaultPlaylistIds)
                .filter { candidate -> MusicTrack.entries.any { it.id == candidate } }
                .toSet()
                .ifEmpty { MusicTrack.defaultPlaylistIds },
            isPlaylistAutoAdvance = prefs[KEY_PLAYLIST_AUTO_ADVANCE] ?: true,
            uiClicksVolume = AudioSettingsManager.clampVolume(
                prefs[KEY_UI_CLICKS_VOLUME] ?: AudioSettingsManager.DEFAULT_VOLUME,
            ),
            gameEventsVolume = AudioSettingsManager.clampVolume(
                prefs[KEY_GAME_EVENTS_VOLUME] ?: AudioSettingsManager.DEFAULT_VOLUME,
            ),
            backgroundMusicVolume = AudioSettingsManager.clampVolume(
                prefs[KEY_BACKGROUND_MUSIC_VOLUME] ?: AudioSettingsManager.DEFAULT_VOLUME,
            ),
            isHapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: true,
            isWhiteHubEnabled = prefs[KEY_WHITE_HUB_ENABLED] ?: false,
        )
    }

    private companion object {
        val KEY_SPARKS_BALANCE = intPreferencesKey("sparks_balance")
        val KEY_TOTAL_SPARKS_EARNED = intPreferencesKey("total_sparks_earned")
        val KEY_UNLOCKED_SKINS = stringSetPreferencesKey("unlocked_skins")
        val KEY_UNLOCKED_TRAILS = stringSetPreferencesKey("unlocked_trails")
        val KEY_UNLOCKED_EYES = stringSetPreferencesKey("unlocked_eyes")
        val KEY_EQUIPPED_SKIN = stringPreferencesKey("equipped_skin")
        val KEY_EQUIPPED_TRAIL = stringPreferencesKey("equipped_trail")
        val KEY_EQUIPPED_EYE = stringPreferencesKey("equipped_eye")
        val KEY_ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val KEY_BEST_SCORE = intPreferencesKey("best_score")
        val KEY_TOTAL_MATCHES = intPreferencesKey("total_matches")
        val KEY_TOTAL_ELIMINATIONS = intPreferencesKey("total_eliminations")
        val KEY_TOTAL_FOOD_EATEN = intPreferencesKey("total_food_eaten")
        val KEY_BEST_RANK = intPreferencesKey("best_rank")
        val KEY_BEST_SURVIVAL_EASY = intPreferencesKey("best_survival_easy")
        val KEY_BEST_SURVIVAL_MEDIUM = intPreferencesKey("best_survival_medium")
        val KEY_BEST_SURVIVAL_HARD = intPreferencesKey("best_survival_hard")
        val KEY_BEST_PEAK_LENGTH = intPreferencesKey("best_peak_length")
        val KEY_BEST_MATCH_KILLS = intPreferencesKey("best_match_kills")
        val KEY_TOTAL_BOOSTERS = intPreferencesKey("total_boosters")
        val KEY_TOTAL_LOOT_ORBS = intPreferencesKey("total_loot_orbs")
        val KEY_TOTAL_BOOST_SECONDS = intPreferencesKey("total_boost_seconds")
        val KEY_COLLECTED_BOOSTER_TYPES = stringSetPreferencesKey("collected_booster_types")
        val KEY_BEST_PACIFIST_SURVIVAL = intPreferencesKey("best_pacifist_survival")
        val KEY_TOTAL_BOOST_ELIMINATIONS = intPreferencesKey("total_boost_eliminations")
        val KEY_TOTAL_DOUBLE_KILL_COMBOS = intPreferencesKey("total_double_kill_combos")
        val KEY_CLAIMED_CHALLENGES = stringSetPreferencesKey("claimed_challenges")
        val KEY_SOUND_MUTED = booleanPreferencesKey("sound_muted")
        val KEY_MUSIC_ENABLED = booleanPreferencesKey("music_enabled")
        val KEY_SELECTED_MUSIC_TRACK = stringPreferencesKey("selected_music_track")
        val KEY_ARENA_MUSIC_TRACK = stringPreferencesKey("arena_music_track")
        val KEY_PLAYLIST_TRACKS = stringSetPreferencesKey("playlist_tracks")
        val KEY_PLAYLIST_AUTO_ADVANCE = booleanPreferencesKey("playlist_auto_advance")
        val KEY_UI_CLICKS_VOLUME = floatPreferencesKey("audio_ui_clicks_volume")
        val KEY_GAME_EVENTS_VOLUME = floatPreferencesKey("audio_game_events_volume")
        val KEY_BACKGROUND_MUSIC_VOLUME = floatPreferencesKey("audio_background_music_volume")
        val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val KEY_WHITE_HUB_ENABLED = booleanPreferencesKey("white_hub_enabled")
    }
}
