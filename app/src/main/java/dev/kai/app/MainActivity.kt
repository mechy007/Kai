package dev.kai.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kai.app.avatar.DefaultAvatarController
import dev.kai.app.avatar.PresentationMode
import dev.kai.app.ui.character.AvatarRenderSurfaceHost
import dev.kai.app.data.BackupParseResult
import dev.kai.app.data.KaiIntegrity
import dev.kai.app.data.KaiNote
import dev.kai.app.data.KaiSqliteOpenHelper
import dev.kai.app.data.KaiSqliteT1Db
import dev.kai.app.data.NoteScope
import dev.kai.app.data.T1SqliteStore
import dev.kai.app.data.NoteSource
import dev.kai.app.policy.ProviderRouteRecord
import dev.kai.app.runtime.KaiRuntimeAvatarBridge
import dev.kai.app.runtime.TaskPhase
import dev.kai.app.t1.T1RuntimeCoordinator
import dev.kai.app.ui.home.KaiHomeScreen
import dev.kai.app.ui.overlay.FloatingOverlayHost
import dev.kai.app.voice.AndroidVoiceBridge
import dev.kai.app.voice.VoiceSessionController
import dev.kai.app.voice.VoiceState

/**
 * Primary Compose entry point owning one shared [DefaultAvatarController], [VoiceSessionController],
 * and S5-lite [KaiSqliteOpenHelper]. Also owns the durable T1 [T1SqliteStore] and
 * [T1RuntimeCoordinator] backing the Tasks & Bridge tab.
 */
class MainActivity : ComponentActivity() {

    private val avatarController = DefaultAvatarController()
    private val runtimeBridge = KaiRuntimeAvatarBridge(avatarController)
    private val voiceController = VoiceSessionController(avatarController)

    private lateinit var voiceBridge: AndroidVoiceBridge
    private lateinit var dbHelper: KaiSqliteOpenHelper
    private lateinit var t1Store: T1SqliteStore
    private lateinit var t1Coordinator: T1RuntimeCoordinator
    private lateinit var overlayHost: FloatingOverlayHost
    private lateinit var avatarRenderSurfaceHost: AvatarRenderSurfaceHost

    private var overlayPermissionGranted by mutableStateOf(false)
    private var overlayActive by mutableStateOf(false)
    private var notesState by mutableStateOf<List<KaiNote>>(emptyList())
    private var routesState by mutableStateOf<List<ProviderRouteRecord>>(emptyList())
    private var integrityValid by mutableStateOf(true)
    private var exportPreviewText by mutableStateOf<String?>(null)
    private var backupStatusText by mutableStateOf<String?>(null)
    private var tasksState by mutableStateOf<List<T1SqliteStore.TaskRow>>(emptyList())

