package com.example.game.audio

import com.example.R

enum class MusicTrack(
    val id: String,
    val titleResId: Int,
    val subtitleResId: Int,
    val bpmLabel: String,
    val rawResId: Int,
) {
    NEON_PULSE(
        id = "bgm_neon_pulse",
        titleResId = R.string.music_neon_pulse_title,
        subtitleResId = R.string.music_neon_pulse_desc,
        bpmLabel = "118 BPM",
        rawResId = R.raw.bgm_neon_pulse,
    ),
    CYBER_DRIFT(
        id = "bgm_cyber_drift",
        titleResId = R.string.music_cyber_drift_title,
        subtitleResId = R.string.music_cyber_drift_desc,
        bpmLabel = "96 BPM",
        rawResId = R.raw.bgm_cyber_drift,
    ),
    HYPERDRIVE_GRID(
        id = "bgm_hyperdrive_grid",
        titleResId = R.string.music_hyperdrive_grid_title,
        subtitleResId = R.string.music_hyperdrive_grid_desc,
        bpmLabel = "132 BPM",
        rawResId = R.raw.bgm_hyperdrive_grid,
    ),
    VOID_HORIZON(
        id = "bgm_void_horizon",
        titleResId = R.string.music_void_horizon_title,
        subtitleResId = R.string.music_void_horizon_desc,
        bpmLabel = "88 BPM",
        rawResId = R.raw.bgm_void_horizon,
    );

    companion object {
        val defaultPlaylistIds: Set<String> by lazy {
            entries.mapTo(LinkedHashSet()) { it.id }
        }

        fun byId(id: String): MusicTrack = entries.firstOrNull { it.id == id } ?: NEON_PULSE

        fun orderedPlaylist(ids: Set<String>): List<MusicTrack> {
            val filtered = entries.filter { it.id in ids }
            return filtered.ifEmpty { listOf(NEON_PULSE) }
        }
    }
}

enum class AudioScene {
    HUB,
    ARENA,
    GAME_OVER,
}

interface BackgroundMusicController {
    fun setMusicEnabled(enabled: Boolean)
    fun selectTrack(track: MusicTrack)
    fun setScene(scene: AudioScene)
    fun triggerDuck(durationMs: Long = 420L)
    fun setSceneTracks(hubTrack: MusicTrack, arenaTrack: MusicTrack) {}
    fun setPlaylist(tracks: List<MusicTrack>, autoAdvance: Boolean) {}
    fun skipToNextTrack() {}
}
