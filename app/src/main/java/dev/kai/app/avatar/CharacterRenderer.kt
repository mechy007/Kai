package dev.kai.app.avatar

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Renderer-neutral character API (Blueprint §13.4).
 *
 * Decouples [AvatarController] (session/state authority) from visual rendering.
 * Implementations clamp values, arbitrate priorities, and never hold task or model
 * authority. One active surface host is enforced by [AvatarRenderSurfaceHost].
 */
interface CharacterRenderer {

    /** Stable identifier used in diagnostics, e.g. "StaticFallbackRenderer". */
    val rendererId: String

    /** Whether the renderer can draw transparent content (overlays vs full-screen). */
    val supportsTransparency: Boolean

    /**
     * Attaches this renderer's visual surface to [hostContainer].
     * Returns true when the attachment succeeded.
     */
    fun attachSurfaceHost(hostContainer: ViewGroup): Boolean

    /**
     * Detaches this renderer's visual surface from [hostContainer].
     */
    fun detachSurfaceHost(hostContainer: ViewGroup)

    /**
     * Reacts to Android [android.content.ComponentCallbacks2.onTrimMemory] memory levels.
     * Implementations step quality down (e.g. BALANCED -> LOW_POWER -> STATIC_FALLBACK).
     */
    fun onTrimMemory(level: Int)

    /** Releases all renderer-held resources (GL, textures, bitmaps, callbacks). */
    fun release()

    /** Current renderer diagnostics snapshot. */
    fun diagnostics(): RuntimeDiagnostics

    /**
     * Pure-Compose render entry used by bridge composables that do not own a ViewGroup.
     * [compact] selects the small overlay layout; [modifier] is the Compose modifier chain.
     */
    @Composable
    fun Render(state: AvatarState, compact: Boolean, modifier: Modifier)
}