    private val requestMicLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceBridge.startListening(micPermissionGranted = true)
        } else {
            voiceController.onMicTap(micPermissionGranted = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        voiceBridge = AndroidVoiceBridge(applicationContext, voiceController, avatarController)
        dbHelper = KaiSqliteOpenHelper(applicationContext).apply {
            seedDefaultDisclosureRoutesIfEmpty()
        }
        // T1 durable store over the same SQLite helper.
        t1Store = T1SqliteStore(KaiSqliteT1Db(dbHelper))
        t1Coordinator = T1RuntimeCoordinator(t1Store)
        // Reconcile any interrupted tasks from a previous run.
        t1Store.startupRecovery()
        reloadTasks()
        integrityValid = dbHelper.runStartupIntegrityCheck()
        reloadPersistence()

        overlayHost = FloatingOverlayHost(
            context = this,
            avatarController = avatarController,
            avatarRenderSurfaceHost = avatarRenderSurfaceHost,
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
        avatarRenderSurfaceHost = AvatarRenderSurfaceHost.create(avatarController)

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
                    avatarRenderSurfaceHost = avatarRenderSurfaceHost,
                    notes = notesState,
                    routes = routesState,
                    integrityValid = integrityValid,
                    exportPreviewText = exportPreviewText,
                    backupStatusText = backupStatusText,
                    tasks = tasksState,
                    overlayPermissionGranted = overlayPermissionGranted,
                    overlayActive = overlayActive,
                    onRequestOverlayPermission = { openOverlaySettings() },
                    onToggleOverlay = { toggleFloatingOverlay() },
                    onStopAll = {
                        voiceBridge.stopAll("user_stop")
                        runtimeBridge.transitionTo(TaskPhase.CANCELLED, "Stopped by user")
                    },
                    onSelectPhase = { phase, evidence ->
                        runtimeBridge.transitionTo(phase, "Mode preview: ${phase.name}", evidence)
                    },
                    onTestMouthPulse = { openAmount ->
                        avatarController.setMouthOpen(openAmount)
                    },
                    onTapToTalk = {
                        handleTapToTalk()
                    },
                    onEditDraftTranscript = { edited ->
                        voiceController.updateDraftTranscript(edited)
                    },
                    onConfirmSendTranscript = {
                        val transcript = voiceController.snapshot.value.draftTranscript
                        if (transcript.isNotBlank() && voiceController.confirmSend()) {
                            // Create a durable T1 task for the voice transcript (fail-closed: no
                            // paid/provider action is dispatched; E0/E1 proposal only).
                            val result = t1Coordinator.submitPrompt(prompt = transcript)
                            tasksState = t1Store.listTasks()
                            runtimeBridge.transitionTo(
                                TaskPhase.PARTIAL_RESULT,
                                "T1 task ${result.taskId} created (E0/E1 proposal only, no provider dispatch)"
                            )
                            voiceBridge.stopAll("t1_task_created")
                        }
                    },
                    onSubmitPrompt = { prompt ->
                        val result = t1Coordinator.submitPrompt(prompt = prompt)
                        reloadTasks()
                        runtimeBridge.transitionTo(
                            TaskPhase.PARTIAL_RESULT,
                            "T1 task ${result.taskId} created (E0/E1 proposal only, no provider dispatch)"
                        )
                    },
                    onPauseTask = { taskId ->
                        t1Coordinator.pauseTask(taskId)
                        reloadTasks()
                    },
                    onCancelTask = { taskId ->
                        t1Coordinator.cancelTask(taskId)
                        reloadTasks()
                    },
                    onLoadTaskReport = { taskId ->
                        t1Coordinator.buildReportForTask(taskId)
                            ?.let { t1Coordinator.formatReportSummary(it) }
                            ?: "Report unavailable for task $taskId"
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
                    onGenerateBackup = {
                        val backup = dbHelper.exportBackup()
                        backupStatusText = if (backup.allowed) {
                            backup.sanitizedPayload
                        } else {
                            "Blocked: ${backup.blockedReason}"
                        }
                    },
                    onRestoreBackup = { rawBackup ->
                        when (val res = dbHelper.restoreBackup(rawBackup)) {
                            is BackupParseResult.Valid -> {
                                backupStatusText = "Restored ${res.bundle.notes.size} notes and ${res.bundle.routes.size} routes"
                                reloadPersistence()
                            }
                            is BackupParseResult.Invalid -> {
                                backupStatusText = "Restore rejected: ${res.reason}"
                            }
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

    private fun handleTapToTalk() {
        val currentState = voiceController.snapshot.value.state
        if (currentState == VoiceState.LISTENING || currentState == VoiceState.INITIALISING) {
            voiceBridge.stopAll("user_cancelled_listen")
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            requestMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        voiceBridge.startListening(micPermissionGranted = true)
    }

    private fun reloadPersistence() {
        notesState = dbHelper.listActiveNotes()
        routesState = dbHelper.listProviderRoutes()
        integrityValid = dbHelper.runStartupIntegrityCheck()
    }

    private fun reloadTasks() {
        tasksState = t1Store.listTasks()
    }

    override fun onResume() {
        super.onResume()
        refreshOverlayState()
        if (!overlayHost.isShowing) {
            avatarController.attachPresentationHost(PresentationMode.FULL_SCREEN)
        }
    }

    override fun onDestroy() {
        voiceBridge.release()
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
