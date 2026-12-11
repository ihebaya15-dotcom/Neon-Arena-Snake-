package com.example.game.audio

import com.example.game.model.PlayerProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Independent sound categories managed by [AudioSettingsManager].
 */
enum class AudioCategory {
    UI_CLICKS,
    GAME_EVENTS,
    BACKGROUND_MUSIC,
}

/**
 * Immutable snapshot of category volumes and global mute/music state.
 */
data class AudioSettingsSnapshot(
    val uiClicksVolume: Float = AudioSettingsManager.DEFAULT_VOLUME,
    val gameEventsVolume: Float = AudioSettingsManager.DEFAULT_VOLUME,
    val backgroundMusicVolume: Float = AudioSettingsManager.DEFAULT_VOLUME,
    val isSoundMuted: Boolean = false,
    val isMusicEnabled: Boolean = true,
    val selectedMusicTrack: MusicTrack = MusicTrack.NEON_PULSE,
) {
    fun volumeFor(category: AudioCategory): Float = when (category) {
        AudioCategory.UI_CLICKS -> uiClicksVolume
        AudioCategory.GAME_EVENTS -> gameEventsVolume
        AudioCategory.BACKGROUND_MUSIC -> backgroundMusicVolume
    }

    fun effectiveCategoryGain(category: AudioCategory): Float = when (category) {
        AudioCategory.UI_CLICKS -> if (isSoundMuted) 0f else uiClicksVolume
        AudioCategory.GAME_EVENTS -> if (isSoundMuted) 0f else gameEventsVolume
        AudioCategory.BACKGROUND_MUSIC -> if (isMusicEnabled) backgroundMusicVolume else 0f
    }

    fun effectiveCueGain(cue: SoundCue): Float = effectiveCategoryGain(cue.audioCategory())
}

/**
 * Live audio engine sink notified immediately when category volumes or playback toggles change.
 */
interface AudioVolumeSink {
    fun applyCategoryVolumes(
        uiClicksVolume: Float,
        gameEventsVolume: Float,
        backgroundMusicVolume: Float,
    )

    fun setMuted(muted: Boolean)
    fun setMusicEnabled(enabled: Boolean)
    fun selectTrack(track: MusicTrack)
}

/**
 * Persistence contract for storing audio category settings across sessions.
 */
interface AudioSettingsStorage {
    suspend fun setAudioCategoryVolume(category: AudioCategory, volume: Float)
    suspend fun setAudioCategoryVolumes(
        uiClicksVolume: Float,
        gameEventsVolume: Float,
        backgroundMusicVolume: Float,
    )

    suspend fun setSoundMuted(muted: Boolean)
    suspend fun setMusicEnabled(enabled: Boolean)
    suspend fun selectMusicTrack(trackId: String)
}

/**
 * Maps every [SoundCue] to its owning [AudioCategory].
 */
fun SoundCue.audioCategory(): AudioCategory = when (this) {
    SoundCue.UI_TAP,
    SoundCue.STORE_PURCHASE,
    SoundCue.CHALLENGE_CLAIM,
    -> AudioCategory.UI_CLICKS

    SoundCue.FOOD_EAT,
    SoundCue.LOOT_EAT,
    SoundCue.BOOSTER_COLLECT,
    SoundCue.BOOST_IGNITION,
    SoundCue.BOOST_BLOCKED,
    SoundCue.ELIMINATION,
    SoundCue.GAME_OVER,
    SoundCue.WALL_PROXIMITY,
    SoundCue.PHASE_SHIFT_ACTIVATE,
    SoundCue.PHASE_SHIFT_WARNING,
    -> AudioCategory.GAME_EVENTS
}

/**
 * Central coordinator for independent audio categories ([AudioCategory.UI_CLICKS],
 * [AudioCategory.GAME_EVENTS], and [AudioCategory.BACKGROUND_MUSIC]).
 *
 * Updates the reactive [settings] state and [AudioVolumeSink] instantaneously during slider drags,
 * and persists finalized values through [AudioSettingsStorage].
 */
