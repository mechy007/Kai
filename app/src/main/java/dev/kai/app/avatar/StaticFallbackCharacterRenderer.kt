package dev.kai.app.avatar

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kai.app.ui.character.StaticFallbackCharacter

/**
 * [CharacterRenderer] wrapping the existing pure-Compose [StaticFallbackCharacter].
 *
 * Zero Live2D binaries, zero Framework code — renders the breathing/static placeholder
 * directly in the Compose tree. `attachSurfaceHost`/`detachSurfaceHost` are no-ops for
 * this renderer because it has no standalone ViewGroup surface; the host is owned by
 * [AvatarRenderSurfaceHost].
 */
class StaticFallbackCharacterRenderer : CharacterRenderer {

    override val rendererId: String = "StaticFallbackRenderer"
    override val supportsTransparency: Boolean = true

    override fun attachSurfaceHost(hostContainer: ViewGroup): Boolean = true

    override fun detachSurfaceHost(hostContainer: ViewGroup) {
        // No standalone surface to tear down for the Compose-only fallback renderer.
    }

    override fun onTrimMemory(level: Int) {
        // The fallback renderer holds no GPU/memory resources to shed.
    }

    override fun release() {
        // No resources to release.
    }

    override fun diagnostics(): RuntimeDiagnostics {
        return RuntimeDiagnostics(
            rendererName = rendererId,
            activeHosts = 0,
            droppedFrames = 0L,
            lastFallbackReason = null
        )
    }

    @Composable
    override fun Render(state: AvatarState, compact: Boolean, modifier: Modifier) {
        StaticFallbackCharacter(
            avatarState = state,
            compact = compact,
            modifier = modifier
        )
    }
}
