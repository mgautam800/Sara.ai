package com.example

import com.example.core.engine.CommandClassifier
import com.example.core.engine.CommandIntentType
import com.example.core.model.AgentId
import com.example.core.voice.SaraAudioSessionManager
import com.example.core.voice.VoiceActivityDetector
import com.example.core.voice.WakeWordEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandClassifierTest {

    private val classifier = CommandClassifier(screenCaptureManager = null)

    @Test
    fun `all hindi hinglish and english screenshot commands route to SCREENSHOT intent`() {
        val prompts = listOf(
            "SARA screenshot lo",
            "screen ka photo lo",
            "current screen capture karo",
            "is screen ko save karo",
            "take a screenshot",
            "स्क्रीनशॉट लो",
        )
        prompts.forEach { prompt ->
            val result = classifier.classify(prompt)
            assertEquals("Expected SCREENSHOT for '$prompt'", CommandIntentType.SCREENSHOT, result.intentType)
            assertEquals(AgentId.VISION, result.suggestedAgent)
        }
    }

    @Test
    fun `phone control memory diagnostics and business intents classify cleanly`() {
        assertEquals(CommandIntentType.PHONE_CONTROL, classifier.classify("Torch on karo").intentType)
        assertEquals(CommandIntentType.PHONE_CONTROL, classifier.classify("Battery kitni hai?").intentType)
        assertEquals(CommandIntentType.DIAGNOSTICS, classifier.classify("Run SARA health check").intentType)

        val memSave = classifier.classify("Yaad rakhna mera shop name Shree Mobile hai")
        assertEquals(CommandIntentType.MEMORY_SAVE, memSave.intentType)
        assertTrue(memSave.memorySaveDraft?.contains("Shree Mobile") == true)

        assertEquals(CommandIntentType.MEMORY_QUERY, classifier.classify("meri memory dikhao").intentType)
        assertEquals(CommandIntentType.BUSINESS_TASK, classifier.classify("Shop ki daily sale kaise badhaye?").intentType)
        assertEquals(CommandIntentType.CONVERSATION, classifier.classify("Mujhe Kotlin coroutines samjhao").intentType)
    }

    @Test
    fun `wake word detection and stripping work for hey sara and hindi wake phrase`() {
        val wakeEngine = WakeWordEngine(SaraAudioSessionManager())
        assertTrue(wakeEngine.matchesWakePhrase("Hey SARA screenshot lo"))
        assertTrue(wakeEngine.matchesWakePhrase("हे सारा बैटरी बताओ"))
        assertFalse(wakeEngine.matchesWakePhrase("Open YouTube"))

        assertEquals("screenshot lo", wakeEngine.stripWakePhrase("Hey SARA screenshot lo"))
    }

    @Test
    fun `voice activity detector distinguishes silence from speech energy`() {
        val vad = VoiceActivityDetector(speechRmsThreshold = 900f)
        val silence = ShortArray(320) { 0 }
        val speech = ShortArray(320) { 3200 }

        val silenceResult = vad.analyzeFrame(silence, silence.size)
        val speechResult = vad.analyzeFrame(speech, speech.size)

        assertFalse(silenceResult.isSpeechActive)
        assertTrue(speechResult.isSpeechActive)
        assertTrue(speechResult.normalizedLevel > silenceResult.normalizedLevel)
    }

    @Test
    fun `gemini capabilities classify google research coding form fill uninstall and unlock cleanly`() {
        val research = classifier.classify("Google par Nothing company ke baare me batao")
        assertEquals(CommandIntentType.GOOGLE_RESEARCH, research.intentType)
        assertEquals(AgentId.WEB_RESEARCH, research.suggestedAgent)
        assertTrue(research.webSearchQuery?.contains("Nothing", ignoreCase = true) == true)

        val coding = classifier.classify("Kotlin mein stopwatch ka code likho")
        assertEquals(CommandIntentType.CODING, coding.intentType)
        assertEquals(AgentId.DEVELOPER, coding.suggestedAgent)

        val form = classifier.classify("Job application form fill karo")
        assertEquals(CommandIntentType.FORM_FILL, form.intentType)
        assertEquals(AgentId.PERSONAL_ASSISTANT, form.suggestedAgent)

        val note = classifier.classify("Note likho aur yaad rakho kal 10 baje meeting hai")
        assertEquals(CommandIntentType.MEMORY_SAVE, note.intentType)
        assertTrue(note.memorySaveDraft?.contains("meeting", ignoreCase = true) == true)

        val uninstall = classifier.classify("WhatsApp apk uninstall karo")
        assertEquals(CommandIntentType.PHONE_CONTROL, uninstall.intentType)

        val unlock = classifier.classify("Mera mobile unlock karo")
        assertEquals(CommandIntentType.PHONE_CONTROL, unlock.intentType)
        assertEquals(AgentId.SECURITY, unlock.suggestedAgent)
    }

    @Test
    fun `voice profile manager verifies enrolled personal passphrase accurately`() {
        val enrolled = "Hey SARA mera naam Gautam hai"
        assertTrue(
            com.example.core.voice.VoiceProfileManager.matchesEnrolledPassphrase(
                spokenText = "Hey sara, mera naam gautam hai!",
                enrolledPhrase = enrolled,
            ),
        )
        assertFalse(
            com.example.core.voice.VoiceProfileManager.matchesEnrolledPassphrase(
                spokenText = "Open YouTube",
                enrolledPhrase = enrolled,
            ),
        )
    }

    @Test
    fun `system voice control media ringer and settings shortcuts classify as PHONE_CONTROL`() {
        val commands = listOf(
            "Next song",
            "Gaana roko",
            "Previous track",
            "Silent mode",
            "Vibrate mode",
            "Brightness badhao",
            "Hotspot settings kholo",
            "Location settings kholo",
        )
        commands.forEach { cmd ->
            val result = classifier.classify(cmd)
            assertEquals("Expected PHONE_CONTROL for '$cmd'", CommandIntentType.PHONE_CONTROL, result.intentType)
        }
    }
}
