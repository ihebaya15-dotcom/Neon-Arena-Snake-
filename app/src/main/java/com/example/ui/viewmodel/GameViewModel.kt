package com.example.ui.viewmodel

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PersistenceManager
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

data class GameUiState(
    val phase: GamePhase = GamePhase.Lobby,
    val activeHubSection: HubSection = HubSection.PLAY,
    val activeStoreCategory: StoreCategory = StoreCategory.SKINS,
    val progress: PlayerProgress = PlayerProgress(),
    val selectedDifficulty: BotDifficulty = BotDifficulty.MEDIUM,
    val isDifficultyOverlayVisible: Boolean = false,
    val isSettingsOverlayVisible: Boolean = false,
    val storeValidationFeedback: StoreValidationFeedback? = null,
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
) : ViewModel() {
    val engine: ArenaEngine = ArenaEngine()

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
    private val soundCueBuffer = ArrayList<SoundCue>(8)

    init {
        if (persistenceManager != null) {
            viewModelScope.launch {
                persistenceManager.progressFlow.collect { savedProgress ->
                    soundManager?.setMuted(savedProgress.isSoundMuted)
                    _uiState.update { it.copy(progress = savedProgress) }
                }
            }
        }
    }

    fun toggleSoundMuted() {
        val nextMuted = !_uiState.value.progress.isSoundMuted
        soundManager?.setMuted(nextMuted)
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isSoundMuted = nextMuted))
        }
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setSoundMuted(nextMuted) }
        }
    }

    fun toggleHapticsEnabled() {
        val nextEnabled = !_uiState.value.progress.isHapticsEnabled
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(isHapticsEnabled = nextEnabled))
        }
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
        if (_uiState.value.progress.isHapticsEnabled) {
            _hapticEvents.tryEmit(HapticCue.LIGHT)
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.setWhiteHubEnabled(nextWhiteHub) }
        }
    }

    fun openSettingsOverlay() {
        _uiState.update { it.copy(isSettingsOverlayVisible = true) }
    }

    fun dismissSettingsOverlay() {
        _uiState.update { it.copy(isSettingsOverlayVisible = false) }
    }

    fun selectHubSection(section: HubSection) {
        _uiState.update {
            it.copy(
                activeHubSection = section,
                storeValidationFeedback = null,
            )
        }
    }

    fun selectStoreCategory(category: StoreCategory) {
        _uiState.update {
            it.copy(
                activeStoreCategory = category,
                storeValidationFeedback = null,
            )
        }
    }

    fun dismissStoreValidationFeedback() {
        _uiState.update { it.copy(storeValidationFeedback = null) }
    }

    fun selectSkin(skin: SnakeSkin) {
        val current = _uiState.value.progress
        if (skin.id !in current.unlockedSkinIds) return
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
        _uiState.update { state ->
            state.copy(progress = state.progress.copy(accentPresetId = preset.id))
        }
        persistenceManager?.let { pm ->
            viewModelScope.launch { pm.selectAccentPreset(preset.id) }
        }
    }

    fun purchaseOrEquipSkin(skin: SnakeSkin) {
        when (val validation = economyManager.validateSkinPurchase(skin, _uiState.value.progress)) {
            is PurchaseValidationResult.AlreadyOwned -> selectSkin(skin)
            is PurchaseValidationResult.InsufficientFunds -> emitInsufficientFunds(validation)
            is PurchaseValidationResult.InvalidCost -> Unit
            is PurchaseValidationResult.Valid -> {
                if (persistenceManager != null) {
                    viewModelScope.launch {
                        handleRepositoryValidation(persistenceManager.purchaseSkin(skin))
                    }
                } else {
                    _uiState.update { state ->
                        val p = state.progress
                        state.copy(
                            storeValidationFeedback = null,
                            progress = p.copy(
                                sparksBalance = validation.remainingBalance,
                                unlockedSkinIds = p.unlockedSkinIds + skin.id,
                                equippedSkinId = skin.id,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun purchaseOrEquipTrail(trail: TrailStyle) {
        when (val validation = economyManager.validateTrailPurchase(trail, _uiState.value.progress)) {
            is PurchaseValidationResult.AlreadyOwned -> selectTrail(trail)
            is PurchaseValidationResult.InsufficientFunds -> emitInsufficientFunds(validation)
            is PurchaseValidationResult.InvalidCost -> Unit
            is PurchaseValidationResult.Valid -> {
                if (persistenceManager != null) {
                    viewModelScope.launch {
                        handleRepositoryValidation(persistenceManager.purchaseTrail(trail))
                    }
                } else {
                    _uiState.update { state ->
                        val p = state.progress
                        state.copy(
                            storeValidationFeedback = null,
                            progress = p.copy(
                                sparksBalance = validation.remainingBalance,
                                unlockedTrailIds = p.unlockedTrailIds + trail.id,
                                equippedTrailId = trail.id,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun purchaseOrEquipEye(eye: EyeStyle) {
        when (val validation = economyManager.validateEyePurchase(eye, _uiState.value.progress)) {
            is PurchaseValidationResult.AlreadyOwned -> selectEye(eye)
            is PurchaseValidationResult.InsufficientFunds -> emitInsufficientFunds(validation)
            is PurchaseValidationResult.InvalidCost -> Unit
            is PurchaseValidationResult.Valid -> {
                if (persistenceManager != null) {
                    viewModelScope.launch {
                        handleRepositoryValidation(persistenceManager.purchaseEye(eye))
                    }
                } else {
                    _uiState.update { state ->
                        val p = state.progress
                        state.copy(
                            storeValidationFeedback = null,
                            progress = p.copy(
                                sparksBalance = validation.remainingBalance,
                                unlockedEyeIds = p.unlockedEyeIds + eye.id,
                                equippedEyeId = eye.id,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun handleRepositoryValidation(result: PurchaseValidationResult) {
        when (result) {
            is PurchaseValidationResult.InsufficientFunds -> emitInsufficientFunds(result)
            else -> _uiState.update { it.copy(storeValidationFeedback = null) }
        }
    }

    private fun emitInsufficientFunds(result: PurchaseValidationResult.InsufficientFunds) {
        _uiState.update {
            it.copy(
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
                persistenceManager.claimChallengeReward(challengeId)
            }
        } else {
            _uiState.update { state ->
                val p = state.progress
                if (ChallengeCatalog.evaluateOne(challenge, p).isClaimable) {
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
        _uiState.update { it.copy(isDifficultyOverlayVisible = true) }
    }

    fun dismissDifficultySelector() {
        _uiState.update { it.copy(isDifficultyOverlayVisible = false) }
    }

    fun selectDifficulty(difficulty: BotDifficulty) {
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
        _uiState.update {
            it.copy(
                phase = GamePhase.Playing,
                selectedDifficulty = difficulty,
                isDifficultyOverlayVisible = false,
                isSettingsOverlayVisible = false,
                storeValidationFeedback = null,
                hudSnapshot = engine.buildHudSnapshot(forceRefreshFoodBlips = true),
            )
        }
    }

    fun returnToLobby() {
        isSecondFingerBoostHeld = false
        isIndicatorBoostHeld = false
        engine.playerController.reset()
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

    private fun flushEngineSoundCues() {
        engine.drainSoundCues(soundCueBuffer)
        if (soundCueBuffer.isEmpty()) return
        val progress = _uiState.value.progress
        val muted = progress.isSoundMuted
        val hapticsEnabled = progress.isHapticsEnabled
        for (i in soundCueBuffer.indices) {
            val cue = soundCueBuffer[i]
            if (!muted) {
                soundPlayer?.play(cue)
            }
            if (hapticsEnabled) {
                val haptic = when (cue) {
                    SoundCue.BOOSTER_COLLECT,
                    SoundCue.BOOST_IGNITION,
                    -> HapticCue.LIGHT
                    SoundCue.ELIMINATION,
                    SoundCue.GAME_OVER,
                    -> HapticCue.STRONG
                }
                _hapticEvents.tryEmit(haptic)
            }
        }
        soundCueBuffer.clear()
    }

    override fun onCleared() {
        super.onCleared()
        soundManager?.release()
    }
}
