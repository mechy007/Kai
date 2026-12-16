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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kai.app.avatar.AvatarState
import dev.kai.app.avatar.RuntimeDiagnostics
import dev.kai.app.runtime.EvidenceGrade
import dev.kai.app.runtime.EvidenceRecord
import dev.kai.app.runtime.KaiRuntimeSnapshot
import dev.kai.app.runtime.TaskPhase
import dev.kai.app.ui.character.StaticFallbackCharacter

/**
 * Full-screen character home shell for Kai (Blueprint §13.2 & §16.1).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaiHomeScreen(
    avatarState: AvatarState,
    runtimeSnapshot: KaiRuntimeSnapshot,
    diagnostics: RuntimeDiagnostics,
    overlayPermissionGranted: Boolean,
    overlayActive: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleOverlay: () -> Unit,
    onStopSpeech: () -> Unit,
    onSelectPhase: (TaskPhase, List<EvidenceRecord>) -> Unit,
    onTestMouthPulse: (Float) -> Unit
) {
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Session & presentation mode header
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
                        text = "Session ${avatarState.sessionId.take(18)} · ${avatarState.mode.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB0C4DE)
                    )
                }
                Button(
                    onClick = onStopSpeech,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text("Stop")
                }
            }

            // Full-body character stage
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

            // Status & diagnostics card
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF172033)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

            // Two-mode presentation controls (Full-screen <-> Floating overlay)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!overlayPermissionGranted) {
                    Button(
                        onClick = onRequestOverlayPermission,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Enable Floating Overlay Permission")
                    }
                } else {
                    Button(
                        onClick = onToggleOverlay,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (overlayActive) "Return to Full-Screen" else "Switch to Floating Overlay")
                    }
                }
                OutlinedButton(
                    onClick = { onTestMouthPulse(if (avatarState.mouthOpen > 0.1f) 0f else 0.75f) }
                ) {
                    Text(if (avatarState.mouthOpen > 0.1f) "Close Mouth" else "Lip Test")
                }
            }

            // G0/C0 state preview chips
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
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
