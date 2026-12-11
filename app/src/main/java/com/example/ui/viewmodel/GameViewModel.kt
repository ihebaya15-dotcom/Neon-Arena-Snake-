package com.example.ui.viewmodel

import androidx.annotation.StringRes
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PersistenceManager
import com.example.game.audio.AudioCategory
import com.example.game.audio.AudioScene
import com.example.game.audio.AudioSettingsManager
import com.example.game.audio.AudioVolumeSink
import com.example.game.audio.BackgroundMusicController
import com.example.game.audio.MusicTrack
import com.example.game.audio.SoundCue
import com.example.game.audio.SoundManager
import com.example.game.audio.SoundPlayer
import com.example.game.economy.EconomyManager
import com.example.game.economy.PurchaseValidationResult
import com.example.game.engine.ArenaEngine
import com.example.game.engine.EngineStepOutcome
import com.example.game.model.ArenaHudSnapshot
import com.example.game.model.BotDifficulty
import com.example.game.model.ChallengeCatalog
import com.example.game.model.EyeStyle
import com.example.game.model.GamePhase
import com.example.game.model.HubSection
import com.example.game.model.PlayerProgress
import com.example.game.model.SnakeSkin
import com.example.game.model.StoreCategory
import com.example.game.model.TrailStyle
import com.example.game.model.UiAccentPreset
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class HapticCue {
    LIGHT,
    STRONG,
}

data class StoreValidationFeedback(
    val itemId: String,
    val requiredSparks: Int,
    val currentBalance: Int,
    val missingSparks: Int,
)

data class StorePurchaseSuccess(
    val eventId: Long,
    val itemId: String,
    val category: StoreCategory,
    val itemName: String? = null,
    @StringRes val itemNameResId: Int? = null,
    val paidSparks: Int,
    val remainingBalance: Int,
)

data class GameUiState(
    val phase: GamePhase = GamePhase.Lobby,
    val activeHubSection: HubSection = HubSection.PLAY,
    val activeStoreCategory: StoreCategory = StoreCategory.SKINS,
    val progress: PlayerProgress = PlayerProgress(),
    val selectedDifficulty: BotDifficulty = BotDifficulty.MEDIUM,
    val isDifficultyOverlayVisible: Boolean = false,
    val isSettingsOverlayVisible: Boolean = false,
    val storeValidationFeedback: StoreValidationFeedback? = null,
    val storePurchaseSuccess: StorePurchaseSuccess? = null,
    val hudSnapshot: ArenaHudSnapshot = ArenaHudSnapshot(),
) {
    val selectedSkin: SnakeSkin get() = progress.equippedSkin
    val selectedTrail: TrailStyle get() = progress.equippedTrail
    val selectedEye: EyeStyle get() = progress.equippedEye
    val coordinatedAccentColor: Color get() = progress.coordinatedAccentColor
    val sessionBestScore: Int get() = progress.bestScore
}

