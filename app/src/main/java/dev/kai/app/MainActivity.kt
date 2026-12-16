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
import dev.kai.app.data.KaiIntegrity
import dev.kai.app.data.KaiNote
import dev.kai.app.data.KaiSqliteOpenHelper
import dev.kai.app.data.NoteScope
import dev.kai.app.data.NoteSource
import dev.kai.app.policy.ProviderRouteRecord
import dev.kai.app.runtime.KaiRuntimeAvatarBridge
import dev.kai.app.runtime.TaskPhase
import dev.kai.app.ui.home.KaiHomeScreen
import dev.kai.app.ui.overlay.FloatingOverlayHost
import dev.kai.app.voice.VoiceSessionController
import dev.kai.app.voice.VoiceState

/**
 * Primary Compose entry point owning one shared [DefaultAvatarController], [VoiceSessionController],
 * and S5-lite [KaiSqliteOpenHelper].
 */
class MainActivity : ComponentActivity() {

    private val avatarController = DefaultAvatarController()
    private val runtimeBridge = KaiRuntimeAvatarBridge(avatarController)
    private val voiceController = VoiceSessionController(avatarController)

    private lateinit var dbHelper: KaiSqliteOpenHelper
    private lateinit var overlayHost: FloatingOverlayHost

    private var overlayPermissionGranted by mutableStateOf(false)
    private var overlayActive by mutableStateOf(false)
    private var notesState by mutableStateOf<List<KaiNote>>(emptyList())
    private var routesState by mutableStateOf<List<ProviderRouteRecord>>(emptyList())
    private var integrityValid by mutableStateOf(true)
    private var exportPreviewText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        dbHelper = KaiSqliteOpenHelper(applicationContext).apply {
            seedDefaultDisclosureRoutesIfEmpty()
        }
        integrityValid = dbHelper.runStartupIntegrityCheck()
        reloadPersistence()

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
            val voiceSnapshot by voiceController.snapshot.collectAsState()
            MaterialTheme {
                KaiHomeScreen(
                    avatarState = avatarState,
                    runtimeSnapshot = runtimeSnapshot,
                    voiceSnapshot = voiceSnapshot,
                    diagnostics = avatarController.getRuntimeDiagnostics(),
                    notes = notesState,
                    routes = routesState,
                    integrityValid = integrityValid,
                    exportPreviewText = exportPreviewText,
                    overlayPermissionGranted = overlayPermissionGranted,
                    overlayActive = overlayActive,
                    onRequestOverlayPermission = { openOverlaySettings() },
                    onToggleOverlay = { toggleFloatingOverlay() },
                    onStopAll = {
                        voiceController.stop("user_stop")
                        runtimeBridge.transitionTo(TaskPhase.CANCELLED, "Stopped by user")
                    },
                    onSelectPhase = { phase, evidence ->
                        runtimeBridge.transitionTo(phase, "Mode preview: ${phase.name}", evidence)
                    },
                    onTestMouthPulse = { openAmount ->
                        avatarController.setMouthOpen(openAmount)
                    },
                    onTapToTalk = {
                        handleTapToTalkPreview()
                    },
                    onEditDraftTranscript = { edited ->
                        voiceController.updateDraftTranscript(edited)
                    },
                    onConfirmSendTranscript = {
                        if (voiceController.confirmSend()) {
                            runtimeBridge.transitionTo(
                                TaskPhase.PARTIAL_RESULT,
                                "No eligible free model configured yet (fail-closed)"
                            )
                            voiceController.stop("no_model_configured")
                        }
                    },
                    onAddUserNote = { title, content ->
                        dbHelper.saveNote(
                            title = title,
                            content = content,
                            source = NoteSource.USER_STATEMENT,
                            scope = NoteScope.GLOBAL,
                            explicitFromUser = true
                        )
                        reloadPersistence()
                    },
                    onAcceptNote = { noteId, status ->
                        dbHelper.setNoteAcceptance(noteId, status)
                        reloadPersistence()
                    },
                    onDeleteNote = { noteId ->
                        dbHelper.deleteNotePermanently(noteId)
                        reloadPersistence()
                    },
                    onGenerateExportPreview = {
                        val validation = KaiIntegrity.validateExport(
                            notes = dbHelper.listActiveNotes(),
                            events = dbHelper.listAuditEvents()
                        )
                        exportPreviewText = if (validation.allowed) {
                            validation.sanitizedPayload
                        } else {
                            "Blocked: ${validation.blockedReason}"
                        }
                    },
                    onToggleRouteEnabled = { route, enabled ->
                        dbHelper.upsertProviderRoute(route.copy(enabled = enabled))
                        reloadPersistence()
                    }
                )
            }
        }
    }

    private fun handleTapToTalkPreview() {
        if (voiceController.snapshot.value.state == VoiceState.LISTENING) {
            voiceController.stop("user_cancelled_listen")
            return
        }
        val turnId = voiceController.onMicTap(micPermissionGranted = true) ?: return
        voiceController.onEngineReady(turnId)
        voiceController.onAudioCaptured(turnId)
        voiceController.onTranscriptReady(turnId, "Hello Kai (edit before sending)")
    }

    private fun reloadPersistence() {
        notesState = dbHelper.listActiveNotes()
        routesState = dbHelper.listProviderRoutes()
        integrityValid = dbHelper.runStartupIntegrityCheck()
    }

    override fun onResume() {
        super.onResume()
        refreshOverlayState()
        if (!overlayHost.isShowing) {
            avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
        }
    }

    override fun onDestroy() {
        voiceController.close()
        overlayHost.hide()
        avatarController.release()
        dbHelper.close()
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
