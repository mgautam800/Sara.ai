package com.example.core.voice

/**
 * Manages SARA's in-app personal Voice Passphrase enrollment and verification.
 * Note: Android 15 prohibits third-party apps from unlocking the device OS lock screen
 * or bypassing PIN/fingerprint authentication. Voice Passphrase verification protects
 * in-app SARA actions cleanly within Android security rules.
 */
object VoiceProfileManager {

    fun normalizePhrase(raw: String): String {
        return raw.lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun matchesEnrolledPassphrase(
        spokenText: String,
        enrolledPhrase: String,
    ): Boolean {
        val target = normalizePhrase(enrolledPhrase)
        val spoken = normalizePhrase(spokenText)
        if (target.isBlank() || spoken.isBlank()) return false
        if (spoken.contains(target)) return true

        val targetTokens = target.split(" ").filter { it.length >= 2 }
        if (targetTokens.isEmpty()) return false
        val spokenTokens = spoken.split(" ").toSet()
        val matchedCount = targetTokens.count { it in spokenTokens }
        return matchedCount.toFloat() / targetTokens.size.toFloat() >= 0.75f
    }

    fun android15SecurityExplanation(): String {
        return "Android 15 security rules block any third-party app from unlocking the phone's system PIN/Fingerprint lock screen by voice or running when the phone is completely powered OFF. " +
            "However, SARA's Foreground Service stays active when minimized or screen-locked (with Unrestricted battery), and your enrolled Voice Passphrase unlocks protected actions inside SARA."
    }
}