class AudioSettingsManager(
    private val storage: AudioSettingsStorage? = null,
    private val volumeSink: AudioVolumeSink? = null,
    private val scope: CoroutineScope? = null,
    initialSettings: AudioSettingsSnapshot = AudioSettingsSnapshot(),
) {
    private val _settings = MutableStateFlow(sanitize(initialSettings))
    val settings: StateFlow<AudioSettingsSnapshot> = _settings.asStateFlow()

    init {
        pushToVolumeSink(_settings.value)
    }

    fun syncFromProgress(progress: PlayerProgress) {
        val synced = sanitize(
            AudioSettingsSnapshot(
                uiClicksVolume = progress.uiClicksVolume,
                gameEventsVolume = progress.gameEventsVolume,
                backgroundMusicVolume = progress.backgroundMusicVolume,
                isSoundMuted = progress.isSoundMuted,
                isMusicEnabled = progress.isMusicEnabled,
                selectedMusicTrack = progress.selectedMusicTrack,
            ),
        )
        _settings.value = synced
        pushToVolumeSink(synced)
    }

    fun setVolume(category: AudioCategory, volume: Float, persist: Boolean = true) {
        val clamped = clampVolume(volume)
        _settings.update { current ->
            when (category) {
                AudioCategory.UI_CLICKS -> current.copy(uiClicksVolume = clamped)
                AudioCategory.GAME_EVENTS -> current.copy(gameEventsVolume = clamped)
                AudioCategory.BACKGROUND_MUSIC -> current.copy(backgroundMusicVolume = clamped)
            }
        }
        val latest = _settings.value
        volumeSink?.applyCategoryVolumes(
            uiClicksVolume = latest.uiClicksVolume,
            gameEventsVolume = latest.gameEventsVolume,
            backgroundMusicVolume = latest.backgroundMusicVolume,
        )
        if (persist) {
            launchStorageWrite { it.setAudioCategoryVolume(category, clamped) }
        }
    }

    fun persistVolume(category: AudioCategory) {
        val value = _settings.value.volumeFor(category)
        launchStorageWrite { it.setAudioCategoryVolume(category, value) }
    }

    fun setUiClicksVolume(volume: Float, persist: Boolean = true) {
        setVolume(AudioCategory.UI_CLICKS, volume, persist)
    }

    fun setGameEventsVolume(volume: Float, persist: Boolean = true) {
        setVolume(AudioCategory.GAME_EVENTS, volume, persist)
    }

    fun setBackgroundMusicVolume(volume: Float, persist: Boolean = true) {
        setVolume(AudioCategory.BACKGROUND_MUSIC, volume, persist)
    }

    fun setSoundMuted(muted: Boolean, persist: Boolean = true) {
        _settings.update { it.copy(isSoundMuted = muted) }
        volumeSink?.setMuted(muted)
        if (persist) {
            launchStorageWrite { it.setSoundMuted(muted) }
        }
    }

    fun setMusicEnabled(enabled: Boolean, persist: Boolean = true) {
        _settings.update { it.copy(isMusicEnabled = enabled) }
        volumeSink?.setMusicEnabled(enabled)
        if (persist) {
            launchStorageWrite { it.setMusicEnabled(enabled) }
        }
    }

    fun selectMusicTrack(track: MusicTrack, autoEnableIfOff: Boolean = true, persist: Boolean = true) {
        val prev = _settings.value
        val nextMusicEnabled = if (autoEnableIfOff) true else prev.isMusicEnabled
        _settings.update {
            it.copy(
                selectedMusicTrack = track,
                isMusicEnabled = nextMusicEnabled,
            )
        }
        volumeSink?.selectTrack(track)
        if (autoEnableIfOff && !prev.isMusicEnabled) {
            volumeSink?.setMusicEnabled(true)
        }
        if (persist) {
            launchStorageWrite { store ->
                if (autoEnableIfOff && !prev.isMusicEnabled) {
                    store.setMusicEnabled(true)
                }
                store.selectMusicTrack(track.id)
            }
        }
    }

    fun resetCategoryVolumes(persist: Boolean = true) {
        _settings.update {
            it.copy(
                uiClicksVolume = DEFAULT_VOLUME,
                gameEventsVolume = DEFAULT_VOLUME,
                backgroundMusicVolume = DEFAULT_VOLUME,
            )
        }
        val latest = _settings.value
        volumeSink?.applyCategoryVolumes(
            uiClicksVolume = latest.uiClicksVolume,
            gameEventsVolume = latest.gameEventsVolume,
            backgroundMusicVolume = latest.backgroundMusicVolume,
        )
        if (persist) {
            launchStorageWrite {
                it.setAudioCategoryVolumes(
                    uiClicksVolume = DEFAULT_VOLUME,
                    gameEventsVolume = DEFAULT_VOLUME,
                    backgroundMusicVolume = DEFAULT_VOLUME,
                )
            }
        }
    }

    fun categoryFor(cue: SoundCue): AudioCategory = cue.audioCategory()

    fun effectiveVolumeForCue(cue: SoundCue): Float = _settings.value.effectiveCueGain(cue)

    fun effectiveBackgroundMusicVolume(): Float =
        _settings.value.effectiveCategoryGain(AudioCategory.BACKGROUND_MUSIC)

    private fun pushToVolumeSink(snapshot: AudioSettingsSnapshot) {
        val sink = volumeSink ?: return
        sink.setMuted(snapshot.isSoundMuted)
        sink.setMusicEnabled(snapshot.isMusicEnabled)
        sink.selectTrack(snapshot.selectedMusicTrack)
        sink.applyCategoryVolumes(
            uiClicksVolume = snapshot.uiClicksVolume,
            gameEventsVolume = snapshot.gameEventsVolume,
            backgroundMusicVolume = snapshot.backgroundMusicVolume,
        )
    }

    private fun launchStorageWrite(block: suspend (AudioSettingsStorage) -> Unit) {
        val targetStorage = storage ?: return
        val targetScope = scope ?: return
        targetScope.launch {
            block(targetStorage)
        }
    }

    private fun sanitize(snapshot: AudioSettingsSnapshot): AudioSettingsSnapshot = snapshot.copy(
        uiClicksVolume = clampVolume(snapshot.uiClicksVolume),
        gameEventsVolume = clampVolume(snapshot.gameEventsVolume),
        backgroundMusicVolume = clampVolume(snapshot.backgroundMusicVolume),
    )

    companion object {
        const val MIN_VOLUME = 0.0f
        const val MAX_VOLUME = 1.0f
        const val DEFAULT_VOLUME = 1.0f

        fun clampVolume(volume: Float): Float =
            if (volume.isNaN()) DEFAULT_VOLUME else volume.coerceIn(MIN_VOLUME, MAX_VOLUME)
    }
}
