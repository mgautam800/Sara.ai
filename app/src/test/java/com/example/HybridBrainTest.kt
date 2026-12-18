package com.example

import com.example.core.ai.OnlineAiProvider
import com.example.core.device.DeviceActionExecutor
import com.example.core.device.LocalExecutionResult
import com.example.core.device.NetworkStatus
import com.example.core.engine.CommandProgress
import com.example.core.engine.OfflineHybridBrain
import com.example.core.engine.OfflineMemoryItem
import com.example.core.engine.OfflineSyncQueue
import com.example.core.engine.SaraCommandEngine
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.SystemTelemetry
import com.example.core.voice.SpeechResponseEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridBrainTest {

    @Test
    fun `offline brain evaluates arithmetic percentages unit conversions and memory recall`() {
        val brain = OfflineHybridBrain()

        val math = brain.generateReply("25 * 4 + 10", LanguageMode.HINGLISH)
        assertTrue(math.text.contains("110"))
        assertFalse(math.shouldQueueForOnlineSync)

        val pct = brain.generateReply("15% of 200", LanguageMode.ENGLISH)
        assertTrue(pct.text.contains("30"))
        assertFalse(pct.shouldQueueForOnlineSync)

        val conv = brain.generateReply("5 kg to g", LanguageMode.HINGLISH)
        assertTrue(conv.text.contains("5000"))

        val mem = brain.generateReply(
            rawPrompt = "meri shop ki memory batao",
            languageMode = LanguageMode.HINGLISH,
            memories = listOf(OfflineMemoryItem("Shop Timing", "Morning 9 AM to 9 PM", "BUSINESS")),
        )
        assertTrue(mem.text.contains("Shop Timing"))
        assertTrue(mem.text.contains("Morning 9 AM"))
        assertFalse(mem.shouldQueueForOnlineSync)
    }

    @Test
    fun `offline brain flags open-ended prompts for automatic online sync`() {
        val brain = OfflineHybridBrain()
        val reply = brain.generateReply(
            rawPrompt = "Explain quantum computing in simple words",
            languageMode = LanguageMode.HINGLISH,
            cloudFallbackNote = true,
        )
        assertTrue(reply.shouldQueueForOnlineSync)
        assertTrue(reply.text.contains("Offline Hybrid"))
        assertTrue(reply.text.contains("Offline mode active"))
    }

    @Test
    fun `offline sync queue deduplicates caps and drains pending queries`() {
        val queue = OfflineSyncQueue(maxCapacity = 3)
        queue.enqueue("Prompt A", 1L, LanguageMode.HINGLISH)
        queue.enqueue("prompt a", 1L, LanguageMode.HINGLISH) // duplicate ignored
        queue.enqueue("Prompt B", 1L, LanguageMode.HINDI)
        queue.enqueue("Prompt C", 1L, LanguageMode.ENGLISH)
        queue.enqueue("Prompt D", 1L, LanguageMode.HINGLISH) // drops oldest ("Prompt A")

        assertEquals(3, queue.size())
        val drained = queue.drainAll()
        assertEquals(listOf("Prompt B", "Prompt C", "Prompt D"), drained.map { it.prompt })
        assertEquals(0, queue.size())
    }

    @Test
    fun `command engine seamlessly merges into offline hybrid brain when cloud AI fails`() = runTest {
        val noOpDevice = object : DeviceActionExecutor {
            override fun executeLocalIntent(
                rawCommand: String,
                telemetry: SystemTelemetry,
                networkStatus: NetworkStatus,
            ): LocalExecutionResult = LocalExecutionResult(handled = false, message = "", agentId = AgentId.PERSONAL_ASSISTANT)
        }
        val failingOnline = object : OnlineAiProvider {
            override fun streamResponse(userCommand: String, languageMode: LanguageMode): Flow<String> = flow {
                throw IllegalStateException("Cloud unreachable in test")
            }
        }
        val engine = SaraCommandEngine(deviceExecutor = noOpDevice, onlineAiProvider = failingOnline)

        val events = engine.executeCommand(
            rawCommand = "12 * 12 kitna hota hai",
            effectiveRunMode = EffectiveRunMode.ONLINE,
            languageMode = LanguageMode.HINGLISH,
            telemetry = SystemTelemetry(80, false, "80%"),
            networkStatus = NetworkStatus(true, "Wi-Fi"),
        ).toList()

        val completed = events.last() as CommandProgress.Completed
        assertFalse(completed.isError)
        assertEquals(EffectiveRunMode.OFFLINE, completed.runMode)
        assertTrue(completed.finalText.contains("144"))
    }

    @Test
    fun `speech sanitizer cleans markdown and splits long replies cleanly`() {
        val cleaned = SpeechResponseEngine.sanitizeForSpeech("## **Namaste** `SARA` ready http://127.0.0.1:8765\nNext step")
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("http://"))

        val longText = "Sentence one is clear. ".repeat(25).trim()
        val chunks = SpeechResponseEngine.splitIntoSpeechChunks(longText, maxChunkChars = 180)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 180 })
    }
}
