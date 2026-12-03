package com.example.game.audio

/**
 * Pure Kotlin audio cue identifiers emitted by [com.example.game.engine.ArenaEngine]
 * and dispatched by [SoundPlayer] / [SoundManager] without coupling engine math to Android APIs.
 */
enum class SoundCue {
    BOOSTER_COLLECT,
    BOOST_IGNITION,
    ELIMINATION,
    GAME_OVER,
}

fun interface SoundPlayer {
    fun play(cue: SoundCue)
}
