package com.example.data.repository

import com.example.data.local.MemoryCategory
import com.example.data.local.MemoryDao
import com.example.data.local.MemoryEntity
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class MemoryRepository(private val memoryDao: MemoryDao) {

    val allMemories: Flow<List<MemoryEntity>> = memoryDao.observeAll()

    fun searchMemories(query: String): Flow<List<MemoryEntity>> {
        return if (query.isBlank()) memoryDao.observeAll() else memoryDao.search(query.trim())
    }

    suspend fun getAllOnce(): List<MemoryEntity> = memoryDao.getAllOnce()

    suspend fun saveApprovedMemory(
        category: MemoryCategory,
        title: String,
        content: String,
        userApproved: Boolean,
    ): Long {
        require(userApproved) { "Sensitive or personal memory cannot be saved without explicit user approval." }
        val now = System.currentTimeMillis()
        return memoryDao.insert(
            MemoryEntity(
                category = category.name,
                title = title.trim().ifBlank { category.label },
                content = content.trim(),
                isUserApproved = true,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun updateMemory(memory: MemoryEntity, newTitle: String, newContent: String, newCategory: MemoryCategory) {
        memoryDao.update(
            memory.copy(
                title = newTitle.trim(),
                content = newContent.trim(),
                category = newCategory.name,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteMemory(memory: MemoryEntity) {
        memoryDao.delete(memory)
    }

    suspend fun clearAllMemories() {
        memoryDao.clearAll()
    }

    suspend fun exportMemoriesAsJson(): String {
        val items = memoryDao.getAllOnce()
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("category", item.category)
                    put("title", item.title)
                    put("content", item.content)
                    put("userApproved", item.isUserApproved)
                    put("createdAt", item.createdAt)
                    put("updatedAt", item.updatedAt)
                },
            )
        }
        return JSONObject().apply {
            put("app", "SARA Ultimate")
            put("exportedAt", System.currentTimeMillis())
            put("count", items.size)
            put("memories", array)
        }.toString(2)
    }
}
