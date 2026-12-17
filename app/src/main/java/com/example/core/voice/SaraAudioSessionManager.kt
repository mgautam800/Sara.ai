package com.example.core.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AudioPipelineState(val label: String) {
    IDLE("IDLE"),
    LISTENING("LISTENING"),
    PROCESSING("PROCESSING"),
    RESPONDING("RESPONDING"),
    PAUSED("PAUSED"),
    ERROR("ERROR"),
}

enum class MicSessionOwner {
    NONE,
    WAKE_WORD,
    SPEECH_RECOGNIZER,
}

class SaraAudioSessionManager {

    private val mutex = Mutex()

    @Volatile
    private var ownerLockTimeMs: Long = 0L

    private val _pipelineState = MutableStateFlow(AudioPipelineState.IDLE)
    val pipelineState: StateFlow<AudioPipelineState> = _pipelineState.asStateFlow()

    private val _activeMicOwner = MutableStateFlow(MicSessionOwner.NONE)
    val activeMicOwner: StateFlow<MicSessionOwner> = _activeMicOwner.asStateFlow()

    private val _lastErrorMessage = MutableStateFlow<String?>(null)
    val lastErrorMessage: StateFlow<String?> = _lastErrorMessage.asStateFlow()

    suspend fun acquireMicOwner(owner: MicSessionOwner): Boolean = mutex.withLock {
        tryAcquireMicOwnerLocked(owner)
    }

    fun tryAcquireMicOwnerSync(owner: MicSessionOwner, forceReclaimStaleMs: Long = 20_000L): Boolean {
        if (!mutex.tryLock()) return false
        return try {
            val current = _activeMicOwner.value
            if (current != MicSessionOwner.NONE && current != owner &&
                System.currentTimeMillis() - ownerLockTimeMs > forceReclaimStaleMs
            ) {
                _activeMicOwner.value = MicSessionOwner.NONE
            }
            tryAcquireMicOwnerLocked(owner)
        } finally {
            mutex.unlock()
        }
    }

    private fun tryAcquireMicOwnerLocked(owner: MicSessionOwner): Boolean {
        val current = _activeMicOwner.value
        if (current != MicSessionOwner.NONE && current != owner) {
            return false
        }
        _activeMicOwner.value = owner
        ownerLockTimeMs = System.currentTimeMillis()
        return true
    }

    suspend fun releaseMicOwner(owner: MicSessionOwner) = mutex.withLock {
        releaseMicOwnerLocked(owner)
    }

    fun releaseMicOwnerSync(owner: MicSessionOwner) {
        if (mutex.tryLock()) {
            try {
                releaseMicOwnerLocked(owner)
            } finally {
                mutex.unlock()
            }
        } else if (_activeMicOwner.value == owner) {
            _activeMicOwner.value = MicSessionOwner.NONE
            ownerLockTimeMs = 0L
        }
    }

    private fun releaseMicOwnerLocked(owner: MicSessionOwner) {
        if (_activeMicOwner.value == owner) {
            _activeMicOwner.value = MicSessionOwner.NONE
            ownerLockTimeMs = 0L
            if (_pipelineState.value == AudioPipelineState.LISTENING) {
                _pipelineState.value = AudioPipelineState.IDLE
            }
        }
    }

    fun forceReset() {
        _activeMicOwner.value = MicSessionOwner.NONE
        ownerLockTimeMs = 0L
        _pipelineState.value = AudioPipelineState.IDLE
        _lastErrorMessage.value = null
    }

    fun transitionTo(state: AudioPipelineState, error: String? = null) {
        _pipelineState.value = state
        _lastErrorMessage.value = error
    }
}
