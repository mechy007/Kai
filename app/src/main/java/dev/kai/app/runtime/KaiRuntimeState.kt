package dev.kai.app.runtime

import dev.kai.app.avatar.AvatarController
import dev.kai.app.avatar.AvatarEmotion
import dev.kai.app.avatar.AvatarLifecycleState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Authoritative runtime phases (Blueprint §9.1 & §13.7).
 * The character renderer reflects this state and never mutates it.
 */
enum class TaskPhase {
    IDLE,
    LISTENING,
    PROCESSING_TRANSCRIPT,
    PLANNING,
    WORKING,
    AWAITING_APPROVAL,
    VERIFYING,
    COMPLETED_WITH_EVIDENCE,
    PARTIAL_RESULT,
    PAUSED_RESOURCE_PRESSURE,
    CANCELLED,
    ERROR
}

enum class EvidenceGrade {
    ISOLATED,
    CI_RECEIPT,
    USER,
    STATIC
}

data class EvidenceRecord(
    val criterionId: String,
    val required: Boolean,
    val passed: Boolean,
    val grade: EvidenceGrade
)

data class KaiRuntimeSnapshot(
    val phase: TaskPhase,
    val statusDetail: String,
    val evidence: List<EvidenceRecord> = emptyList(),
    val unresolvedActionsCount: Int = 0
)

/**
 * Deterministic mapping from Kai Runtime truth to character presentation.
 * Enforces Blueprint §8.7: `COMPLETED_WITH_EVIDENCE` is denied unless all required criteria pass.
 */
class KaiRuntimeAvatarBridge(
    private val avatarController: AvatarController
) {
    private val _snapshot = MutableStateFlow(
        KaiRuntimeSnapshot(phase = TaskPhase.IDLE, statusDetail = "Ready")
    )
    val snapshot: StateFlow<KaiRuntimeSnapshot> = _snapshot.asStateFlow()

    fun transitionTo(phase: TaskPhase, detail: String, evidence: List<EvidenceRecord> = emptyList()) {
        val effectivePhase = if (phase == TaskPhase.COMPLETED_WITH_EVIDENCE && !hasVerifiedRequiredEvidence(evidence)) {
            TaskPhase.PARTIAL_RESULT
        } else {
            phase
        }
        val effectiveDetail = if (effectivePhase != phase) {
            "Downgraded from completed_with_evidence: missing passing required criterion evidence"
        } else {
            detail
        }
        _snapshot.value = KaiRuntimeSnapshot(
            phase = effectivePhase,
            statusDetail = effectiveDetail,
            evidence = evidence
        )
        applyAvatarPresentation(effectivePhase, effectiveDetail)
    }

    private fun hasVerifiedRequiredEvidence(evidence: List<EvidenceRecord>): Boolean {
        val required = evidence.filter { it.required }
        return required.isNotEmpty() && required.all { it.passed }
    }

    private fun applyAvatarPresentation(phase: TaskPhase, detail: String) {
        val (avatarState, emotion, intensity) = when (phase) {
            TaskPhase.IDLE -> Triple(AvatarLifecycleState.IDLE, AvatarEmotion.CALM, 0.4f)
            TaskPhase.LISTENING -> Triple(AvatarLifecycleState.LISTENING, AvatarEmotion.CURIOUS, 0.7f)
            TaskPhase.PROCESSING_TRANSCRIPT -> Triple(AvatarLifecycleState.THINKING, AvatarEmotion.FOCUSED, 0.6f)
            TaskPhase.PLANNING -> Triple(AvatarLifecycleState.THINKING, AvatarEmotion.FOCUSED, 0.65f)
            TaskPhase.WORKING -> Triple(AvatarLifecycleState.WORKING, AvatarEmotion.FOCUSED, 0.7f)
            TaskPhase.AWAITING_APPROVAL -> Triple(AvatarLifecycleState.AWAITING_APPROVAL, AvatarEmotion.NEUTRAL, 0.5f)
            TaskPhase.VERIFYING -> Triple(AvatarLifecycleState.VERIFYING, AvatarEmotion.FOCUSED, 0.75f)
            TaskPhase.COMPLETED_WITH_EVIDENCE -> Triple(AvatarLifecycleState.COMPLETED_WITH_EVIDENCE, AvatarEmotion.HAPPY, 0.85f)
            TaskPhase.PARTIAL_RESULT -> Triple(AvatarLifecycleState.PARTIAL, AvatarEmotion.CONCERNED, 0.6f)
            TaskPhase.PAUSED_RESOURCE_PRESSURE -> Triple(AvatarLifecycleState.PAUSED, AvatarEmotion.CONCERNED, 0.5f)
            TaskPhase.CANCELLED -> Triple(AvatarLifecycleState.CANCELLED, AvatarEmotion.NEUTRAL, 0.4f)
            TaskPhase.ERROR -> Triple(AvatarLifecycleState.ERROR, AvatarEmotion.CONCERNED, 0.8f)
        }
        avatarController.setState(avatarState, detail)
        avatarController.setEmotion(emotion, intensity)
    }
}
