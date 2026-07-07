package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.database.MessageEntity
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val repository = ChatRepository(db.messageDao())

    val messages: StateFlow<List<MessageEntity>> = repository.allMessages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _isApiKeyMissing = MutableStateFlow(false)
    val isApiKeyMissing: StateFlow<Boolean> = _isApiKeyMissing.asStateFlow()

    init {
        checkApiKey()
    }

    fun checkApiKey() {
        val apiKey = com.example.BuildConfig.GEMINI_API_KEY
        _isApiKeyMissing.value = apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY"
    }

    fun onInputTextChanged(text: String) {
        _inputText.value = text
    }

    fun sendMessage() {
        val textToSend = _inputText.value.trim()
        if (textToSend.isEmpty() || _isSending.value) return

        viewModelScope.launch {
            // Save user message immediately to local Room DB
            repository.saveMessage(role = "user", text = textToSend)
            _inputText.value = "" // clear input immediately
            _isSending.value = true

            // Get current message logs for multi-turn history
            val history = messages.value
            val result = repository.sendMessageToAi(textToSend, history)

            result.fold(
                onSuccess = { reply ->
                    repository.saveMessage(role = "model", text = reply)
                },
                onFailure = { error ->
                    if (error.message == "KLUCZ_API_BRAK") {
                        _isApiKeyMissing.value = true
                        repository.saveMessage(
                            role = "model",
                            text = "⚠️ Brak klucza API Gemini! Proszę dodać klucz GEMINI_API_KEY w panelu Secrets (Kłódka) po lewej stronie w Google AI Studio, aby aktywować czat."
                        )
                    } else {
                        repository.saveMessage(
                            role = "model",
                            text = "❌ Błąd komunikacji: ${error.localizedMessage ?: "Nieznany błąd sieci"}. Upewnij się, że masz połączenie z Internetem i poprawny klucz API."
                        )
                    }
                }
            )
            _isSending.value = false
        }
    }

    fun clearChat() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return ChatViewModel(application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
