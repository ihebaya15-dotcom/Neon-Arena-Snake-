package com.example.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R
import java.util.EnumMap

/**
 * Low-latency arcade sound manager backed by Android's [SoundPool].
 *
 * Preloads synthesized neon-arcade WAV clips from `res/raw/` into memory and
 * mixes up to [MAX_STREAMS] concurrent cues without stalling the 60 FPS loop.
 */
class SoundManager(
    context: Context,
    initialMuted: Boolean = false,
) : SoundPlayer {

    private val soundPool: SoundPool
    private val soundIds = EnumMap<SoundCue, Int>(SoundCue::class.java)
    private val loadedSoundIds = HashSet<Int>(SoundCue.entries.size)

    @Volatile
    var isMuted: Boolean = initialMuted
        private set

    @Volatile
    private var isReleased: Boolean = false

    init {
        val appContext = context.applicationContext
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(audioAttributes)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                synchronized(loadedSoundIds) {
                    loadedSoundIds.add(sampleId)
                }
            }
        }

        soundIds[SoundCue.BOOSTER_COLLECT] = soundPool.load(appContext, R.raw.sfx_booster_collect, 1)
        soundIds[SoundCue.BOOST_IGNITION] = soundPool.load(appContext, R.raw.sfx_boost_ignition, 1)
        soundIds[SoundCue.ELIMINATION] = soundPool.load(appContext, R.raw.sfx_elimination, 1)
        soundIds[SoundCue.GAME_OVER] = soundPool.load(appContext, R.raw.sfx_game_over, 1)
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted && !isReleased) {
            soundPool.autoPause()
        }
    }

    override fun play(cue: SoundCue) {
        if (isMuted || isReleased) return
        val sampleId = soundIds[cue] ?: return
        val isReady = synchronized(loadedSoundIds) { sampleId in loadedSoundIds }
        if (!isReady) return

        val volume = when (cue) {
            SoundCue.BOOSTER_COLLECT -> 0.85f
            SoundCue.BOOST_IGNITION -> 0.72f
            SoundCue.ELIMINATION -> 0.88f
            SoundCue.GAME_OVER -> 0.82f
        }
        soundPool.play(sampleId, volume, volume, 1, 0, 1.0f)
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        synchronized(loadedSoundIds) {
            loadedSoundIds.clear()
        }
        soundIds.clear()
        soundPool.release()
    }

    private companion object {
        const val MAX_STREAMS = 6
    }
}
