package dev.kai.app

import com.google.common.truth.Truth.assertThat
import dev.kai.app.avatar.AvatarLifecycleState
import dev.kai.app.avatar.DefaultAvatarController
import dev.kai.app.runtime.EvidenceGrade
import dev.kai.app.runtime.EvidenceRecord
import dev.kai.app.runtime.KaiRuntimeAvatarBridge
import dev.kai.app.runtime.TaskPhase
import org.junit.Test

class KaiRuntimeAvatarBridgeTest {

    @Test
    fun completedWithEvidenceIsDowngradedWhenRequiredEvidenceIsMissing() {
        val avatar = DefaultAvatarController()
        val bridge = KaiRuntimeAvatarBridge(avatar)

        bridge.transitionTo(TaskPhase.COMPLETED_WITH_EVIDENCE, "Model claims done", emptyList())

        assertThat(bridge.snapshot.value.phase).isEqualTo(TaskPhase.PARTIAL_RESULT)
        assertThat(avatar.state.value.lifecycleState).isEqualTo(AvatarLifecycleState.PARTIAL)
    }

    @Test
    fun completedWithEvidenceIsDowngradedWhenAnyRequiredCriterionFails() {
        val avatar = DefaultAvatarController()
        val bridge = KaiRuntimeAvatarBridge(avatar)

        bridge.transitionTo(
            phase = TaskPhase.COMPLETED_WITH_EVIDENCE,
            detail = "Partial run",
            evidence = listOf(
                EvidenceRecord("build", required = true, passed = true, grade = EvidenceGrade.CI_RECEIPT),
                EvidenceRecord("tests", required = true, passed = false, grade = EvidenceGrade.CI_RECEIPT)
            )
        )

        assertThat(bridge.snapshot.value.phase).isEqualTo(TaskPhase.PARTIAL_RESULT)
        assertThat(avatar.state.value.lifecycleState).isEqualTo(AvatarLifecycleState.PARTIAL)
    }

    @Test
    fun completedWithEvidenceSucceedsOnlyWhenAllRequiredCriteriaPass() {
        val avatar = DefaultAvatarController()
        val bridge = KaiRuntimeAvatarBridge(avatar)

        bridge.transitionTo(
            phase = TaskPhase.COMPLETED_WITH_EVIDENCE,
            detail = "All checks passed",
            evidence = listOf(
                EvidenceRecord("build", required = true, passed = true, grade = EvidenceGrade.CI_RECEIPT),
                EvidenceRecord("tests", required = true, passed = true, grade = EvidenceGrade.CI_RECEIPT)
            )
        )

        assertThat(bridge.snapshot.value.phase).isEqualTo(TaskPhase.COMPLETED_WITH_EVIDENCE)
        assertThat(avatar.state.value.lifecycleState).isEqualTo(AvatarLifecycleState.COMPLETED_WITH_EVIDENCE)
    }
}
