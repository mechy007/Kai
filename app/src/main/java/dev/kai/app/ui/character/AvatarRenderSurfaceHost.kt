package dev.kai.app.ui.character

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kai.app.avatar.AvatarController
import dev.kai.app.avatar.AvatarState
import dev.kai.app.avatar.CharacterRenderer
import dev.kai.app.avatar.PresentationMode
import dev.kai.app.avatar.RuntimeDiagnostics
import dev.kai.app.avatar.StaticFallbackCharacterRenderer
import java.util.concurrent.locks.ReentrantLock

/**
 * Single-owner host for the character renderer surface (Blueprint §13.1–13.2).
 *
 * Guarantees the active-hosts <= 1 invariant: attaching [PresentationMode.FLOATING_OVERLAY]
 * detaches [PresentationMode.FULL_SCREEN]'s visual slot first, and [hide]/[detach] returns
 * the single host to [PresentationMode.FULL_SCREEN] or [PresentationMode.HIDDEN].
 *
 * Instantiate once (e.g. in [MainActivity]) and share between [KaiHomeScreen] and
 * [FloatingOverlayHost] so there is never more than one live renderer surface.
 */
class AvatarRenderSurfaceHost private constructor(
    private val avatarController: AvatarController,
    private val renderer: CharacterRenderer
) {

    private val lock = ReentrantLock()
    private var activeMode: PresentationMode? = null
    private var activeContainer: ViewGroup? = null

    /** Number of currently attached host surfaces (always 0 or 1). */
    val activeHosts: Int
        get() = if (activeMode != null) 1 else 0

    /** The renderer currently owned by this host. */
    val rendererId: String get() = renderer.rendererId

    /**
     * Attaches [renderer] to [hostContainer] for [mode].
     * [hostContainer] may be null for Compose-only renderers (e.g. the static fallback),
     * in which case the mode is still recorded as active but no View surface is touched.
     * If a different mode is already active, it is detached first (active-hosts <= 1).
     * Returns true when the attachment succeeded.
     */
    fun attach(mode: PresentationMode, hostContainer: ViewGroup?): Boolean {
        lock.lock()
        return try {
            if (activeMode != null && activeMode != mode) {
                detachLocked()
            }
            val result = if (activeMode == mode) {
                hostContainer?.let { renderer.attachSurfaceHost(it) }
                true
            } else {
                hostContainer?.let { renderer.attachSurfaceHost(it) }
                activeMode = mode
                activeContainer = hostContainer
                avatarController.attachPresentationHost(mode)
                true
            }
            result
        } finally {
            lock.unlock()
        }
    }

    /**
     * Detaches the renderer surface for [mode] if it is the active host.
     * Returns to [PresentationMode.FULL_SCREEN] (if visible) or [PresentationMode.HIDDEN].
     */
    fun detach(mode: PresentationMode) {
        lock.lock()
        try {
            if (activeMode == mode) {
                detachLocked()
                avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
            }
        } finally {
            lock.unlock()
        }
    }

    /** Hides the renderer surface and returns the host to [PresentationMode.HIDDEN]. */
    fun hide() {
        lock.lock()
        try {
            if (activeMode != null) {
                detachLocked()
                avatarController.attachPresentationHost(PresentationMode.HIDDEN)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun detachLocked() {
        activeContainer?.let { renderer.detachSurfaceHost(it) }
        activeContainer = null
        activeMode = null
        avatarController.detachPresentationHost(PresentationMode.FULL_SCREEN)
        avatarController.detachPresentationHost(PresentationMode.FLOATING_OVERLAY)
    }

    /** Current renderer diagnostics with [activeHosts] overlaid. */
    fun diagnostics(): RuntimeDiagnostics {
        return renderer.diagnostics().copy(activeHosts = activeHosts)
    }

    /**
     * Pure-Compose render entry. Delegates to [renderer.Render].
     */
    @Composable
    fun Render(state: AvatarState, compact: Boolean, modifier: Modifier) {
        renderer.Render(state, compact, modifier)
    }

    companion object {
        @JvmStatic
        fun create(
            avatarController: AvatarController,
            renderer: CharacterRenderer = StaticFallbackCharacterRenderer()
        ): AvatarRenderSurfaceHost =
            AvatarRenderSurfaceHost(avatarController, renderer)
    }
}

/**
 * Compose surface that renders through [AvatarRenderSurfaceHost]. Use this in place of
 * direct [StaticFallbackCharacter] calls in [KaiHomeScreen] and [FloatingOverlayHost].
 *
 * @param host the single-owner surface host (created once, shared across screens)
 * @param mode the [PresentationMode] this surface represents
 * @param state current [AvatarState]
 * @param compact whether to render the compact overlay layout
 * @param modifier Compose modifier
 */
@Composable
fun AvatarRenderSurface(
    host: AvatarRenderSurfaceHost,
    mode: PresentationMode,
    state: AvatarState,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    host.Render(state, compact, modifier)
}
