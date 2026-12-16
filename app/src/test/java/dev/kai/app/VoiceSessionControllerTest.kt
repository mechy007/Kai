package dev.kai.app

import com.google.common.truth.Truth.assertThat
import dev.kai.app.avatar.DefaultAvatarController
import dev.kai.app.voice.PcmEnvelopeCalculator
import dev.kai.app.voice.RiskTier
import dev.kai.app.voice.VoiceSessionController
import dev.kai.app.voice.VoiceState
import org.junit.Test

class VoiceSessionControllerTest {

    @Test
    fun permissionDeniedTransitionsSafelyWithoutStartingCapture() {
        val avatar = DefaultAvatarController()
        val voice = VoiceSessionController(avatar)

        val turnId = voice.onMicTap(micPermissionGranted = false)
        assertThat(turnId).isNull()
        assertThat(voice.snapshot.value.state).isEqualTo(VoiceState.PERMISSION_NEEDED)
    }

    @Test
    fun stopInvalidatesTurnClosesMouthAndRejectsStaleCallbacks() {
        val avatar = DefaultAvatarController()
        val voice = VoiceSessionController(avatar)

        val turnId = voice.onMicTap(micPermissionGranted = true)!!
        assertThat(voice.onEngineReady(turnId)).isTrue()
        assertThat(voice.onAudioCaptured(turnId)).isTrue()
        assertThat(voice.onTranscriptReady(turnId, "Check repo")).isTrue()
        assertThat(voice.confirmSend()).isTrue()
        assertThat(voice.onSpeakingStarted(turnId, 0.8f)).isTrue()
        assertThat(avatar.state.value.mouthOpen).isEqualTo(0.8f)

        voice.stop("barge_in")
        assertThat(avatar.state.value.mouthOpen).isEqualTo(0f)
        assertThat(voice.snapshot.value.state).isEqualTo(VoiceState.IDLE)

        // Late callback from stopped turn must be discarded.
        assertThat(voice.onSpeakingStarted(turnId, 0.9f)).isFalse()
        assertThat(voice.onTranscriptReady(turnId, "stale")).isFalse()
        assertThat(avatar.state.value.mouthOpen).isEqualTo(0f)
    }

    @Test
    fun voiceOnlyApprovalIsRejectedForR2AndR3() {
        val voice = VoiceSessionController(DefaultAvatarController())

        assertThat(voice.isVoiceOnlyApprovalAllowed(RiskTier.R0_READ_ONLY)).isTrue()
        assertThat(voice.isVoiceOnlyApprovalAllowed(RiskTier.R1_LOCAL_REVERSIBLE)).isTrue()
        assertThat(voice.isVoiceOnlyApprovalAllowed(RiskTier.R2_WORKSPACE_OR_PRIVILEGED)).isFalse()
        assertThat(voice.isVoiceOnlyApprovalAllowed(RiskTier.R3_OUTWARD_OR_FINANCIAL)).isFalse()
    }

    @Test
    fun pcmEnvelopeCalculatesBoundedMouthApertureFromActualAudio() {
        val silence = ByteArray(64)
        assertThat(PcmEnvelopeCalculator.rmsMouthAperture(silence)).isEqualTo(0f)

        // Loud 16-bit little-endian samples (+16000 / -16000)
        val loud = ByteArray(4) { 0 }
        loud[0] = (16000 and 0xFF).toByte()
        loud[1] = ((16000 shr 8) and 0xFF).toByte()
        loud[2] = (-16000 and 0xFF).toByte()
        loud[3] = ((-16000 shr 8) and 0xFF).toByte()
        val aperture = PcmEnvelopeCalculator.rmsMouthAperture(loud)
        assertThat(aperture).isGreaterThan(0.5f)
        assertThat(aperture).isAtMost(1.0f)
    }
}
