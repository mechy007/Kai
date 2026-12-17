package dev.kai.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kai.app.bridge.AgyBridgeHttpClient
import dev.kai.app.bridge.BridgeResult
import dev.kai.app.bridge.BridgeResult.Err
import dev.kai.app.bridge.BridgeResult.Ok
import dev.kai.app.bridge.BridgeAttentionAnswerRequest
import dev.kai.app.bridge.BridgeAttentionSafety
import dev.kai.app.bridge.BridgeChat
import dev.kai.app.bridge.BridgeItem
import dev.kai.app.t1.BridgeHealthResponse
import dev.kai.app.t1.BridgeStatusResponse
import dev.kai.app.data.T1SqliteStore
import dev.kai.app.t1.BridgeConfig
import dev.kai.app.avatar.AvatarState
import dev.kai.app.avatar.PresentationMode
import dev.kai.app.data.KaiNote
import dev.kai.app.data.NoteAcceptanceStatus
import dev.kai.app.policy.FreeOnlyProviderPolicy
import dev.kai.app.policy.ProviderRouteRecord
import dev.kai.app.runtime.EvidenceGrade
import dev.kai.app.runtime.EvidenceRecord
import dev.kai.app.runtime.KaiRuntimeSnapshot
import dev.kai.app.runtime.TaskPhase
import dev.kai.app.ui.character.AvatarRenderSurface
import dev.kai.app.ui.character.AvatarRenderSurfaceHost
import dev.kai.app.voice.VoiceSessionSnapshot
import dev.kai.app.voice.VoiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen T0 companion home shell for Kai (Blueprint §13.2, §14.2, §16.1).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaiHomeScreen(
    avatarState: AvatarState,
    runtimeSnapshot: KaiRuntimeSnapshot,
    voiceSnapshot: VoiceSessionSnapshot,
    avatarRenderSurfaceHost: AvatarRenderSurfaceHost,
    notes: List<KaiNote>,
    routes: List<ProviderRouteRecord>,
    integrityValid: Boolean,
    exportPreviewText: String?,
    backupStatusText: String?,
    tasks: List<dev.kai.app.data.T1SqliteStore.TaskRow>,
    overlayPermissionGranted: Boolean,
    overlayActive: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleOverlay: () -> Unit,
    onStopAll: () -> Unit,
    onSelectPhase: (TaskPhase, List<EvidenceRecord>) -> Unit,
    onTestMouthPulse: (Float) -> Unit,
    onTapToTalk: () -> Unit,
    onEditDraftTranscript: (String) -> Unit,
    onConfirmSendTranscript: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onPauseTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onLoadTaskReport: (String) -> String,
    onAddUserNote: (String, String) -> Unit,
    onAcceptNote: (String, NoteAcceptanceStatus) -> Unit,
    onDeleteNote: (String) -> Unit,
    onGenerateExportPreview: () -> Unit,
    onGenerateBackup: () -> Unit,
    onRestoreBackup: (String) -> Unit,
    onToggleRouteEnabled: (ProviderRouteRecord, Boolean) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Home", "Notes (${notes.size})", "Tasks & Bridge", "Providers & Privacy")

    Scaffold(
        containerColor = Color(0xFF0D1321)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0D1321), Color(0xFF1A243B), Color(0xFF0D1321))
                    )
                )
                .padding(innerPadding)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Kai",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Session ${avatarState.sessionId.take(16)} · ${avatarState.mode.name} · Voice ${voiceSnapshot.state.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB0C4DE)
                    )
                }
                Button(
                    onClick = onStopAll,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text("Stop")
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF172033),
                contentColor = Color.White
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, maxLines = 1) }
                    )
                }
            }

            when (selectedTab) {
                0 -> HomeStageTab(
                    avatarState = avatarState,
                    runtimeSnapshot = runtimeSnapshot,
                    voiceSnapshot = voiceSnapshot,
                    avatarRenderSurfaceHost = avatarRenderSurfaceHost,
                    overlayPermissionGranted = overlayPermissionGranted,
                    overlayActive = overlayActive,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onToggleOverlay = onToggleOverlay,
                    onSelectPhase = onSelectPhase,
                    onTestMouthPulse = onTestMouthPulse,
                    onTapToTalk = onTapToTalk,
                    onEditDraftTranscript = onEditDraftTranscript,
                    onConfirmSendTranscript = onConfirmSendTranscript,
                    modifier = Modifier.weight(1f)
                )
                1 -> NotesTab(
                    notes = notes,
                    exportPreviewText = exportPreviewText,
                    onAddUserNote = onAddUserNote,
                    onAcceptNote = onAcceptNote,
                    onDeleteNote = onDeleteNote,
                    onGenerateExportPreview = onGenerateExportPreview,
                    modifier = Modifier.weight(1f)
                )
                2 -> TasksBridgeTab(
                    tasks = tasks,
                    onConfirmSendTranscript = onConfirmSendTranscript,
                    onSubmitPrompt = onSubmitPrompt,
                    onPauseTask = onPauseTask,
                    onCancelTask = onCancelTask,
                    onLoadTaskReport = onLoadTaskReport,
                    modifier = Modifier.weight(1f)
                )
                else -> ProvidersPrivacyTab(
                    routes = routes,
                    integrityValid = integrityValid,
                    backupStatusText = backupStatusText,
                    onGenerateBackup = onGenerateBackup,
                    onRestoreBackup = onRestoreBackup,
                    onToggleRouteEnabled = onToggleRouteEnabled,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeStageTab(
    avatarState: AvatarState,
    runtimeSnapshot: KaiRuntimeSnapshot,
    voiceSnapshot: VoiceSessionSnapshot,
    avatarRenderSurfaceHost: AvatarRenderSurfaceHost,
    overlayPermissionGranted: Boolean,
    overlayActive: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleOverlay: () -> Unit,
    onSelectPhase: (TaskPhase, List<EvidenceRecord>) -> Unit,
    onTestMouthPulse: (Float) -> Unit,
    onTapToTalk: () -> Unit,
    onEditDraftTranscript: (String) -> Unit,
    onConfirmSendTranscript: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hostDiagnostics = avatarRenderSurfaceHost.diagnostics()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0x331F2C47), RoundedCornerShape(24.dp))
                .padding(8.dp)
        ) {
            AvatarRenderSurface(
                host = avatarRenderSurfaceHost,
                mode = PresentationMode.FULL_SCREEN,
                state = avatarState,
                compact = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Runtime: ${runtimeSnapshot.phase.name} — ${runtimeSnapshot.statusDetail}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White
                )
                Text(
                    text = "Renderer: ${hostDiagnostics.rendererName} · Hosts: ${hostDiagnostics.activeHosts} · ${hostDiagnostics.lastFallbackReason ?: "Active"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9FB3C8)
                )
            }
        }

        if (voiceSnapshot.state == VoiceState.AWAITING_SEND) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = voiceSnapshot.draftTranscript,
                    onValueChange = onEditDraftTranscript,
                    label = { Text("Confirm voice transcript") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Button(onClick = onConfirmSendTranscript) {
                    Text("Send")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onTapToTalk) {
                Text(if (voiceSnapshot.state == VoiceState.LISTENING) "Listening…" else "Tap to Talk")
            }
            if (!overlayPermissionGranted) {
                Button(onClick = onRequestOverlayPermission, modifier = Modifier.weight(1f)) {
                    Text("Enable Overlay")
                }
            } else {
                Button(onClick = onToggleOverlay, modifier = Modifier.weight(1f)) {
                    Text(if (overlayActive) "Full-Screen" else "Floating Overlay")
                }
            }
            OutlinedButton(
                onClick = { onTestMouthPulse(if (avatarState.mouthOpen > 0.1f) 0f else 0.75f) }
            ) {
                Text(if (avatarState.mouthOpen > 0.1f) "Close" else "Lip")
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                TaskPhase.IDLE to "Idle",
                TaskPhase.LISTENING to "Listening",
                TaskPhase.PLANNING to "Thinking",
                TaskPhase.AWAITING_APPROVAL to "Approval",
                TaskPhase.COMPLETED_WITH_EVIDENCE to "Verified Done"
            ).forEach { (phase, label) ->
                FilterChip(
                    selected = runtimeSnapshot.phase == phase,
                    onClick = {
                        val evidence = if (phase == TaskPhase.COMPLETED_WITH_EVIDENCE) {
                            listOf(
                                EvidenceRecord(
                                    criterionId = "c0-demo",
                                    required = true,
                                    passed = true,
                                    grade = EvidenceGrade.STATIC
                                )
                            )
                        } else {
                            emptyList()
                        }
                        onSelectPhase(phase, evidence)
                    },
                    label = { Text(label) }
                )
            }
        }
    }
}

