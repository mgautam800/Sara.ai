package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.ContextManager
import com.example.core.engine.ExecutionHistory
import com.example.core.model.AgentId
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.data.local.MemoryCategory
import com.example.data.local.MessageRole
import com.example.data.local.SaraDatabase
import com.example.data.local.SaraPreferencesStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MemoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemoryRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: SaraDatabase
    private lateinit var memoryRepo: MemoryRepository
    private lateinit var convRepo: ConversationRepository
    private lateinit var prefsStore: SaraPreferencesStore
    private lateinit var executionHistory: ExecutionHistory

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SaraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        memoryRepo = MemoryRepository(db.memoryDao())
        convRepo = ConversationRepository(db.conversationDao())
        prefsStore = SaraPreferencesStore(context)
        executionHistory = ExecutionHistory(db.executionHistoryDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unapproved sensitive memory throws and is never saved`() = runTest {
        memoryRepo.saveApprovedMemory(
            category = MemoryCategory.PERSONAL_FACT,
            title = "Secret",
            content = "Do not save silently",
            userApproved = false,
        )
    }

    @Test
    fun `approved memory supports save search update delete export and clear`() = runTest {
        memoryRepo.saveApprovedMemory(
            category = MemoryCategory.BUSINESS,
            title = "Shop Name",
            content = "Shree Mobile Repair Center",
            userApproved = true,
        )
        memoryRepo.saveApprovedMemory(
            category = MemoryCategory.TASK,
            title = "Display Stock",
            content = "Order Nothing Phone 1 OLED screens",
            userApproved = true,
        )

        val searched = memoryRepo.searchMemories("Shree").first()
        assertEquals(1, searched.size)
        assertEquals("Shop Name", searched.first().title)

        val firstItem = searched.first()
        memoryRepo.updateMemory(firstItem, "Primary Shop", "Shree Mobile & Parts", MemoryCategory.BUSINESS)
        val afterUpdate = memoryRepo.searchMemories("Parts").first()
        assertEquals("Primary Shop", afterUpdate.first().title)

        val json = memoryRepo.exportMemoriesAsJson()
        assertTrue(json.contains("Shree Mobile & Parts"))
        assertTrue(json.contains("SARA Ultimate"))

        memoryRepo.deleteMemory(afterUpdate.first())
        assertEquals(1, memoryRepo.getAllOnce().size)

        memoryRepo.clearAllMemories()
        assertEquals(0, memoryRepo.getAllOnce().size)
    }

    @Test
    fun `context manager builds alternating multi turn history with approved memory`() = runTest {
        memoryRepo.saveApprovedMemory(
            category = MemoryCategory.PREFERENCE,
            title = "Language",
            content = "User prefers crisp Hinglish replies",
            userApproved = true,
        )
        val convId = convRepo.createNewConversation("Repair Query")
        convRepo.appendMessage(convId, MessageRole.USER, "Display price kya hai?", AgentId.BUSINESS_MANAGER, EffectiveRunMode.ONLINE)
        convRepo.appendMessage(convId, MessageRole.SARA, "OLED panel 3500 se start hota hai.", AgentId.BUSINESS_MANAGER, EffectiveRunMode.ONLINE)
        val currentUserMsgId = convRepo.appendMessage(convId, MessageRole.USER, "Aur installation time?", AgentId.BUSINESS_MANAGER, EffectiveRunMode.ONLINE)

        val ctxMgr = ContextManager(convRepo, memoryRepo, prefsStore)
        val built = ctxMgr.buildMultiTurnContext(
            conversationId = convId,
            languageMode = LanguageMode.HINGLISH,
            excludeLatestMessageId = currentUserMsgId,
        )

        assertTrue(built.systemPrompt.contains("Shree") || built.systemPrompt.contains("Hinglish replies"))
        assertEquals(2, built.history.size)
        assertEquals("user", built.history[0].role)
        assertEquals("model", built.history[1].role)

        executionHistory.recordExecution("Test", "CONVERSATION", AgentId.PERSONAL_ASSISTANT, true, "OK")
        assertEquals("SUCCESS", executionHistory.getLatest()?.status)
    }
}
