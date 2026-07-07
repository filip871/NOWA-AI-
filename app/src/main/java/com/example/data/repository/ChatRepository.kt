package com.example.data.repository

import com.example.BuildConfig
import com.example.data.api.Content
import com.example.data.api.GenerateContentRequest
import com.example.data.api.Part
import com.example.data.api.RetrofitClient
import com.example.data.database.MessageDao
import com.example.data.database.MessageEntity
import kotlinx.coroutines.flow.Flow

class ChatRepository(private val messageDao: MessageDao) {

    val allMessages: Flow<List<MessageEntity>> = messageDao.getAllMessages()

    suspend fun sendMessageToAi(prompt: String, conversationHistory: List<MessageEntity>): Result<String> {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            return Result.failure(Exception("KLUCZ_API_BRAK"))
        }

        // Map history from database to Gemini Content list
        val contents = mutableListOf<Content>()
        
        // We only take the last 20 messages to prevent hitting token/context limits in a prototype.
        val recentHistory = conversationHistory.takeLast(20)
        
        for (msg in recentHistory) {
            val role = when (msg.role) {
                "user" -> "user"
                else -> "model"
            }
            contents.add(
                Content(
                    role = role,
                    parts = listOf(Part(text = msg.text))
                )
            )
        }
        
        // Add current user prompt
        contents.add(
            Content(
                role = "user",
                parts = listOf(Part(text = prompt))
            )
        )

        val request = GenerateContentRequest(
            contents = contents
        )

        return try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            val reply = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
            if (reply != null) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Brak odpowiedzi od asystenta."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveMessage(role: String, text: String) {
        messageDao.insertMessage(MessageEntity(role = role, text = text))
    }

    suspend fun clearHistory() {
        messageDao.clearChat()
    }
}
