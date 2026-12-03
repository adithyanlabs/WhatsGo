package com.whatsgo.app.core

/** Experimental: voice notes are sent with a length of the user's choosing instead of their real one. Off by default. */
const val FAKE_VOICE_SECONDS_KEY = "fake_voice_seconds_on"

/** The length to send, in seconds, kept as the digits typed. */
const val FAKE_VOICE_SECONDS_VALUE_KEY = "fake_voice_seconds"

/** The seconds typed, or null when it is empty, not a number, below 1, or too large for a whole number (about 2.1 billion). */
fun parseFakeVoiceSeconds(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it >= 1 }

/**
 * The seconds a voice note is sent with: the chosen length while the setting is on and has a usable
 * value, otherwise the real one. Only the number shown to the receiver changes, not the sound.
 */
fun voiceSecondsToSend(real: Int, enabled: Boolean, custom: Int?): Int = if (enabled && custom != null) custom else real
