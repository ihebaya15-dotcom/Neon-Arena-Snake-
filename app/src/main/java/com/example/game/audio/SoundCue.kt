package com.example.game.audio

/**
 * Pure Kotlin audio cue identifiers emitted by [com.example.game.engine.ArenaEngine]
 * and UI interactions, dispatched by [SoundPlayer] / [SoundManager] without coupling
 * game logic to Android APIs.
 */
enum class SoundCue {
    FOOD_EAT,
    LOOT_EAT,
    BOOSTER_COLLECT,
    BOOST_IGNITION,
    BOOST_BLOCKED,
    ELIMINATION,
    GAME_OVER,
    UI_TAP,
    STORE_PURCHASE,
    CHALLENGE_CLAIM,
    WALL_PROXIMITY,
    PHASE_SHIFT_ACTIVATE,
    PHASE_SHIFT_WARNING,
}

fun interface SoundPlayer {
    fun play(cue: SoundCue)
}
