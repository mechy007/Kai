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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kai.app.avatar.AvatarState
import dev.kai.app.avatar.RuntimeDiagnostics
import dev.kai.app.data.KaiNote
import dev.kai.app.data.NoteAcceptanceStatus
import dev.kai.app.policy.FreeOnlyProviderPolicy
import dev.kai.app.policy.ProviderRouteRecord
import dev.kai.app.runtime.EvidenceGrade
import dev.kai.app.runtime.EvidenceRecord
import dev.kai.app.runtime.KaiRuntimeSnapshot
import dev.kai.app.runtime.TaskPhase
import dev.kai.app.ui.character.StaticFallbackCharacter
import dev.kai.app.voice.VoiceSessionSnapshot
import dev.kai.app.voice.VoiceState

/**
 * Full-screen T0 companion home shell for Kai (Blueprint §13.2, §14.2, §16.1).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaiHomeScreen(
    avatarState: AvatarState,
    runtimeSnapshot: KaiRuntimeSnapshot,
    voiceSnapshot: VoiceSessionSnapshot,
    diagnostics: RuntimeDiagnostics,
    notes: List<KaiNote>,
    routes: List<ProviderRouteRecord>,
    integrityValid: Boolean,
    exportPreviewText: String?,
    backupStatusText: String?,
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
    onAddUserNote: (String, String) -> Unit,
    onAcceptNote: (String, NoteAcceptanceStatus) -> Unit,
    onDeleteNote: (String) -> Unit,
    onGenerateExportPreview: () -> Unit,
    onGenerateBackup: () -> Unit,
    onRestoreBackup: (String) -> Unit,
    onToggleRouteEnabled: (ProviderRouteRecord, Boolean) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Home", "Notes (${notes.size})", "Providers & Privacy")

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
                    diagnostics = diagnostics,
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
    diagnostics: RuntimeDiagnostics,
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0x331F2C47), RoundedCornerShape(24.dp))
                .padding(8.dp)
        ) {
            StaticFallbackCharacter(
                avatarState = avatarState,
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
                    text = "Renderer: ${diagnostics.rendererName} · Hosts: ${diagnostics.activeHosts} · ${diagnostics.lastFallbackReason ?: "Active"}",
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
