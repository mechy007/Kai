package dev.kai.app.ui.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.kai.app.avatar.AvatarController
import dev.kai.app.avatar.PresentationMode
import dev.kai.app.ui.character.AvatarRenderSurface
import dev.kai.app.ui.character.AvatarRenderSurfaceHost
import kotlin.math.roundToInt

/**
 * Floating companion overlay host using [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY].
 * Never depends on AccessibilityService and always verifies [Settings.canDrawOverlays] before attach.
 */
class FloatingOverlayHost(
    context: Context,
    private val avatarController: AvatarController,
    private val avatarRenderSurfaceHost: AvatarRenderSurfaceHost,
    private val onExpandToHome: () -> Unit,
    private val onHideOverlay: () -> Unit
) : SavedStateRegistryOwner, OnBackPressedDispatcherOwner {

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val onBackPressedDispatcher = OnBackPressedDispatcher { hide() }

    private var overlayRoot: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var initializedState = false

    val isShowing: Boolean
        get() = overlayRoot != null

    /**
     * Attaches the floating character window if [Settings.canDrawOverlays] is granted.
     * Returns true if attached/visible, false if permission is denied or attach failed.
     */
    fun show(): Boolean {
        if (!Settings.canDrawOverlays(appContext)) {
            hide()
            return false
        }
        if (overlayRoot != null) {
            avatarRenderSurfaceHost.attach(PresentationMode.FLOATING_OVERLAY, null)
            return true
        }

        if (!initializedState) {
            savedStateController.performRestore(null)
            initializedState = true
        }
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        val density = appContext.resources.displayMetrics.density
        val widthPx = (164 * density).roundToInt()
        val heightPx = (232 * density).roundToInt()

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).roundToInt()
            y = (140 * density).roundToInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            title = "Kai Floating Companion"
        }

        val container = FrameLayout(appContext).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayHost)
            setViewTreeSavedStateRegistryOwner(this@FloatingOverlayHost)
            setViewTreeOnBackPressedDispatcherOwner(this@FloatingOverlayHost)
            addView(
                ComposeView(appContext).apply {
                    setContent {
                        val state by avatarController.state.collectAsState()
                        MaterialTheme {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color(0xE6141A29))
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            updatePosition(dragAmount.x, dragAmount.y)
                                        }
                                    }
                                    .padding(6.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Kai",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    hide()
                                                    onExpandToHome()
                                                },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.OpenInFull,
                                                    contentDescription = "Expand to home",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    hide()
                                                    onHideOverlay()
                                                },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Hide overlay",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                    AvatarRenderSurface(
                                        host = avatarRenderSurfaceHost,
                                        mode = PresentationMode.FLOATING_OVERLAY,
                                        state = state,
                                        compact = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                    )
                                }
                            }
                        }
                    }
                },
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        val added = runCatching { windowManager.addView(container, params) }
        if (added.isFailure) {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
            return false
        }

        overlayRoot = container
        layoutParams = params
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        avatarRenderSurfaceHost.attach(PresentationMode.FLOATING_OVERLAY, container)
        return true
    }

    private fun updatePosition(dx: Float, dy: Float) {
        val root = overlayRoot ?: return
        val params = layoutParams ?: return
        params.x += dx.roundToInt()
        params.y += dy.roundToInt()
        runCatching { windowManager.updateViewLayout(root, params) }
    }

    fun hide() {
        val root = overlayRoot ?: return
        runCatching { windowManager.removeView(root) }
        overlayRoot = null
        layoutParams = null
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        avatarRenderSurfaceHost.detach(PresentationMode.FLOATING_OVERLAY)
    }
}
