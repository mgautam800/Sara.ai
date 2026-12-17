package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.LanguageMode
import com.example.core.model.OperatingMode
import com.example.core.model.VoiceGender
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.saraPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "sara_preferences")

data class SaraUserPreferences(
    val languageMode: LanguageMode = LanguageMode.HINGLISH,
    val operatingMode: OperatingMode = OperatingMode.AUTO,
    val voiceGender: VoiceGender = VoiceGender.FEMALE,
    val speechSpeed: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speakResponsesAloud: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val micPrivacyEnabled: Boolean = true,
    val notifyOnBoot: Boolean = true,
    val useMemoryInContext: Boolean = true,
    val continuousHandsFreeMode: Boolean = false,
    val voiceProfileEnrolled: Boolean = false,
    val enrolledVoicePhrase: String = "",
    val confirmBeforeMessages: Boolean = true,
    val confirmBeforeSocialActions: Boolean = true,
    val confirmBeforePurchases: Boolean = true,
    val allowCloudScreenUpload: Boolean = false,
)

class SaraPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.saraPrefsDataStore

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_mode")
        val OPERATING_MODE = stringPreferencesKey("operating_mode")
        val VOICE_GENDER = stringPreferencesKey("voice_gender")
        val SPEECH_SPEED = floatPreferencesKey("speech_speed")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val SPEAK_ALOUD = booleanPreferencesKey("speak_aloud")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val MIC_PRIVACY_ENABLED = booleanPreferencesKey("mic_privacy_enabled")
        val NOTIFY_ON_BOOT = booleanPreferencesKey("notify_on_boot")
        val USE_MEMORY_IN_CONTEXT = booleanPreferencesKey("use_memory_in_context")
        val CONTINUOUS_HANDS_FREE = booleanPreferencesKey("continuous_hands_free")
        val VOICE_PROFILE_ENROLLED = booleanPreferencesKey("voice_profile_enrolled")
        val ENROLLED_VOICE_PHRASE = stringPreferencesKey("enrolled_voice_phrase")
        val CONFIRM_BEFORE_MESSAGES = booleanPreferencesKey("confirm_before_messages")
        val CONFIRM_BEFORE_SOCIAL = booleanPreferencesKey("confirm_before_social")
        val CONFIRM_BEFORE_PURCHASES = booleanPreferencesKey("confirm_before_purchases")
        val ALLOW_CLOUD_SCREEN_UPLOAD = booleanPreferencesKey("allow_cloud_screen_upload")
    }

    val preferencesFlow: Flow<SaraUserPreferences> = dataStore.data.map { prefs ->
        SaraUserPreferences(
            languageMode = prefs[Keys.LANGUAGE]?.let { runCatching { LanguageMode.valueOf(it) }.getOrNull() }
                ?: LanguageMode.HINGLISH,
            operatingMode = prefs[Keys.OPERATING_MODE]?.let { runCatching { OperatingMode.valueOf(it) }.getOrNull() }
                ?: OperatingMode.AUTO,
            voiceGender = prefs[Keys.VOICE_GENDER]?.let { runCatching { VoiceGender.valueOf(it) }.getOrNull() }
                ?: VoiceGender.FEMALE,
            speechSpeed = prefs[Keys.SPEECH_SPEED] ?: 1.0f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.0f,
            speakResponsesAloud = prefs[Keys.SPEAK_ALOUD] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            micPrivacyEnabled = prefs[Keys.MIC_PRIVACY_ENABLED] ?: true,
            notifyOnBoot = prefs[Keys.NOTIFY_ON_BOOT] ?: true,
            useMemoryInContext = prefs[Keys.USE_MEMORY_IN_CONTEXT] ?: true,
            continuousHandsFreeMode = prefs[Keys.CONTINUOUS_HANDS_FREE] ?: false,
            voiceProfileEnrolled = prefs[Keys.VOICE_PROFILE_ENROLLED] ?: false,
            enrolledVoicePhrase = prefs[Keys.ENROLLED_VOICE_PHRASE].orEmpty(),
            confirmBeforeMessages = prefs[Keys.CONFIRM_BEFORE_MESSAGES] ?: true,
            confirmBeforeSocialActions = prefs[Keys.CONFIRM_BEFORE_SOCIAL] ?: true,
            confirmBeforePurchases = prefs[Keys.CONFIRM_BEFORE_PURCHASES] ?: true,
            allowCloudScreenUpload = prefs[Keys.ALLOW_CLOUD_SCREEN_UPLOAD] ?: false,
        )
    }

    suspend fun getSnapshot(): SaraUserPreferences = preferencesFlow.first()

    suspend fun updateLanguage(mode: LanguageMode) {
        dataStore.edit { it[Keys.LANGUAGE] = mode.name }
    }

    suspend fun updateOperatingMode(mode: OperatingMode) {
        dataStore.edit { it[Keys.OPERATING_MODE] = mode.name }
    }

    suspend fun updateVoiceGender(gender: VoiceGender) {
        dataStore.edit { it[Keys.VOICE_GENDER] = gender.name }
    }

    suspend fun updateSpeechSpeed(speed: Float) {
        dataStore.edit { it[Keys.SPEECH_SPEED] = speed.coerceIn(0.6f, 1.6f) }
    }

    suspend fun updateSpeechPitch(pitch: Float) {
        dataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.7f, 1.4f) }
    }

    suspend fun updateSpeakAloud(enabled: Boolean) {
        dataStore.edit { it[Keys.SPEAK_ALOUD] = enabled }
    }

    suspend fun updateWakeWordEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun updateMicPrivacyEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MIC_PRIVACY_ENABLED] = enabled }
    }

    suspend fun updateNotifyOnBoot(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_ON_BOOT] = enabled }
    }

    suspend fun updateUseMemoryInContext(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_MEMORY_IN_CONTEXT] = enabled }
    }

    suspend fun updateContinuousHandsFree(enabled: Boolean) {
        dataStore.edit { it[Keys.CONTINUOUS_HANDS_FREE] = enabled }
    }

    suspend fun saveVoiceProfile(enrolled: Boolean, phrase: String) {
        dataStore.edit {
            it[Keys.VOICE_PROFILE_ENROLLED] = enrolled
            it[Keys.ENROLLED_VOICE_PHRASE] = phrase.trim()
        }
    }

    suspend fun updateConfirmBeforeMessages(enabled: Boolean) {
        dataStore.edit { it[Keys.CONFIRM_BEFORE_MESSAGES] = enabled }
    }

    suspend fun updateConfirmBeforeSocialActions(enabled: Boolean) {
        dataStore.edit { it[Keys.CONFIRM_BEFORE_SOCIAL] = enabled }
    }

    suspend fun updateConfirmBeforePurchases(enabled: Boolean) {
        dataStore.edit { it[Keys.CONFIRM_BEFORE_PURCHASES] = enabled }
    }

    suspend fun updateAllowCloudScreenUpload(enabled: Boolean) {
        dataStore.edit { it[Keys.ALLOW_CLOUD_SCREEN_UPLOAD] = enabled }
    }
}