@Composable
private fun NotesTab(
    notes: List<KaiNote>,
    exportPreviewText: String?,
    onAddUserNote: (String, String) -> Unit,
    onAcceptNote: (String, NoteAcceptanceStatus) -> Unit,
    onDeleteNote: (String) -> Unit,
    onGenerateExportPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var titleInput by remember { mutableStateOf("") }
    var contentInput by remember { mutableStateOf("") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = titleInput,
            onValueChange = { titleInput = it },
            label = { Text("Note title") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = contentInput,
            onValueChange = { contentInput = it },
            label = { Text("Note content (secrets auto-redacted)") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (titleInput.isNotBlank() && contentInput.isNotBlank()) {
                        onAddUserNote(titleInput, contentInput)
                        titleInput = ""
                        contentInput = ""
                    }
                }
            ) {
                Text("Save Note")
            }
            OutlinedButton(onClick = onGenerateExportPreview) {
                Text("Redacted Export Preview")
            }
        }

        if (exportPreviewText != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF101828)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = exportPreviewText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFB0E0E6),
                    modifier = Modifier.padding(8.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(notes, key = { it.id }) { note ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(note.title, style = MaterialTheme.typography.titleSmall, color = Color.White)
                        Text(note.content, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD0DCEB))
                        Text(
                            text = "${note.source.name} · ${note.scope.name} · ${note.acceptanceStatus.name} · ${note.contentHash.take(10)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9FB3C8)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (note.acceptanceStatus == NoteAcceptanceStatus.PENDING_REVIEW) {
                                OutlinedButton(onClick = { onAcceptNote(note.id, NoteAcceptanceStatus.ACCEPTED) }) {
                                    Text("Accept")
                                }
                            }
                            OutlinedButton(onClick = { onDeleteNote(note.id) }) {
                                Text("Delete")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProvidersPrivacyTab(
    routes: List<ProviderRouteRecord>,
    integrityValid: Boolean,
    backupStatusText: String?,
    onGenerateBackup: () -> Unit,
    onRestoreBackup: (String) -> Unit,
    onToggleRouteEnabled: (ProviderRouteRecord, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val now = System.currentTimeMillis()
    var restoreInput by remember { mutableStateOf("") }
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("S5-lite Database & Audit Integrity", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (integrityValid) "PASS: SQLite integrity + SHA-256 audit hash chain verified" else "ALERT: Integrity or hash-chain check failed",
                        color = if (integrityValid) Color(0xFF69F0AE) else Color(0xFFFF5252),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Free-only policy fails closed: no silent paid substitution or unverified endpoints. Backups exclude credentials & action replay.",
                        color = Color(0xFF9FB3C8),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onGenerateBackup) {
                            Text("Generate Backup")
                        }
                        OutlinedButton(
                            onClick = { if (restoreInput.isNotBlank()) onRestoreBackup(restoreInput) }
                        ) {
                            Text("Restore Backup")
                        }
                    }
                    OutlinedTextField(
                        value = restoreInput,
                        onValueChange = { restoreInput = it },
                        label = { Text("Paste KAI_BACKUP_V1 payload to restore") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (backupStatusText != null) {
                        Text(
                            text = backupStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB0E0E6)
                        )
                    }
                }
            }
        }
        items(routes, key = { it.id }) { route ->
            val evaluation = FreeOnlyProviderPolicy.evaluate(route, now)
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(route.providerName, color = Color.White, style = MaterialTheme.typography.titleSmall)
                        Switch(
                            checked = route.enabled,
                            onCheckedChange = { enabled -> onToggleRouteEnabled(route, enabled) }
                        )
                    }
                    Text(evaluation.disclosureSummary, color = Color(0xFFD0DCEB), style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = if (evaluation.eligible) "ELIGIBLE (₹0 verified)" else "UNAVAILABLE: ${evaluation.reasons.joinToString("; ")}",
                        color = if (evaluation.eligible) Color(0xFF69F0AE) else Color(0xFFFFB74D),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

private data class AttentionFeedEntry(
    val agent: String,
    val chatId: String,
    val item: BridgeItem
)

/**
 * Tasks & Bridge tab (§1.1–1.3, §2.6).
 *
 * Top: localhost `agy_ide_bridge` panel (host/port + masked CSRF token, health/status probe,
 * attention feed with safety verdict + approve/deny).
 * Bottom: T1 task panel (prompt composer, task list with pause/cancel, ReportSchemaV2 viewer).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TasksBridgeTab(
    tasks: List<T1SqliteStore.TaskRow>,
    onConfirmSendTranscript: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onPauseTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onLoadTaskReport: (String) -> String,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()

    // ------------------------------------------------------------------
    // Bridge panel state
    // ------------------------------------------------------------------
    var bridgeHost by remember { mutableStateOf("127.0.0.1") }
    var bridgePort by remember { mutableStateOf("1234") }
    var bridgeToken by remember { mutableStateOf("") }
    var bridgeError by remember { mutableStateOf<String?>(null) }
    var healthResult by remember { mutableStateOf<String?>(null) }
    var statusResult by remember { mutableStateOf<String?>(null) }
    var attentionEntries by remember { mutableStateOf<List<AttentionFeedEntry>>(emptyList()) }
    var attentionError by remember { mutableStateOf<String?>(null) }

    val configValid = bridgeHost.matches(Regex("^(127\\.0\\.0\\.1|::1|localhost)$"))
        && bridgePort.toIntOrNull() != null
        && bridgeToken.matches(Regex("[0-9a-z]{12}"))

    // Rebuild the client whenever host/port/token change (kept in memory only).
    val bridgeClient = remember(bridgeHost, bridgePort, bridgeToken) {
        if (!configValid) {
            bridgeError = null
            null
        } else {
            try {
                bridgeError = null
                AgyBridgeHttpClient(
                    BridgeConfig(
                        host = bridgeHost,
                        port = bridgePort.toInt(),
                        csrfToken = bridgeToken
                    )
                )
            } catch (e: Exception) {
                bridgeError = e.message
                null
            }
        }
    }

    fun probeHealth() {
        bridgeError = null
        healthResult = null
        val client = bridgeClient ?: return
        scope.launch {
            val result = withContext(Dispatchers.IO) { client.health() }
            healthResult = when (result) {
                is Ok<BridgeHealthResponse> -> {
                    val v = result.value
                    "health OK: status=${v.status} version=${v.version ?: "n/a"} ts=${v.timestamp}"
                }
                is Err -> {
                    "health ERR: http=${result.statusCode} code=${result.errorCode} msg=${result.errorMessage}"
                }
                else -> "health unknown result"
            }
        }
    }

    fun probeStatus() {
        bridgeError = null
        statusResult = null
        val client = bridgeClient ?: return
        scope.launch {
            val result = withContext(Dispatchers.IO) { client.status() }
            statusResult = when (result) {
                is Ok<BridgeStatusResponse> -> {
                    val v = result.value
                    "status OK: ${v.status} uptime=${v.uptime}s hubActive=${v.hubActive} " +
                        "version=${v.version ?: "n/a"}"
                }
                is Err -> {
                    "status ERR: http=${result.statusCode} code=${result.errorCode} msg=${result.errorMessage}"
                }
                else -> "status unknown result"
            }
        }
    }

    fun probeAttention() {
        bridgeError = null
        attentionError = null
        attentionEntries = emptyList()
        val client = bridgeClient ?: return
        scope.launch {
            val result = withContext(Dispatchers.IO) { client.attention() }
            when (result) {
                is Ok<List<BridgeChat>> -> {
                    attentionEntries = result.value.flatMap { chat ->
                        chat.waiting.map { item ->
                            AttentionFeedEntry(agent = chat.agent, chatId = chat.id, item = item)
                        }
                    }
                }
                is Err -> {
                    attentionError = "attention ERR: http=${result.statusCode} " +
                        "code=${result.errorCode} msg=${result.errorMessage}"
                }
                else -> { /* no-op */ }
            }
        }
    }

    fun answerItem(entry: AttentionFeedEntry, approve: Boolean) {
        val client = bridgeClient ?: return
        scope.launch {
            val req = BridgeAttentionAnswerRequest(
                agent = entry.agent.ifBlank { "kai" },
                chatId = entry.chatId,
                itemId = entry.item.id,
                action = if (approve) "approve" else "deny"
            )
            val result = withContext(Dispatchers.IO) { client.answerAttention(req) }
            when (result) {
                is Ok<Unit> -> {
                    probeAttention()
                }
                is Err -> {
                    attentionError = "answer ERR: http=${result.statusCode} " +
                        "code=${result.errorCode} msg=${result.errorMessage}"
                }
                else -> { /* no-op */ }
            }
        }
    }

    // ------------------------------------------------------------------
    // T1 task panel state
    // ------------------------------------------------------------------
    var promptInput by remember { mutableStateOf("") }
    var expandedReportTaskId by remember { mutableStateOf<String?>(null) }
    var expandedReportText by remember { mutableStateOf<String?>(null) }

    fun submitPromptFromComposer() {
        val p = promptInput.trim()
        if (p.isNotBlank()) {
            promptInput = ""
            onSubmitPrompt(p)
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Tasks & Bridge",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White
        )

        // ============ Bridge panel ============
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("agy_ide_bridge (localhost)", color = Color.White, style = MaterialTheme.typography.titleSmall)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = bridgeHost,
                        onValueChange = { bridgeHost = it },
                        label = { Text("Host") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = bridgePort,
                        onValueChange = { bridgePort = it },
                        label = { Text("Port") },
                        modifier = Modifier.weight(0.3f),
                        singleLine = true
                    )
                }
                OutlinedTextField(
                    value = bridgeToken,
                    onValueChange = { bridgeToken = it },
                    label = { Text("CSRF token (12 chars, in-memory only)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (!configValid) {
                    Text(
                        text = "Enter valid loopback host, numeric port, and 12-char [0-9a-z] token.",
                        color = Color(0xFFFFB74D), style = MaterialTheme.typography.labelSmall
                    )
                }
                bridgeError?.let { err ->
                    Text(text = "Config error: $err", color = Color(0xFFFF5252), style = MaterialTheme.typography.labelSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = ::probeHealth) { Text("Health") }
                    Button(onClick = ::probeStatus) { Text("Status") }
                    Button(onClick = ::probeAttention) { Text("Attention") }
                }
                healthResult?.let { Text(text = it, color = Color(0xFF69F0AE), style = MaterialTheme.typography.labelSmall) }
                statusResult?.let { Text(text = it, color = Color(0xFF69F0AE), style = MaterialTheme.typography.labelSmall) }
                attentionError?.let { Text(text = it, color = Color(0xFFFF5252), style = MaterialTheme.typography.labelSmall) }

                Text("Attention feed", color = Color.White, style = MaterialTheme.typography.titleSmall)
                if (attentionEntries.isEmpty() && attentionError == null && bridgeClient != null) {
                    Text(text = "No attention items.", color = Color(0xFF9FB3C8), style = MaterialTheme.typography.labelSmall)
                }
                attentionEntries.forEach { entry ->
                    val item = entry.item
                    val verdict = BridgeAttentionSafety.evaluate(item)
                    val displayText = item.full?.takeIf { it.isNotBlank() } ?: item.text ?: ""
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1729)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = "${entry.agent}:${item.id.take(8)} · ${item.kind}", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Text(text = verdict.riskTier.name, color = if (verdict.approved) Color(0xFF69F0AE) else Color(0xFFFF5252), style = MaterialTheme.typography.labelSmall)
                            }
                            Text(text = displayText.take(200), color = Color(0xFFD0DCEB), style = MaterialTheme.typography.bodySmall)
                            Text(text = "evaluated: ${verdict.evaluatedText.take(80)}", color = Color(0xFF9FB3C8), style = MaterialTheme.typography.labelSmall)
                            Text(text = verdict.reason, color = Color(0xFFB0E0E6), style = MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = { answerItem(entry, approve = true) },
                                    enabled = verdict.approved,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                                ) { Text("Approve") }
                                Button(
                                    onClick = { answerItem(entry, approve = false) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828))
                                ) { Text("Deny") }
                            }
                        }
                    }
                }
            }
        }

        // ============ T1 task panel ============
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("T1 tasks", color = Color.White, style = MaterialTheme.typography.titleSmall)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = { promptInput = it },
                        label = { Text("Prompt composer") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Button(onClick = ::submitPromptFromComposer) {
                        Text("Create task")
                    }
                }
                Button(onClick = onConfirmSendTranscript) {
                    Text("Send voice transcript")
                }
                if (tasks.isEmpty()) {
                    Text(text = "No T1 tasks.", color = Color(0xFF9FB3C8), style = MaterialTheme.typography.labelSmall)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(tasks, key = { it.taskId }) { task ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1729)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(text = task.taskId.take(12), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                        Text(text = "v${task.version}", color = Color(0xFFB0E0E6), style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text(text = "state=${task.state} unresolved=${task.unresolvedActions} planRev=${task.currentPlanRevision}", color = Color(0xFFD0DCEB), style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(
                                            onClick = {
                                                onPauseTask(task.taskId)
                                                if (expandedReportTaskId == task.taskId) {
                                                    expandedReportText = onLoadTaskReport(task.taskId)
                                                }
                                            },
                                            enabled = task.state in listOf("PLANNING", "RUNNING", "VERIFYING")
                                        ) { Text("Pause") }
                                        Button(
                                            onClick = {
                                                onCancelTask(task.taskId)
                                                if (expandedReportTaskId == task.taskId) {
                                                    expandedReportText = onLoadTaskReport(task.taskId)
                                                }
                                            },
                                            enabled = task.state in listOf("DRAFT", "PLANNING", "RUNNING", "VERIFYING", "PAUSED")
                                        ) { Text("Cancel") }
                                    }
                                    if (expandedReportTaskId == task.taskId && expandedReportText != null) {
                                        Text(
                                            text = expandedReportText!!,
                                            color = Color(0xFF9FB3C8),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    OutlinedButton(onClick = {
                                        if (expandedReportTaskId == task.taskId) {
                                            expandedReportTaskId = null
                                            expandedReportText = null
                                        } else {
                                            expandedReportTaskId = task.taskId
                                            expandedReportText = onLoadTaskReport(task.taskId)
                                        }
                                    }) {
                                        Text(if (expandedReportTaskId == task.taskId) "Hide report" else "ReportSchemaV2")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
