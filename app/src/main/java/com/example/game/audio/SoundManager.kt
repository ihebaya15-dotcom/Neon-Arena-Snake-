package com.example.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.SystemClock
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.EnumMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dual-layer neon arcade audio manager:
 * - Low-latency [SoundPool] SFX mixer with per-cue cooldown gating, musical pitch progression,
 *   and independent category volumes ([AudioCategory.UI_CLICKS], [AudioCategory.GAME_EVENTS]).
 * - Dual-channel equal-power cross-fading [MediaPlayer] playlist engine shared across
 *   [AudioScene.HUB] and [AudioScene.ARENA] with automatic ducking during major game events.
 */
class SoundManager(
    context: Context,
    initialMuted: Boolean = false,
    initialMusicEnabled: Boolean = true,
    initialTrack: MusicTrack = MusicTrack.NEON_PULSE,
    initialArenaTrack: MusicTrack = MusicTrack.HYPERDRIVE_GRID,
) : SoundPlayer, BackgroundMusicController, AudioVolumeSink {

    private val appContext = context.applicationContext
    private val soundPool: SoundPool
    private val soundIds = EnumMap<SoundCue, Int>(SoundCue::class.java)
    private val loadedSoundIds = HashSet<Int>(SoundCue.entries.size)
    private val lastCuePlayElapsedMs = EnumMap<SoundCue, Long>(SoundCue::class.java)

    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val musicAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private var activePlayer: MediaPlayer? = null
    private var fadingOutPlayer: MediaPlayer? = null

    private var hubTrack: MusicTrack = initialTrack
    private var arenaTrack: MusicTrack = initialArenaTrack
    private var activeTrack: MusicTrack = initialTrack
    private var playlistTracks: List<MusicTrack> = MusicTrack.entries.toList()
    private var isPlaylistAutoAdvance: Boolean = true

    private var activeScene: AudioScene = AudioScene.HUB
    private var isForeground: Boolean = true
    private var currentGain: Float = HUB_MUSIC_GAIN
    private var incomingMixFactor: Float = 1.0f
    private var outgoingMixGain: Float = 0.0f
    private var duckMultiplier: Float = 1.0f

    private var gainFadeJob: Job? = null
    private var crossfadeJob: Job? = null
    private var duckJob: Job? = null
    private var prepareJob: Job? = null
    private var prepareRequestId: Long = 0L
    private var preparingTrack: MusicTrack? = null
    private var foodStreakStep: Int = 0
    private var lastFoodElapsedMs: Long = 0L
    private var phaseWarningStep: Int = 0
    private var lastPhaseWarningElapsedMs: Long = 0L

    @Volatile
    var isMuted: Boolean = initialMuted
        private set

    @Volatile
    var isMusicEnabled: Boolean = initialMusicEnabled
        private set

    @Volatile
    private var uiClicksVolume: Float = AudioSettingsManager.DEFAULT_VOLUME

    @Volatile
    private var gameEventsVolume: Float = AudioSettingsManager.DEFAULT_VOLUME

    @Volatile
    private var backgroundMusicVolume: Float = AudioSettingsManager.DEFAULT_VOLUME

    @Volatile
    private var isReleased: Boolean = false

    init {
        val sfxAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(sfxAttributes)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                synchronized(loadedSoundIds) {
                    loadedSoundIds.add(sampleId)
                }
            }
        }

        soundIds[SoundCue.FOOD_EAT] = soundPool.load(appContext, R.raw.sfx_food_eat, 1)
        soundIds[SoundCue.LOOT_EAT] = soundPool.load(appContext, R.raw.sfx_loot_eat, 1)
        soundIds[SoundCue.BOOSTER_COLLECT] = soundPool.load(appContext, R.raw.sfx_booster_collect, 1)
        soundIds[SoundCue.BOOST_IGNITION] = soundPool.load(appContext, R.raw.sfx_boost_ignition, 1)
        soundIds[SoundCue.BOOST_BLOCKED] = soundPool.load(appContext, R.raw.sfx_boost_blocked, 1)
        soundIds[SoundCue.ELIMINATION] = soundPool.load(appContext, R.raw.sfx_elimination, 1)
        soundIds[SoundCue.GAME_OVER] = soundPool.load(appContext, R.raw.sfx_game_over, 1)
        soundIds[SoundCue.UI_TAP] = soundPool.load(appContext, R.raw.sfx_ui_tap, 1)
        soundIds[SoundCue.STORE_PURCHASE] = soundPool.load(appContext, R.raw.sfx_store_purchase, 1)
        soundIds[SoundCue.CHALLENGE_CLAIM] = soundPool.load(appContext, R.raw.sfx_challenge_claim, 1)
        soundIds[SoundCue.WALL_PROXIMITY] = soundPool.load(appContext, R.raw.sfx_wall_proximity, 1)
        soundIds[SoundCue.PHASE_SHIFT_ACTIVATE] = soundPool.load(appContext, R.raw.sfx_phase_shift_activate, 1)
        soundIds[SoundCue.PHASE_SHIFT_WARNING] = soundPool.load(appContext, R.raw.sfx_phase_shift_warning, 1)

        if (isMusicEnabled) {
            syncMusicPlayback()
        }
    }

    override fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted && !isReleased) {
            soundPool.autoPause()
        }
    }

    override fun applyCategoryVolumes(
        uiClicksVolume: Float,
        gameEventsVolume: Float,
        backgroundMusicVolume: Float,
    ) {
        this.uiClicksVolume = AudioSettingsManager.clampVolume(uiClicksVolume)
        this.gameEventsVolume = AudioSettingsManager.clampVolume(gameEventsVolume)
        this.backgroundMusicVolume = AudioSettingsManager.clampVolume(backgroundMusicVolume)
        applyImmediatePlayerGain()
    }

    override fun setMusicEnabled(enabled: Boolean) {
        if (isReleased) return
        if (isMusicEnabled == enabled) return
        isMusicEnabled = enabled
        syncMusicPlayback()
    }

    override fun selectTrack(track: MusicTrack) {
        if (isReleased) return
        hubTrack = track
        if (activeScene == AudioScene.HUB) {
            transitionToDesiredTrack(track, targetGainForScene(AudioScene.HUB))
        }
    }

    override fun setSceneTracks(hubTrack: MusicTrack, arenaTrack: MusicTrack) {
        if (isReleased) return
        this.hubTrack = hubTrack
        this.arenaTrack = arenaTrack
        val desired = resolveTrackForScene(activeScene)
        if (desired != activeTrack) {
            transitionToDesiredTrack(desired, targetGainForScene(activeScene))
        }
    }

    override fun setPlaylist(tracks: List<MusicTrack>, autoAdvance: Boolean) {
        if (isReleased) return
        playlistTracks = tracks.ifEmpty { listOf(activeTrack) }
        isPlaylistAutoAdvance = autoAdvance
        activePlayer?.let { configureLoopingAndCompletion(it) }
    }

    override fun skipToNextTrack() {
        if (isReleased) return
        val next = resolveNextPlaylistTrack(activeTrack)
        when (activeScene) {
            AudioScene.HUB -> hubTrack = next
            AudioScene.ARENA, AudioScene.GAME_OVER -> arenaTrack = next
        }
        transitionToDesiredTrack(next, targetGainForScene(activeScene))
    }

    override fun setScene(scene: AudioScene) {
        if (isReleased) return
        if (activeScene == scene) return
        activeScene = scene
        val desiredTrack = resolveTrackForScene(scene)
        val targetGain = targetGainForScene(scene)
        if (desiredTrack != activeTrack) {
            transitionToDesiredTrack(desiredTrack, targetGain)
        } else {
            animateToTargetGain(durationMs = 360L)
        }
    }

    override fun triggerDuck(durationMs: Long) {
        if (isReleased || !isMusicEnabled || (activePlayer == null && fadingOutPlayer == null)) return
        duckJob?.cancel()
        duckJob = audioScope.launch {
            duckMultiplier = DUCK_FACTOR
            applyImmediatePlayerGain()
            val holdMs = (durationMs * 0.45f).toLong().coerceAtLeast(80L)
            delay(holdMs)
            val steps = 8
            val stepDelayMs = ((durationMs - holdMs) / steps).coerceAtLeast(16L)
            for (step in 1..steps) {
                if (!isActive) return@launch
                val t = step.toFloat() / steps
                duckMultiplier = DUCK_FACTOR + (1.0f - DUCK_FACTOR) * t
                applyImmediatePlayerGain()
                delay(stepDelayMs)
            }
            duckMultiplier = 1.0f
            applyImmediatePlayerGain()
        }
    }

    fun onHostForegroundChanged(inForeground: Boolean) {
        if (isReleased) return
        if (isForeground == inForeground) return
        isForeground = inForeground
        syncMusicPlayback()
    }

    override fun play(cue: SoundCue) {
        if (isMuted || isReleased) return
        val categoryGain = when (cue.audioCategory()) {
            AudioCategory.UI_CLICKS -> uiClicksVolume
            AudioCategory.GAME_EVENTS -> gameEventsVolume
            AudioCategory.BACKGROUND_MUSIC -> backgroundMusicVolume
        }
        val volume = (volumeForCue(cue) * categoryGain).coerceIn(0f, 1f)
        if (volume <= 0.001f) return

        val sampleId = soundIds[cue] ?: return
        val isReady = synchronized(loadedSoundIds) { sampleId in loadedSoundIds }
        if (!isReady) return

        val nowMs = SystemClock.elapsedRealtime()
        val cooldownMs = cooldownForCue(cue)
        if (cooldownMs > 0L) {
            val prevMs = lastCuePlayElapsedMs[cue] ?: 0L
            if (nowMs - prevMs < cooldownMs) return
        }
        lastCuePlayElapsedMs[cue] = nowMs

        val rate = playbackRateForCue(cue, nowMs)
        soundPool.play(sampleId, volume, volume, priorityForCue(cue), 0, rate)
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        crossfadeJob?.cancel()
        gainFadeJob?.cancel()
        duckJob?.cancel()
        prepareJob?.cancel()
        prepareRequestId++
        preparingTrack = null
        audioScope.cancel()
        releaseAllPlayers()
        synchronized(loadedSoundIds) {
            loadedSoundIds.clear()
        }
        soundIds.clear()
        soundPool.release()
    }

    private fun resolveTrackForScene(scene: AudioScene): MusicTrack = when (scene) {
        AudioScene.HUB -> hubTrack
        AudioScene.ARENA, AudioScene.GAME_OVER -> arenaTrack
    }

    private fun resolveNextPlaylistTrack(current: MusicTrack): MusicTrack {
        val list = playlistTracks
        if (list.isEmpty()) return current
        val idx = list.indexOf(current)
        return if (idx < 0) list.first() else list[(idx + 1) % list.size]
    }

    private fun shouldAutoAdvance(): Boolean = isPlaylistAutoAdvance && playlistTracks.size > 1

    private fun transitionToDesiredTrack(nextTrack: MusicTrack, targetSceneGain: Float) {
        if (isReleased) return
        val canCrossfade = isMusicEnabled && isForeground && activePlayer != null
        if (!canCrossfade) {
            crossfadeJob?.cancel()
            releasePlayer(fadingOutPlayer)
            fadingOutPlayer = null
            releasePlayer(activePlayer)
            activePlayer = null
            activeTrack = nextTrack
            currentGain = targetSceneGain
            incomingMixFactor = 1.0f
            outgoingMixGain = 0.0f
            syncMusicPlayback()
            return
        }

        crossfadeJob?.cancel()
        gainFadeJob?.cancel()
        prepareJob?.cancel()
        releasePlayer(fadingOutPlayer)
        fadingOutPlayer = activePlayer
        activePlayer = null

        val outgoingStartGain = (currentGain * incomingMixFactor).coerceAtLeast(0.05f)
        activeTrack = nextTrack
        incomingMixFactor = 0.0f
        outgoingMixGain = outgoingStartGain

        val requestId = ++prepareRequestId
        preparingTrack = nextTrack
        prepareJob = audioScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                createPreparedMediaPlayer(nextTrack, initialEffectiveGain = 0f)
            }
            if (!isActive || isReleased || requestId != prepareRequestId ||
                !isMusicEnabled || !isForeground || activeTrack != nextTrack
            ) {
                releasePlayer(prepared)
                return@launch
            }
            preparingTrack = null
            if (prepared == null) {
                releasePlayer(fadingOutPlayer)
                fadingOutPlayer = null
                incomingMixFactor = 1.0f
                outgoingMixGain = 0.0f
                currentGain = targetSceneGain
                return@launch
            }
            configureLoopingAndCompletion(prepared)
            activePlayer = prepared
            runCatching { prepared.start() }

            crossfadeJob = audioScope.launch {
                val stepDelayMs = (CROSSFADE_DURATION_MS / CROSSFADE_STEPS).coerceAtLeast(16L)
                currentGain = targetSceneGain
                for (step in 1..CROSSFADE_STEPS) {
                    if (!isActive) return@launch
                    val t = step.toFloat() / CROSSFADE_STEPS
                    incomingMixFactor = sin(t * (PI / 2.0)).toFloat()
                    outgoingMixGain = outgoingStartGain * cos(t * (PI / 2.0)).toFloat()
                    applyImmediatePlayerGain()
                    delay(stepDelayMs)
                }
                incomingMixFactor = 1.0f
                outgoingMixGain = 0.0f
                currentGain = targetSceneGain
                applyImmediatePlayerGain()
                releasePlayer(fadingOutPlayer)
                fadingOutPlayer = null
            }
        }
    }

    private fun syncMusicPlayback() {
        if (isReleased) return
        val shouldPlay = isMusicEnabled && isForeground
        if (!shouldPlay) {
            prepareRequestId++
            prepareJob?.cancel()
            prepareJob = null
            preparingTrack = null
            crossfadeJob?.cancel()
            releasePlayer(fadingOutPlayer)
            fadingOutPlayer = null
            incomingMixFactor = 1.0f
            outgoingMixGain = 0.0f
            runCatching {
                activePlayer?.let { mp ->
                    if (mp.isPlaying) {
                        mp.pause()
                    }
                }
            }
            return
        }

        val desiredTrack = resolveTrackForScene(activeScene)
        if (activePlayer != null && activeTrack != desiredTrack) {
            transitionToDesiredTrack(desiredTrack, targetGainForScene(activeScene))
            return
        }

        activeTrack = desiredTrack
        val existingPlayer = activePlayer
        if (existingPlayer != null) {
            runCatching {
                currentGain = targetGainForScene(activeScene)
                incomingMixFactor = 1.0f
                applyImmediatePlayerGain()
                configureLoopingAndCompletion(existingPlayer)
                if (!existingPlayer.isPlaying) {
                    existingPlayer.start()
                }
            }
            return
        }

        if (prepareJob?.isActive == true && preparingTrack == desiredTrack) {
            return
        }

        val requestId = ++prepareRequestId
        preparingTrack = desiredTrack
        prepareJob?.cancel()
        prepareJob = audioScope.launch {
            val initialEffectiveGain =
                (targetGainForScene(activeScene) * backgroundMusicVolume * duckMultiplier).coerceIn(0f, 1f)
            val prepared = withContext(Dispatchers.IO) {
                createPreparedMediaPlayer(desiredTrack, initialEffectiveGain)
            }
            if (!isActive || isReleased || requestId != prepareRequestId ||
                !isMusicEnabled || !isForeground || activeTrack != desiredTrack
            ) {
                releasePlayer(prepared)
                return@launch
            }
            preparingTrack = null
            prepared ?: return@launch
            activePlayer = prepared
            runCatching {
                currentGain = targetGainForScene(activeScene)
                incomingMixFactor = 1.0f
                applyImmediatePlayerGain()
                configureLoopingAndCompletion(prepared)
                if (!prepared.isPlaying) {
                    prepared.start()
                }
            }
        }
    }

    private fun createPreparedMediaPlayer(
        track: MusicTrack,
        initialEffectiveGain: Float,
    ): MediaPlayer? {
        var player: MediaPlayer? = null
        return runCatching {
            val mp = MediaPlayer()
            player = mp
            mp.setAudioAttributes(musicAudioAttributes)
            appContext.resources.openRawResourceFd(track.rawResId).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.prepare()
            val clamped = initialEffectiveGain.coerceIn(0f, 1f)
            mp.setVolume(clamped, clamped)
            mp
        }.onFailure {
            runCatching { player?.release() }
        }.getOrNull()
    }

    private fun configureLoopingAndCompletion(mp: MediaPlayer) {
        val autoAdvance = shouldAutoAdvance()
        mp.isLooping = !autoAdvance
        if (autoAdvance) {
            mp.setOnCompletionListener { completedPlayer ->
                if (!isReleased && isMusicEnabled && isForeground && completedPlayer === activePlayer) {
                    skipToNextTrack()
                }
            }
        } else {
            mp.setOnCompletionListener(null)
        }
    }

    private fun releaseAllPlayers() {
        releasePlayer(activePlayer)
        activePlayer = null
        releasePlayer(fadingOutPlayer)
        fadingOutPlayer = null
    }

    private fun releasePlayer(player: MediaPlayer?) {
        player ?: return
        runCatching {
            player.setOnCompletionListener(null)
            if (player.isPlaying) {
                player.stop()
            }
            player.release()
        }
    }

    private fun animateToTargetGain(durationMs: Long) {
        val target = targetGainForScene(activeScene)
        val start = currentGain
        gainFadeJob?.cancel()
        gainFadeJob = audioScope.launch {
            val steps = 8
            val stepDelayMs = (durationMs / steps).coerceAtLeast(16L)
            for (step in 1..steps) {
                if (!isActive) return@launch
                val t = step.toFloat() / steps
                currentGain = start + (target - start) * t
                applyImmediatePlayerGain()
                delay(stepDelayMs)
            }
            currentGain = target
            applyImmediatePlayerGain()
        }
    }

    private fun applyImmediatePlayerGain() {
        activePlayer?.let { mp ->
            val effective = (currentGain * incomingMixFactor * backgroundMusicVolume * duckMultiplier).coerceIn(0f, 1f)
            runCatching { mp.setVolume(effective, effective) }
        }
        fadingOutPlayer?.let { outgoing ->
            val effectiveOut = (outgoingMixGain * backgroundMusicVolume * duckMultiplier).coerceIn(0f, 1f)
            runCatching { outgoing.setVolume(effectiveOut, effectiveOut) }
        }
    }

    private fun targetGainForScene(scene: AudioScene): Float = when (scene) {
        AudioScene.HUB -> HUB_MUSIC_GAIN
        AudioScene.ARENA -> ARENA_MUSIC_GAIN
        AudioScene.GAME_OVER -> GAME_OVER_MUSIC_GAIN
    }

    private fun cooldownForCue(cue: SoundCue): Long = when (cue) {
        SoundCue.FOOD_EAT -> 75L
        SoundCue.LOOT_EAT -> 75L
        SoundCue.UI_TAP -> 45L
        SoundCue.BOOST_BLOCKED -> 350L
        SoundCue.WALL_PROXIMITY -> 420L
        SoundCue.PHASE_SHIFT_ACTIVATE -> 120L
        SoundCue.PHASE_SHIFT_WARNING -> 180L
        else -> 0L
    }

    private fun playbackRateForCue(cue: SoundCue, nowMs: Long): Float = when (cue) {
        SoundCue.FOOD_EAT -> {
            if (nowMs - lastFoodElapsedMs > 550L) {
                foodStreakStep = 0
            } else {
                foodStreakStep = (foodStreakStep + 1).coerceAtMost(6)
            }
            lastFoodElapsedMs = nowMs
            0.94f + foodStreakStep * 0.035f
        }
        SoundCue.LOOT_EAT -> {
            val step = (nowMs % 3L).toInt()
            0.98f + step * 0.04f
        }
        SoundCue.UI_TAP -> 0.98f + ((nowMs % 5L) * 0.01f)
        SoundCue.PHASE_SHIFT_ACTIVATE -> {
            phaseWarningStep = 0
            1.0f
        }
        SoundCue.PHASE_SHIFT_WARNING -> {
            if (nowMs - lastPhaseWarningElapsedMs > 900L) {
                phaseWarningStep = 0
            } else {
                phaseWarningStep = (phaseWarningStep + 1).coerceAtMost(4)
            }
            lastPhaseWarningElapsedMs = nowMs
            0.96f + phaseWarningStep * 0.075f
        }
        else -> 1.0f
    }

    private fun volumeForCue(cue: SoundCue): Float = when (cue) {
        SoundCue.FOOD_EAT -> 0.34f
        SoundCue.LOOT_EAT -> 0.56f
        SoundCue.BOOSTER_COLLECT -> 0.80f
        SoundCue.BOOST_IGNITION -> 0.68f
        SoundCue.BOOST_BLOCKED -> 0.55f
        SoundCue.ELIMINATION -> 0.86f
        SoundCue.GAME_OVER -> 0.82f
        SoundCue.UI_TAP -> 0.42f
        SoundCue.STORE_PURCHASE -> 0.80f
        SoundCue.CHALLENGE_CLAIM -> 0.84f
        SoundCue.WALL_PROXIMITY -> 0.36f
        SoundCue.PHASE_SHIFT_ACTIVATE -> 0.84f
        SoundCue.PHASE_SHIFT_WARNING -> 0.56f
    }

    private fun priorityForCue(cue: SoundCue): Int = when (cue) {
        SoundCue.GAME_OVER,
        SoundCue.ELIMINATION,
        SoundCue.CHALLENGE_CLAIM,
        SoundCue.STORE_PURCHASE,
        SoundCue.PHASE_SHIFT_ACTIVATE,
        -> 3
        SoundCue.BOOSTER_COLLECT,
        SoundCue.BOOST_IGNITION,
        SoundCue.BOOST_BLOCKED,
        SoundCue.PHASE_SHIFT_WARNING,
        -> 2
        else -> 1
    }

    internal companion object {
        const val MAX_STREAMS = 10
        const val HUB_MUSIC_GAIN = 0.26f
        const val ARENA_MUSIC_GAIN = 0.38f
        const val GAME_OVER_MUSIC_GAIN = 0.18f
        const val DUCK_FACTOR = 0.30f
        const val CROSSFADE_DURATION_MS = 720L
        const val CROSSFADE_STEPS = 16
    }
}
