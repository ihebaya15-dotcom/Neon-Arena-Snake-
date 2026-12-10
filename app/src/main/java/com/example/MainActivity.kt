package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.PersistenceManager
import com.example.game.audio.SoundManager
import com.example.game.economy.EconomyManager
import com.example.game.model.GamePhase
import com.example.game.model.HubSection
import com.example.game.model.PlayerProgress
import com.example.game.model.StoreCategory
import com.example.ui.components.DifficultySelectionOverlay
import com.example.ui.components.SettingsOverlay
import com.example.ui.screens.GameScreen
import com.example.ui.screens.NeonHubScreen
import com.example.ui.theme.NeonSnakeTheme
import com.example.ui.viewmodel.GameViewModel
import com.example.ui.viewmodel.HapticCue

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val gameViewModel: GameViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val economyManager = EconomyManager()
                        GameViewModel(
                            persistenceManager = PersistenceManager(app, economyManager),
                            economyManager = economyManager,
                            soundManager = SoundManager(app),
                        )
                    }
                },
            )
            val uiState by gameViewModel.uiState.collectAsStateWithLifecycle()
            val hapticFeedback = LocalHapticFeedback.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val isLobby = uiState.phase is GamePhase.Lobby
            val isWhiteHubActive = isLobby && uiState.progress.isWhiteHubEnabled

            DisposableEffect(lifecycleOwner, gameViewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> gameViewModel.setAppForeground(true)
                        Lifecycle.Event.ON_STOP -> gameViewModel.setAppForeground(false)
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            LaunchedEffect(isWhiteHubActive) {
                val barStyle = if (isWhiteHubActive) {
                    SystemBarStyle.light(
                        scrim = android.graphics.Color.TRANSPARENT,
                        darkScrim = android.graphics.Color.TRANSPARENT,
                    )
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            LaunchedEffect(gameViewModel) {
                gameViewModel.hapticEvents.collect { cue ->
                    val type = when (cue) {
                        HapticCue.LIGHT -> HapticFeedbackType.TextHandleMove
                        HapticCue.STRONG -> HapticFeedbackType.LongPress
                    }
                    hapticFeedback.performHapticFeedback(type)
                }
            }

            NeonSnakeTheme(
                primaryAccent = uiState.coordinatedAccentColor,
                isWhiteHub = isWhiteHubActive,
            ) {
                Crossfade(
                    targetState = isLobby,
                    label = "root_screen_transition",
                    modifier = Modifier.fillMaxSize(),
                ) { showLobby ->
                    if (showLobby) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            NeonHubScreen(
                                activeSection = uiState.activeHubSection,
                                activeStoreCategory = uiState.activeStoreCategory,
                                progress = uiState.progress,
                                storeValidationFeedback = uiState.storeValidationFeedback,
                                storePurchaseSuccess = uiState.storePurchaseSuccess,
                                onSelectSection = gameViewModel::selectHubSection,
                                onSelectStoreCategory = gameViewModel::selectStoreCategory,
                                onSelectSkin = gameViewModel::selectSkin,
                                onSelectTrail = gameViewModel::selectTrail,
                                onSelectEye = gameViewModel::selectEye,
                                onSelectAccentPreset = gameViewModel::selectAccentPreset,
                                onPurchaseOrEquipSkin = gameViewModel::purchaseOrEquipSkin,
                                onPurchaseOrEquipTrail = gameViewModel::purchaseOrEquipTrail,
                                onPurchaseOrEquipEye = gameViewModel::purchaseOrEquipEye,
                                onDismissStoreValidationFeedback = gameViewModel::dismissStoreValidationFeedback,
                                onDismissStorePurchaseSuccess = gameViewModel::dismissStorePurchaseSuccess,
                                onClaimChallenge = gameViewModel::claimChallengeReward,
                                onOpenSettings = gameViewModel::openSettingsOverlay,
                                onStartGame = gameViewModel::openDifficultySelector,
                            )
                            AnimatedVisibility(
                                visible = uiState.isDifficultyOverlayVisible,
                                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                                exit = fadeOut(),
                            ) {
                                DifficultySelectionOverlay(
                                    selectedDifficulty = uiState.selectedDifficulty,
                                    onSelectDifficulty = gameViewModel::selectDifficulty,
                                    onConfirmStart = gameViewModel::confirmDifficultyAndStart,
                                    onDismiss = gameViewModel::dismissDifficultySelector,
                                )
                            }
                            AnimatedVisibility(
                                visible = uiState.isSettingsOverlayVisible,
                                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                                exit = fadeOut(),
                            ) {
                                SettingsOverlay(
                                    isSoundEnabled = !uiState.progress.isSoundMuted,
                                    isMusicEnabled = uiState.progress.isMusicEnabled,
                                    hubMusicTrack = uiState.progress.hubMusicTrack,
                                    arenaMusicTrack = uiState.progress.arenaMusicTrack,
                                    playlistTrackIds = uiState.progress.playlistTrackIds,
                                    isPlaylistAutoAdvance = uiState.progress.isPlaylistAutoAdvance,
                                    uiClicksVolume = uiState.progress.uiClicksVolume,
                                    gameEventsVolume = uiState.progress.gameEventsVolume,
                                    backgroundMusicVolume = uiState.progress.backgroundMusicVolume,
                                    isHapticsEnabled = uiState.progress.isHapticsEnabled,
                                    isWhiteHubEnabled = uiState.progress.isWhiteHubEnabled,
                                    accentColor = uiState.coordinatedAccentColor,
                                    secondaryAccentColor = uiState.selectedSkin.secondaryColor,
                                    onToggleSound = gameViewModel::toggleSoundMuted,
                                    onToggleMusic = gameViewModel::toggleMusicEnabled,
                                    onSelectHubMusicTrack = gameViewModel::selectHubMusicTrack,
                                    onSelectArenaMusicTrack = gameViewModel::selectArenaMusicTrack,
                                    onToggleTrackInPlaylist = gameViewModel::toggleTrackInPlaylist,
                                    onTogglePlaylistAutoAdvance = gameViewModel::togglePlaylistAutoAdvance,
                                    onSkipToNextTrack = gameViewModel::skipToNextTrackForScene,
                                    onCategoryVolumeChange = { category, value ->
                                        gameViewModel.setAudioCategoryVolume(category, value, persist = false)
                                    },
                                    onCategoryVolumeCommit = gameViewModel::commitAudioCategoryVolume,
                                    onResetAudioVolumes = gameViewModel::resetAudioCategoryVolumes,
                                    onToggleHaptics = gameViewModel::toggleHapticsEnabled,
                                    onToggleWhiteHub = gameViewModel::toggleWhiteHubTheme,
                                    onDismiss = gameViewModel::dismissSettingsOverlay,
                                )
                            }
                        }
                    } else {
                        GameScreen(
                            viewModel = gameViewModel,
                            uiState = uiState,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun NeonSnakeAppPreview() {
    NeonSnakeTheme {
        NeonHubScreen(
            activeSection = HubSection.PLAY,
            activeStoreCategory = StoreCategory.SKINS,
            progress = PlayerProgress(bestScore = 1250, sparksBalance = 240),
            storeValidationFeedback = null,
            storePurchaseSuccess = null,
            onSelectSection = {},
            onSelectStoreCategory = {},
            onSelectSkin = {},
            onSelectTrail = {},
            onSelectEye = {},
            onSelectAccentPreset = {},
            onPurchaseOrEquipSkin = {},
            onPurchaseOrEquipTrail = {},
            onPurchaseOrEquipEye = {},
            onDismissStoreValidationFeedback = {},
            onDismissStorePurchaseSuccess = {},
            onClaimChallenge = {},
            onOpenSettings = {},
            onStartGame = {},
        )
    }
}