class GameViewModel(
    private val persistenceManager: PersistenceManager? = null,
    val economyManager: EconomyManager = EconomyManager(),
    private val soundManager: SoundManager? = null,
    private val soundPlayer: SoundPlayer? = soundManager,
    private val musicController: BackgroundMusicController? = soundManager,
    audioVolumeSink: AudioVolumeSink? = soundManager,
) : ViewModel() {
    val engine: ArenaEngine = ArenaEngine()

    val audioSettingsManager: AudioSettingsManager = AudioSettingsManager(
        storage = persistenceManager,
        volumeSink = audioVolumeSink,
        scope = viewModelScope,
    )

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private val _hapticEvents = MutableSharedFlow<HapticCue>(extraBufferCapacity = 16)
    val hapticEvents: SharedFlow<HapticCue> = _hapticEvents.asSharedFlow()

    // Lightweight frame invalidation tick read inside Canvas draw scope to maintain 60 FPS
    // without recomposing the entire Compose hierarchy on every animation frame.
    val frameTick = mutableLongStateOf(0L)

    private var hudRefreshCounter = 0
    private var lastHudScore = 0
    private var isSecondFingerBoostHeld = false
    private var isIndicatorBoostHeld = false
    private var nextStorePurchaseEventId = 1L
    private val soundCueBuffer = ArrayList<SoundCue>(8)

    init {
        val initialProgress = _uiState.value.progress
        musicController?.setSceneTracks(initialProgress.hubMusicTrack, initialProgress.arenaMusicTrack)
        musicController?.setPlaylist(initialProgress.activePlaylistTracks, initialProgress.isPlaylistAutoAdvance)
        if (persistenceManager != null) {
            viewModelScope.launch {
                persistenceManager.progressFlow.collect { savedProgress ->
                    audioSettingsManager.syncFromProgress(savedProgress)
                    musicController?.setMusicEnabled(savedProgress.isMusicEnabled)
                    musicController?.selectTrack(savedProgress.selectedMusicTrack)
                    musicController?.setSceneTracks(
                        hubTrack = savedProgress.hubMusicTrack,
                        arenaTrack = savedProgress.arenaMusicTrack,
                    )
                    musicController?.setPlaylist(
                        tracks = savedProgress.activePlaylistTracks,
                        autoAdvance = savedProgress.isPlaylistAutoAdvance,
                    )
                    _uiState.update { it.copy(progress = savedProgress) }
                }
            }
        }
    }

    fun toggleSoundMuted() {
        val nextMuted = !_uiState.value.progress.isSoundMuted
        audioSettingsManager.setSoundMuted(nextMuted, persist = false)
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isSoundMuted = nextMuted))
        }
        if (!nextMuted) {
            playUiCue(SoundCue.UI_TAP)
        }
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setSoundMuted(nextMuted) }
        }
    }

    fun toggleMusicEnabled() {
        val nextEnabled = !_uiState.value.progress.isMusicEnabled
        audioSettingsManager.setMusicEnabled(nextEnabled, persist = false)
        musicController?.setMusicEnabled(nextEnabled)
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isMusicEnabled = nextEnabled))
        }
        playUiCue(SoundCue.UI_TAP)
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setMusicEnabled(nextEnabled) }
        }
    }

    fun selectMusicTrack(track: MusicTrack) {
        val prevProgress = _uiState.value.progress
        val needsEnable = !prevProgress.isMusicEnabled
        audioSettingsManager.selectMusicTrack(track, autoEnableIfOff = true, persist = false)
        musicController?.selectTrack(track)
        musicController?.setSceneTracks(track, prevProgress.arenaMusicTrack)
        if (needsEnable) {
            musicController?.setMusicEnabled(true)
        }
        _uiState.update { state ->
            state.copy(
                progress = state.progress.copy(
                    isMusicEnabled = true,
                    selectedMusicTrackId = track.id,
                ),
            )
        }
        playUiCue(SoundCue.UI_TAP)
        if (prevProgress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch {
                if (needsEnable) {
                    pm.setMusicEnabled(true)
                }
                pm.selectMusicTrack(track.id)
            }
        }
    }

    fun selectHubMusicTrack(track: MusicTrack) {
        selectMusicTrack(track)
    }

    fun selectArenaMusicTrack(track: MusicTrack) {
        val prevProgress = _uiState.value.progress
        val needsEnable = !prevProgress.isMusicEnabled
        if (needsEnable) {
            audioSettingsManager.setMusicEnabled(true, persist = false)
            musicController?.setMusicEnabled(true)
        }
        musicController?.setSceneTracks(prevProgress.hubMusicTrack, track)
        _uiState.update { state ->
            state.copy(
                progress = state.progress.copy(
                    isMusicEnabled = true,
                    arenaMusicTrackId = track.id,
                ),
            )
        }
        playUiCue(SoundCue.UI_TAP)
        if (prevProgress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch {
                if (needsEnable) {
                    pm.setMusicEnabled(true)
                }
                pm.selectArenaMusicTrack(track.id)
            }
        }
    }

    fun toggleTrackInPlaylist(track: MusicTrack) {
        val prev = _uiState.value.progress
        val currentIds = prev.playlistTrackIds
        val nextIds = if (track.id in currentIds) {
            if (currentIds.size <= 1) return
            currentIds - track.id
        } else {
            currentIds + track.id
        }
        val nextTracks = MusicTrack.orderedPlaylist(nextIds)
        musicController?.setPlaylist(nextTracks, prev.isPlaylistAutoAdvance)
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(playlistTrackIds = nextIds))
        }
        playUiCue(SoundCue.UI_TAP)
        if (prev.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setPlaylistTrackIds(nextIds) }
        }
    }

    fun togglePlaylistAutoAdvance() {
        val prev = _uiState.value.progress
        val nextAuto = !prev.isPlaylistAutoAdvance
        musicController?.setPlaylist(prev.activePlaylistTracks, nextAuto)
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isPlaylistAutoAdvance = nextAuto))
        }
        playUiCue(SoundCue.UI_TAP)
        if (prev.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setPlaylistAutoAdvance(nextAuto) }
        }
    }

    fun skipToNextTrackForScene(targetScene: AudioScene) {
        val progress = _uiState.value.progress
        val playlist = progress.activePlaylistTracks
        val currentTrack = when (targetScene) {
            AudioScene.HUB -> progress.hubMusicTrack
            AudioScene.ARENA, AudioScene.GAME_OVER -> progress.arenaMusicTrack
        }
        val idx = playlist.indexOf(currentTrack)
        val nextTrack = if (idx < 0) playlist.first() else playlist[(idx + 1) % playlist.size]
        when (targetScene) {
            AudioScene.HUB -> selectHubMusicTrack(nextTrack)
            AudioScene.ARENA, AudioScene.GAME_OVER -> selectArenaMusicTrack(nextTrack)
        }
    }

    fun setAudioCategoryVolume(category: AudioCategory, volume: Float, persist: Boolean = false) {
        val clamped = AudioSettingsManager.clampVolume(volume)
        audioSettingsManager.setVolume(category, clamped, persist = persist)
        _uiState.update { state ->
            val p = state.progress
            val updatedProgress = when (category) {
                AudioCategory.UI_CLICKS -> p.copy(uiClicksVolume = clamped)
                AudioCategory.GAME_EVENTS -> p.copy(gameEventsVolume = clamped)
                AudioCategory.BACKGROUND_MUSIC -> p.copy(backgroundMusicVolume = clamped)
            }
            state.copy(progress = updatedProgress)
        }
    }

    fun commitAudioCategoryVolume(category: AudioCategory) {
        audioSettingsManager.persistVolume(category)
        when (category) {
            AudioCategory.UI_CLICKS -> playUiCue(SoundCue.UI_TAP)
            AudioCategory.GAME_EVENTS -> playUiCue(SoundCue.FOOD_EAT)
            AudioCategory.BACKGROUND_MUSIC -> Unit
        }
    }

    fun resetAudioCategoryVolumes() {
        audioSettingsManager.resetCategoryVolumes(persist = true)
        _uiState.update { state ->
            state.copy(
                progress = state.progress.copy(
                    uiClicksVolume = AudioSettingsManager.DEFAULT_VOLUME,
                    gameEventsVolume = AudioSettingsManager.DEFAULT_VOLUME,
                    backgroundMusicVolume = AudioSettingsManager.DEFAULT_VOLUME,
                ),
            )
        }
        playUiCue(SoundCue.UI_TAP)
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
    }

    fun toggleHapticsEnabled() {
        val nextEnabled = !_uiState.value.progress.isHapticsEnabled
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isHapticsEnabled = nextEnabled))
        }
        playUiCue(SoundCue.UI_TAP)
        if (nextEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setHapticsEnabled(nextEnabled) }
        }
    }

    fun toggleWhiteHubTheme() {
        val nextWhiteHub = !_uiState.value.progress.isWhiteHubEnabled
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isWhiteHubEnabled = nextWhiteHub))
        }
        playUiCue(SoundCue.UI_TAP)
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setWhiteHubEnabled(nextWhiteHub) }
        }
    }

    fun openSettingsOverlay() {
        playUiCue(SoundCue.UI_TAP)
        _uiState.update { it.copy(isSettingsOverlayVisible = true) }
    }

    fun dismissSettingsOverlay() {
        _uiState.update { it.copy(isSettingsOverlayVisible = false) }
    }

    fun selectHubSection(section: HubSection) {
        if (_uiState.value.activeHubSection != section) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update {
            it.copy(
                activeHubSection = section,
                storeValidationFeedback = null,
                storePurchaseSuccess = null,
            )
        }
    }

    fun selectStoreCategory(category: StoreCategory) {
        if (_uiState.value.activeStoreCategory != category) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update {
            it.copy(
                activeStoreCategory = category,
                storeValidationFeedback = null,
                storePurchaseSuccess = null,
            )
        }
    }

    fun dismissStoreValidationFeedback() {
        _uiState.update { it.copy(storeValidationFeedback = null) }
    }

    fun dismissStorePurchaseSuccess() {
        _uiState.update { it.copy(storePurchaseSuccess = null) }
    }

    fun selectSkin(skin: SnakeSkin) {
        val current = _uiState.value.progress
        if (skin.id !in current.unlockedSkinIds) return
        if (current.equippedSkinId != skin.id) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update { state ->
            state.copy(
                progress = state.progress.copy(equippedSkinId = skin.id),
                storeValidationFeedback = null,
            )
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.equipSkin(skin.id) }
        }
    }

    fun selectTrail(trail: TrailStyle) {
        val current = _uiState.value.progress
        if (trail.id !in current.unlockedTrailIds) return
        if (current.equippedTrailId != trail.id) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update { state ->
            state.copy(
                progress = state.progress.copy(equippedTrailId = trail.id),
                storeValidationFeedback = null,
            )
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.equipTrail(trail.id) }
        }
    }

    fun selectEye(eye: EyeStyle) {
        val current = _uiState.value.progress
        if (eye.id !in current.unlockedEyeIds) return
        if (current.equippedEyeId != eye.id) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update { state ->
            state.copy(
                progress = state.progress.copy(equippedEyeId = eye.id),
                storeValidationFeedback = null,
            )
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.equipEye(eye.id) }
        }
    }

    fun selectAccentPreset(preset: UiAccentPreset) {
        if (_uiState.value.progress.accentPresetId != preset.id) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(accentPresetId = preset.id))
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.selectAccentPreset(preset.id) }
        }
    }

    fun purchaseOrEquipSkin(skin: SnakeSkin) = purchaseOrEquipCosmetic(
        validate = { economyManager.validateSkinPurchase(skin, it) },
        equipOwned = { selectSkin(skin) },
        persistPurchase = { pm -> pm.purchaseSkin(skin) },
        buildSuccessFeedback = { valid ->
            StorePurchaseSuccess(
                eventId = nextStorePurchaseEventId++,
                itemId = skin.id,
                category = StoreCategory.SKINS,
                itemName = skin.displayName,
                paidSparks = valid.costSparks,
                remainingBalance = valid.remainingBalance,
            )
        },
        applyOfflinePurchase = { progress, remainingBalance ->
            progress.copy(
                sparksBalance = remainingBalance,
                unlockedSkinIds = progress.unlockedSkinIds + skin.id,
                equippedSkinId = skin.id,
            )
        },
    )

    fun purchaseOrEquipTrail(trail: TrailStyle) = purchaseOrEquipCosmetic(
        validate = { economyManager.validateTrailPurchase(trail, it) },
        equipOwned = { selectTrail(trail) },
        persistPurchase = { pm -> pm.purchaseTrail(trail) },
        buildSuccessFeedback = { valid ->
            StorePurchaseSuccess(
                eventId = nextStorePurchaseEventId++,
                itemId = trail.id,
                category = StoreCategory.TRAILS,
                itemNameResId = trail.nameResId,
                paidSparks = valid.costSparks,
                remainingBalance = valid.remainingBalance,
            )
        },
        applyOfflinePurchase = { progress, remainingBalance ->
            progress.copy(
                sparksBalance = remainingBalance,
                unlockedTrailIds = progress.unlockedTrailIds + trail.id,
                equippedTrailId = trail.id,
            )
        },
    )

    fun purchaseOrEquipEye(eye: EyeStyle) = purchaseOrEquipCosmetic(
        validate = { economyManager.validateEyePurchase(eye, it) },
        equipOwned = { selectEye(eye) },
        persistPurchase = { pm -> pm.purchaseEye(eye) },
        buildSuccessFeedback = { valid ->
            StorePurchaseSuccess(
                eventId = nextStorePurchaseEventId++,
                itemId = eye.id,
                category = StoreCategory.EYES,
                itemNameResId = eye.nameResId,
                paidSparks = valid.costSparks,
                remainingBalance = valid.remainingBalance,
            )
        },
        applyOfflinePurchase = { progress, remainingBalance ->
            progress.copy(
                sparksBalance = remainingBalance,
                unlockedEyeIds = progress.unlockedEyeIds + eye.id,
                equippedEyeId = eye.id,
            )
        },
    )

    private inline fun purchaseOrEquipCosmetic(
        validate: (PlayerProgress) -> PurchaseValidationResult,
        crossinline equipOwned: () -> Unit,
        crossinline persistPurchase: suspend (PersistenceManager) -> PurchaseValidationResult,
        crossinline buildSuccessFeedback: (PurchaseValidationResult.Valid) -> StorePurchaseSuccess,
        crossinline applyOfflinePurchase: (PlayerProgress, Int) -> PlayerProgress,
    ) {
        when (val validation = validate(_uiState.value.progress)) {
            is PurchaseValidationResult.AlreadyOwned -> equipOwned()
            is PurchaseValidationResult.InsufficientFunds -> emitInsufficientFunds(validation)
            is PurchaseValidationResult.InvalidCost -> Unit
            is PurchaseValidationResult.Valid -> {
                val pm = persistenceManager
                if (pm != null) {
                    viewModelScope.launch {
                        handleRepositoryValidation(persistPurchase(pm)) { valid ->
                            buildSuccessFeedback(valid)
                        }
                    }
                } else {
                    playPurchaseSuccessFeedback()
                    val success = buildSuccessFeedback(validation)
                    _uiState.update { state ->
                        state.copy(
                            storeValidationFeedback = null,
                            storePurchaseSuccess = success,
                            progress = applyOfflinePurchase(state.progress, validation.remainingBalance),
                        )
                    }
                }
            }
        }
    }

    private inline fun handleRepositoryValidation(
        result: PurchaseValidationResult,
        buildSuccessFeedback: (PurchaseValidationResult.Valid) -> StorePurchaseSuccess,
    ) {
        when (result) {
            is PurchaseValidationResult.InsufficientFunds -> emitInsufficientFunds(result)
            is PurchaseValidationResult.Valid -> {
                playPurchaseSuccessFeedback()
                val success = buildSuccessFeedback(result)
                _uiState.update {
                    it.copy(
                        storeValidationFeedback = null,
                        storePurchaseSuccess = success,
                    )
                }
            }
            else -> _uiState.update { it.copy(storeValidationFeedback = null) }
        }
    }

    private fun emitInsufficientFunds(result: PurchaseValidationResult.InsufficientFunds) {
        _uiState.update {
            it.copy(
                storePurchaseSuccess = null,
                storeValidationFeedback = StoreValidationFeedback(
                    itemId = result.itemId,
                    requiredSparks = result.requiredSparks,
                    currentBalance = result.currentBalance,
                    missingSparks = result.missingSparks,
                ),
            )
        }
    }

    fun claimChallengeReward(challengeId: String) {
        val challenge = ChallengeCatalog.findById(challengeId) ?: return
        val currentProgress = _uiState.value.progress
        val status = ChallengeCatalog.evaluateOne(challenge, currentProgress)
        if (!status.isClaimable) return

        if (currentProgress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }

        if (persistenceManager != null) {
            viewModelScope.launch {
                val awarded = persistenceManager.claimChallengeReward(challengeId)
                if (awarded > 0) {
                    playUiCue(SoundCue.CHALLENGE_CLAIM)
                    duckMusicForCue(SoundCue.CHALLENGE_CLAIM)
                }
            }
        } else {
            _uiState.update { state ->
                val p = state.progress
                if (ChallengeCatalog.evaluateOne(challenge, p).isClaimable) {
                    playUiCue(SoundCue.CHALLENGE_CLAIM)
                    duckMusicForCue(SoundCue.CHALLENGE_CLAIM, p)
                    state.copy(
                        progress = p.copy(
                            sparksBalance = p.sparksBalance + challenge.rewardSparks,
                            totalSparksEarned = p.totalSparksEarned + challenge.rewardSparks,
                            claimedChallengeIds = p.claimedChallengeIds + challenge.id,
                        ),
                    )
                } else {
                    state
                }
            }
        }
    }

    fun openDifficultySelector() {
        playUiCue(SoundCue.UI_TAP)
        _uiState.update { it.copy(isDifficultyOverlayVisible = true) }
    }

    fun dismissDifficultySelector() {
        _uiState.update { it.copy(isDifficultyOverlayVisible = false) }
    }

    fun selectDifficulty(difficulty: BotDifficulty) {
        if (_uiState.value.selectedDifficulty != difficulty) {
            playUiCue(SoundCue.UI_TAP)
        }
        _uiState.update { it.copy(selectedDifficulty = difficulty) }
    }

    fun confirmDifficultyAndStart(difficulty: BotDifficulty) {
        _uiState.update {
            it.copy(
                selectedDifficulty = difficulty,
                isDifficultyOverlayVisible = false,
            )
        }
        startGame(difficulty)
    }

    fun startGame(difficulty: BotDifficulty = _uiState.value.selectedDifficulty) {
        val currentState = _uiState.value
        engine.startNewGame(
            playerSkin = currentState.selectedSkin,
            currentBestScore = currentState.sessionBestScore,
            difficulty = difficulty,
            playerTrail = currentState.selectedTrail,
            playerEye = currentState.selectedEye,
        )
        hudRefreshCounter = 0
        lastHudScore = 0
        isSecondFingerBoostHeld = false
        isIndicatorBoostHeld = false
        frameTick.longValue = 1L
        musicController?.setScene(AudioScene.ARENA)
        _uiState.update {
            it.copy(
                phase = GamePhase.Playing,
                selectedDifficulty = difficulty,
                isDifficultyOverlayVisible = false,
                isSettingsOverlayVisible = false,
                storeValidationFeedback = null,
                storePurchaseSuccess = null,
                hudSnapshot = engine.buildHudSnapshot(forceRefreshFoodBlips = true),
            )
        }
    }

    fun pauseGame() {
        if (_uiState.value.phase != GamePhase.Playing) return
        isSecondFingerBoostHeld = false
        isIndicatorBoostHeld = false
        engine.setPlayerBoostHeld(false)
        engine.playerController.reset()
        _uiState.update { state ->
            state.copy(
                phase = GamePhase.Paused,
                hudSnapshot = engine.buildHudSnapshot(),
            )
        }
    }

    fun resumeGame() {
        if (_uiState.value.phase != GamePhase.Paused) return
        playUiCue(SoundCue.UI_TAP)
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        _uiState.update { state ->
            state.copy(
                phase = GamePhase.Playing,
                hudSnapshot = engine.buildHudSnapshot(),
            )
        }
    }

    fun returnToLobby() {
        isSecondFingerBoostHeld = false
        isIndicatorBoostHeld = false
        engine.setPlayerBoostHeld(false)
        engine.playerController.reset()
        musicController?.setScene(AudioScene.HUB)
        _uiState.update {
            it.copy(
                phase = GamePhase.Lobby,
                isDifficultyOverlayVisible = false,
                isSettingsOverlayVisible = false,
            )
        }
    }

    fun onJoystickVectorChanged(vectorX: Float, vectorY: Float) {
        engine.playerController.updateJoystickVector(vectorX, vectorY)
    }

    fun onSecondFingerBoostHeldChanged(held: Boolean) {
        if (_uiState.value.phase != GamePhase.Playing) return
        if (isSecondFingerBoostHeld == held) return
        isSecondFingerBoostHeld = held
        syncBoostHeldState()
    }

    fun onIndicatorBoostHeldChanged(held: Boolean) {
        if (_uiState.value.phase != GamePhase.Playing) return
        if (isIndicatorBoostHeld == held) return
        isIndicatorBoostHeld = held
        syncBoostHeldState()
    }

    private fun syncBoostHeldState() {
        engine.setPlayerBoostHeld(isSecondFingerBoostHeld || isIndicatorBoostHeld)
        flushEngineSoundCues()
        _uiState.update { it.copy(hudSnapshot = engine.buildHudSnapshot()) }
    }

    fun onToggleBoost() {
        if (_uiState.value.phase != GamePhase.Playing) return
        engine.togglePlayerBoost()
        flushEngineSoundCues()
        _uiState.update { it.copy(hudSnapshot = engine.buildHudSnapshot()) }
    }

    fun stepSimulation(dtSeconds: Float) {
        if (_uiState.value.phase != GamePhase.Playing) return

        when (val outcome = engine.step(dtSeconds)) {
            EngineStepOutcome.Running -> {
                flushEngineSoundCues()
                frameTick.longValue += 1L
                val currentScore = engine.playerSnake?.score ?: 0
                hudRefreshCounter++
                if (hudRefreshCounter >= 6 || currentScore != lastHudScore) {
                    hudRefreshCounter = 0
                    lastHudScore = currentScore
                    _uiState.update { it.copy(hudSnapshot = engine.buildHudSnapshot()) }
                }
            }

            is EngineStepOutcome.Ended -> {
                flushEngineSoundCues()
                musicController?.setScene(AudioScene.GAME_OVER)
                val baseResult = outcome.result
                val earnedSparks = economyManager.calculateMatchSparks(
                    result = baseResult,
                    difficulty = engine.currentDifficulty,
                )
                val result = baseResult.copy(earnedSparks = earnedSparks)
                frameTick.longValue += 1L

                if (persistenceManager != null) {
                    viewModelScope.launch {
                        persistenceManager.recordMatchResult(result, earnedSparks)
                    }
                    _uiState.update { state ->
                        state.copy(
                            phase = GamePhase.GameOver(result),
                            hudSnapshot = engine.buildHudSnapshot(),
                        )
                    }
                } else {
                    _uiState.update { state ->
                        val p = state.progress
                        val nextBestRank = if (p.bestRank == 0) result.bestRank else minOf(p.bestRank, result.bestRank)
                        state.copy(
                            phase = GamePhase.GameOver(result),
                            progress = p.copy(
                                sparksBalance = p.sparksBalance + earnedSparks,
                                totalSparksEarned = p.totalSparksEarned + earnedSparks,
                                bestScore = maxOf(p.bestScore, result.finalScore),
                                totalMatches = p.totalMatches + 1,
                                totalEliminations = p.totalEliminations + result.eliminationsCount,
                                totalFoodEaten = p.totalFoodEaten + result.foodEaten,
                                bestRank = nextBestRank,
                                bestSurvivalEasySec = if (result.difficulty == BotDifficulty.EASY) {
                                    maxOf(p.bestSurvivalEasySec, result.survivedSeconds)
                                } else {
                                    p.bestSurvivalEasySec
                                },
                                bestSurvivalMediumSec = if (result.difficulty == BotDifficulty.MEDIUM) {
                                    maxOf(p.bestSurvivalMediumSec, result.survivedSeconds)
                                } else {
                                    p.bestSurvivalMediumSec
                                },
                                bestSurvivalHardSec = if (result.difficulty == BotDifficulty.HARD) {
                                    maxOf(p.bestSurvivalHardSec, result.survivedSeconds)
                                } else {
                                    p.bestSurvivalHardSec
                                },
                                bestPeakLength = maxOf(p.bestPeakLength, result.peakLength),
                                bestMatchEliminations = maxOf(p.bestMatchEliminations, result.eliminationsCount),
                                totalBoostersCollected = p.totalBoostersCollected + result.boostersCollected.coerceAtLeast(0),
                                totalLootOrbsEaten = p.totalLootOrbsEaten + result.lootOrbsEaten.coerceAtLeast(0),
                                totalBoostSecondsUsed = p.totalBoostSecondsUsed + result.boostSecondsUsed.coerceAtLeast(0),
                                collectedBoosterTypes = p.collectedBoosterTypes + result.collectedBoosterTypeNames,
                                bestPacifistSurvivalSec = maxOf(
                                    p.bestPacifistSurvivalSec,
                                    maxOf(
                                        result.pacifistSurvivalSeconds,
                                        if (result.eliminationsCount == 0) result.survivedSeconds else 0,
                                    ),
                                ),
                                totalBoostEliminations = p.totalBoostEliminations + result.boostEliminationsCount.coerceAtLeast(0),
                                totalDoubleKillCombos = p.totalDoubleKillCombos + result.doubleKillCombosCount.coerceAtLeast(0),
                            ),
                            hudSnapshot = engine.buildHudSnapshot(),
                        )
                    }
                }
            }
        }
    }

    private fun playUiCue(cue: SoundCue) {
        if (audioSettingsManager.effectiveVolumeForCue(cue) > 0.001f) {
            soundPlayer?.play(cue)
        }
    }

    private fun playPurchaseSuccessFeedback() {
        playUiCue(SoundCue.STORE_PURCHASE)
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
    }

    private fun duckMusicForCue(
        cue: SoundCue,
        progress: PlayerProgress = _uiState.value.progress,
    ) {
        if (!progress.isMusicEnabled || progress.backgroundMusicVolume <= 0.001f) return
        val durationMs = when (cue) {
            SoundCue.GAME_OVER -> 650L
            SoundCue.ELIMINATION -> 460L
            SoundCue.BOOSTER_COLLECT,
            SoundCue.PHASE_SHIFT_ACTIVATE,
            SoundCue.CHALLENGE_CLAIM,
            -> 420L
            SoundCue.BOOST_IGNITION -> 260L
            else -> 0L
        }
        if (durationMs > 0L) {
            musicController?.triggerDuck(durationMs)
        }
    }

    private fun flushEngineSoundCues() {
        engine.drainSoundCues(soundCueBuffer)
        if (soundCueBuffer.isEmpty()) return
        val progress = _uiState.value.progress
        val hapticsEnabled = progress.isHapticsEnabled
        for (i in soundCueBuffer.indices) {
            val cue = soundCueBuffer[i]
            if (audioSettingsManager.effectiveVolumeForCue(cue) > 0.001f) {
                soundPlayer?.play(cue)
            }
            duckMusicForCue(cue, progress)
            if (hapticsEnabled) {
                val haptic = when (cue) {
                    SoundCue.BOOSTER_COLLECT,
                    SoundCue.PHASE_SHIFT_ACTIVATE,
                    SoundCue.BOOST_IGNITION,
                    SoundCue.BOOST_BLOCKED,
                    -> HapticCue.LIGHT
                    SoundCue.ELIMINATION,
                    SoundCue.GAME_OVER,
                    -> HapticCue.STRONG
                    SoundCue.FOOD_EAT,
                    SoundCue.LOOT_EAT,
                    SoundCue.UI_TAP,
                    SoundCue.STORE_PURCHASE,
                    SoundCue.CHALLENGE_CLAIM,
                    SoundCue.WALL_PROXIMITY,
                    SoundCue.PHASE_SHIFT_WARNING,
                    -> null
                }
                if (haptic != null) {
                    _hapticEvents.tryEmit(haptic)
                }
            }
        }
        soundCueBuffer.clear()
    }

    fun setAppForeground(inForeground: Boolean) {
        soundManager?.onHostForegroundChanged(inForeground)
        if (!inForeground && _uiState.value.phase == GamePhase.Playing) {
            pauseGame()
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundManager?.release()
    }
}
