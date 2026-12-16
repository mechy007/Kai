package dev.kai.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kai.app.avatar.DefaultAvatarController
import dev.kai.app.avatar.PresentationMode
import dev.kai.app.runtime.KaiRuntimeAvatarBridge
import dev.kai.app.runtime.TaskPhase
import dev.kai.app.ui.home.KaiHomeScreen
import dev.kai.app.ui.overlay.FloatingOverlayHost

/**
 * Primary Compose entry point owning one shared [DefaultAvatarController] session.
 */
class MainActivity : ComponentActivity() {

    private val avatarController = DefaultAvatarController()
    private val runtimeBridge = KaiRuntimeAvatarBridge(avatarController)

    private lateinit var overlayHost: FloatingOverlayHost
    private var overlayPermissionGranted by mutableStateOf(false)
    private var overlayActive by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        overlayHost = FloatingOverlayHost(
            context = this,
            avatarController = avatarController,
            onExpandToHome = {
                overlayActive = false
                avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
                val reopen = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(reopen)
            },
            onHideOverlay = {
                overlayActive = false
                avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
            }
        )

        refreshOverlayState()

        setContent {
            val avatarState by avatarController.state.collectAsState()
            val runtimeSnapshot by runtimeBridge.snapshot.collectAsState()
            MaterialTheme {
                KaiHomeScreen(
                    avatarState = avatarState,
                    runtimeSnapshot = runtimeSnapshot,
                    diagnostics = avatarController.getRuntimeDiagnostics(),
                    overlayPermissionGranted = overlayPermissionGranted,
                    overlayActive = overlayActive,
                    onRequestOverlayPermission = { openOverlaySettings() },
                    onToggleOverlay = { toggleFloatingOverlay() },
                    onStopSpeech = {
                        avatarController.stopSpeechImmediately()
                        runtimeBridge.transitionTo(TaskPhase.CANCELLED, "Stopped by user")
                    },
                    onSelectPhase = { phase, evidence ->
                        runtimeBridge.transitionTo(phase, "Mode preview: ${phase.name}", evidence)
                    },
                    onTestMouthPulse = { openAmount ->
                        avatarController.setMouthOpen(openAmount)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshOverlayState()
        if (!overlayHost.isShowing) {
            avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
        }
    }

    override fun onDestroy() {
        overlayHost.hide()
        avatarController.release()
        super.onDestroy()
    }

    private fun refreshOverlayState() {
        val granted = Settings.canDrawOverlays(this)
        overlayPermissionGranted = granted
        if (!granted && overlayHost.isShowing) {
            overlayHost.hide()
        }
        overlayActive = overlayHost.isShowing
    }

    private fun toggleFloatingOverlay() {
        if (overlayHost.isShowing) {
            overlayHost.hide()
            overlayActive = false
            avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
        } else {
            val attached = overlayHost.show()
            overlayActive = attached
            if (attached) {
                moveTaskToBack(true)
            } else {
                refreshOverlayState()
            }
        }
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }
}
