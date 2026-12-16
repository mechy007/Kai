package dev.kai.app

import com.google.common.truth.Truth.assertThat
import dev.kai.app.avatar.AvatarLifecycleState
import dev.kai.app.avatar.DefaultAvatarController
import dev.kai.app.avatar.LoopPolicy
import dev.kai.app.avatar.PresentationMode
import dev.kai.app.avatar.QualityProfile
import org.junit.Test

class DefaultAvatarControllerTest {

    @Test
    fun hostTransferPreservesSingleSessionAndDoesNotDuplicateRenderers() {
        val controller = DefaultAvatarController(sessionId = "session-1")
        val initialSessionId = controller.state.value.sessionId

        controller.attachPresentationHost(PresentationMode.FLOATING_OVERLAY)
        assertThat(controller.state.value.sessionId).isEqualTo(initialSessionId)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.FLOATING_OVERLAY)
        assertThat(controller.getRuntimeDiagnostics().activeHosts).isEqualTo(1)

        controller.attachPresentationHost(PresentationMode.FULL_SCREEN)
        assertThat(controller.state.value.sessionId).isEqualTo(initialSessionId)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.FULL_SCREEN)
        assertThat(controller.getRuntimeDiagnostics().activeHosts).isEqualTo(1)
    }

    @Test
    fun unsupportedMotionIsRejectedHonestlyWithoutFakingSuccess() {
        val controller = DefaultAvatarController()
        val result = controller.playMotion("wave", LoopPolicy.ONCE, priority = 5)

        assertThat(result.accepted).isFalse()
        assertThat(result.reason).contains("unsupported")
        assertThat(controller.state.value.lastMotionNotice).contains("wave")
    }

    @Test
    fun motionPriorityBlocksLowerPriorityClipWhileActive() {
        val controller = DefaultAvatarController()
        val high = controller.playMotion("listening", LoopPolicy.LOOP, priority = 5)
        val low = controller.playMotion("thinking", LoopPolicy.LOOP, priority = 2)

        assertThat(high.accepted).isTrue()
        assertThat(low.accepted).isFalse()
        assertThat(controller.state.value.activeMotion).isEqualTo("listening")
    }

    @Test
    fun stopSpeechImmediatelyClosesMouthAndResetsMotionPriority() {
        val controller = DefaultAvatarController()
        controller.setMouthOpen(1.4f)
        assertThat(controller.state.value.mouthOpen).isEqualTo(1.0f)

        controller.stopSpeechImmediately("barge_in")
        assertThat(controller.state.value.mouthOpen).isEqualTo(0f)
        assertThat(controller.state.value.lifecycleState).isEqualTo(AvatarLifecycleState.CANCELLED)
        assertThat(controller.state.value.activeMotionPriority).isEqualTo(0)
    }

    @Test
    fun lookAtValuesAreClampedToNormalizedBounds() {
        val controller = DefaultAvatarController()
        controller.lookAt(3.0f, -2.5f)

        assertThat(controller.state.value.lookAtX).isEqualTo(1.0f)
        assertThat(controller.state.value.lookAtY).isEqualTo(-1.0f)
    }

    @Test
    fun lowMemoryFallbackSwitchesToStaticFallbackRenderer() {
        val controller = DefaultAvatarController()
        controller.triggerLowMemoryFallback("low_ram")

        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.RENDERER_FALLBACK)
        assertThat(controller.state.value.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.getRuntimeDiagnostics().lastFallbackReason).isEqualTo("low_ram")
    }
}
