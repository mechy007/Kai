package dev.kai.app.voice

import dev.kai.app.avatar.AvatarLifecycleState
import dev.kai.app.avatar.DefaultAvatarController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Canonical 13-state voice lifecycle (Blueprint §14.3).
 */
enum class VoiceState {
    OFF,
    IDLE,
    PERMISSION_NEEDED,
    INITIALISING,
    LISTENING,
    TRANSCRIBING,
    AWAITING_SEND,
    GENERATING,
    SPEAKING,
    INTERRUPTED,
    STOPPING,
    ERROR,
    CLOSED
}

enum class RiskTier {
    R0_READ_ONLY,
    R1_LOCAL_REVERSIBLE,
    R2_WORKSPACE_OR_PRIVILEGED,
    R3_OUTWARD_OR_FINANCIAL
}

data class VoiceSessionSnapshot(
    val sessionId: String,
    val turnId: Long,
    val state: VoiceState,
    val draftTranscript: String,
    val lastError: String?,
    val isOnDeviceEngine: Boolean
)

/**
 * Single voice-turn session owner (Blueprint §14.1–14.3).
 * Enforces tap-to-talk only, stale-callback rejection by [turnId], R2/R3 voice-approval denial,
 * and deterministic Stop -> immediate mouth close.
 */
class VoiceSessionController(
    private val avatarController: DefaultAvatarController,
    sessionId: String = "voice-${UUID.randomUUID()}"
) {
    private val _snapshot = MutableStateFlow(
        VoiceSessionSnapshot(
            sessionId = sessionId,
            turnId = 0L,
            state = VoiceState.IDLE,
            draftTranscript = "",
            lastError = null,
            isOnDeviceEngine = true
        )
    )
    val snapshot: StateFlow<VoiceSessionSnapshot> = _snapshot.asStateFlow()

    fun onMicTap(micPermissionGranted: Boolean): Long? {
        if (!micPermissionGranted) {
            _snapshot.value = _snapshot.value.copy(
                state = VoiceState.PERMISSION_NEEDED,
                lastError = "Microphone permission required for tap-to-talk"
            )
            avatarController.setState(AvatarLifecycleState.IDLE, "mic_permission_needed")
            return null
        }
        val nextTurn = _snapshot.value.turnId + 1L
        _snapshot.value = _snapshot.value.copy(
            turnId = nextTurn,
            state = VoiceState.INITIALISING,
            draftTranscript = "",
            lastError = null
        )
        avatarController.setState(AvatarLifecycleState.LISTENING, "voice_initialising")
        return nextTurn
    }

    fun onEngineReady(turnId: Long): Boolean {
        if (!isTurnCurrent(turnId)) return false
        _snapshot.value = _snapshot.value.copy(state = VoiceState.LISTENING)
        avatarController.setState(AvatarLifecycleState.LISTENING, "listening")
        return true
    }

    fun onAudioCaptured(turnId: Long): Boolean {
        if (!isTurnCurrent(turnId)) return false
        _snapshot.value = _snapshot.value.copy(state = VoiceState.TRANSCRIBING)
        avatarController.setState(AvatarLifecycleState.THINKING, "transcribing")
        return true
    }

    /**
     * Delivers transcript to user-editable confirmation state ([VoiceState.AWAITING_SEND]).
     */
    fun onTranscriptReady(turnId: Long, transcript: String): Boolean {
        if (!isTurnCurrent(turnId)) return false
        _snapshot.value = _snapshot.value.copy(
            state = VoiceState.AWAITING_SEND,
            draftTranscript = transcript
        )
        avatarController.setState(AvatarLifecycleState.IDLE, "awaiting_user_send")
        return true
    }

    fun updateDraftTranscript(edited: String) {
        if (_snapshot.value.state == VoiceState.AWAITING_SEND) {
            _snapshot.value = _snapshot.value.copy(draftTranscript = edited)
        }
    }

    fun confirmSend(): Boolean {
        val current = _snapshot.value
        if (current.state != VoiceState.AWAITING_SEND || current.draftTranscript.isBlank()) {
            return false
        }
        _snapshot.value = current.copy(state = VoiceState.GENERATING)
        avatarController.setState(AvatarLifecycleState.THINKING, "generating_response")
        return true
    }

    fun onSpeakingStarted(turnId: Long, mouthLevel: Float = 0.6f): Boolean {
        if (!isTurnCurrent(turnId)) return false
        _snapshot.value = _snapshot.value.copy(state = VoiceState.SPEAKING)
        avatarController.setState(AvatarLifecycleState.SPEAKING, "speaking")
        avatarController.setMouthOpen(mouthLevel)
        return true
    }

    fun onSpeakingCompleted(turnId: Long): Boolean {
        if (!isTurnCurrent(turnId)) return false
        _snapshot.value = _snapshot.value.copy(state = VoiceState.IDLE)
        avatarController.setMouthOpen(0f)
        avatarController.setState(AvatarLifecycleState.IDLE, "turn_complete")
        return true
    }

    fun onVoiceError(turnId: Long, message: String): Boolean {
        if (!isTurnCurrent(turnId)) return false
        _snapshot.value = _snapshot.value.copy(
            state = VoiceState.ERROR,
            lastError = message
        )
        avatarController.setMouthOpen(0f)
        avatarController.setState(AvatarLifecycleState.ERROR, message)
        return true
    }

    /**
     * Deterministic Stop sequence (Blueprint §14.3):
     * invalidates active turn, closes mouth immediately, and prevents stale callbacks.
     */
    fun stop(reason: String = "user_stop") {
        val current = _snapshot.value
        // Advance turnId so any in-flight ASR/TTS/generation callback for the old turn is rejected.
        val invalidatedTurn = current.turnId + 1L
        _snapshot.value = current.copy(
            turnId = invalidatedTurn,
            state = VoiceState.STOPPING,
            lastError = null
        )
        avatarController.stopSpeechImmediately(reason)
        _snapshot.value = _snapshot.value.copy(state = VoiceState.IDLE)
        avatarController.setState(AvatarLifecycleState.IDLE, reason)
    }

    fun close() {
        stop("voice_closed")
        _snapshot.value = _snapshot.value.copy(state = VoiceState.CLOSED)
    }

    /**
     * Blueprint §14.2 & §18.3 #9: voice-only confirmation never approves R2/R3 actions.
     */
    fun isVoiceOnlyApprovalAllowed(riskTier: RiskTier): Boolean =
        riskTier == RiskTier.R0_READ_ONLY || riskTier == RiskTier.R1_LOCAL_REVERSIBLE

    private fun isTurnCurrent(turnId: Long): Boolean {
        val current = _snapshot.value
        return turnId == current.turnId &&
            current.state != VoiceState.CLOSED &&
            current.state != VoiceState.OFF &&
            current.state != VoiceState.STOPPING
    }
}
