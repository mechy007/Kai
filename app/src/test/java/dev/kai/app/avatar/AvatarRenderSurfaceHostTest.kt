package dev.kai.app.avatar

import com.google.common.truth.Truth.assertThat
import dev.kai.app.ui.character.AvatarRenderSurfaceHost
import org.junit.Test

class AvatarRenderSurfaceHostTest {

    private fun newController(manifest: ModelCapabilityManifest = ModelCapabilityManifest.staticPlaceholder()):
        DefaultAvatarController = DefaultAvatarController(manifest = manifest)

    @Test
    fun attachFullScreenRecordsOneActiveHost() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        assertThat(host.activeHosts).isEqualTo(0)
        assertThat(host.attach(PresentationMode.FULL_SCREEN, null)).isTrue()
        assertThat(host.activeHosts).isEqualTo(1)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.FULL_SCREEN)
    }

    @Test
    fun attachFloatingOverlayDetachesFullScreenFirst() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        host.attach(PresentationMode.FULL_SCREEN, null)
        assertThat(host.activeHosts).isEqualTo(1)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.FULL_SCREEN)

        // Attaching FLOATING_OVERLAY must detach FULL_SCREEN first (active-hosts <= 1)
        assertThat(host.attach(PresentationMode.FLOATING_OVERLAY, null)).isTrue()
        assertThat(host.activeHosts).isEqualTo(1)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.FLOATING_OVERLAY)
    }

    @Test
    fun detachFloatingOverlayReturnsToFullScreen() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        host.attach(PresentationMode.FULL_SCREEN, null)
        host.attach(PresentationMode.FLOATING_OVERLAY, null)
        assertThat(host.activeHosts).isEqualTo(1)

        host.detach(PresentationMode.FLOATING_OVERLAY)
        assertThat(host.activeHosts).isEqualTo(0)
    }

    @Test
    fun hideReturnsToHidden() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        host.attach(PresentationMode.FULL_SCREEN, null)
        assertThat(host.activeHosts).isEqualTo(1)

        host.hide()
        assertThat(host.activeHosts).isEqualTo(0)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.HIDDEN)
    }

    @Test
    fun diagnosticsReportsActiveHosts() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        assertThat(host.diagnostics().activeHosts).isEqualTo(0)
        host.attach(PresentationMode.FULL_SCREEN, null)
        assertThat(host.diagnostics().activeHosts).isEqualTo(1)
        host.hide()
        assertThat(host.diagnostics().activeHosts).isEqualTo(0)
    }

    @Test
    fun reattachSameModeIsIdempotent() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        assertThat(host.attach(PresentationMode.FULL_SCREEN, null)).isTrue()
        assertThat(host.attach(PresentationMode.FULL_SCREEN, null)).isTrue()
        assertThat(host.activeHosts).isEqualTo(1)
    }

    @Test
    fun rendererIdIsReported() {
        val controller = newController()
        val host = AvatarRenderSurfaceHost.create(controller)

        assertThat(host.rendererId).isEqualTo("StaticFallbackRenderer")
        assertThat(host.diagnostics().rendererName).isEqualTo("StaticFallbackRenderer")
    }
}
