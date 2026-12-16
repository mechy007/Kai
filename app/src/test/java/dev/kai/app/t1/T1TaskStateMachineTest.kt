package dev.kai.app.t1

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class T1TaskStateMachineTest {

    private val ctx = TaskTransitionContext()

    private fun transition(from: KaiTaskState, to: KaiTaskState,
                           context: TaskTransitionContext = ctx): TaskTransitionResult =
        T1TaskStateMachine.transition(from, to, context)

    @Test
    fun draftToPlanningAccepted() {
        val result = transition(KaiTaskState.DRAFT, KaiTaskState.PLANNING)
        assertThat(result).isInstanceOf(TaskTransitionResult.Accepted::class.java)
        val accepted = result as TaskTransitionResult.Accepted
        assertThat(accepted.newState).isEqualTo(KaiTaskState.PLANNING)
        assertThat(accepted.newVersion).isEqualTo(2)
    }

    @Test
    fun draftToCancelledAcceptedWhenNoActionsDispatched() {
        val result = transition(KaiTaskState.DRAFT, KaiTaskState.CANCELLED,
            ctx.copy(actionsDispatched = 0))
        assertThat(result).isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun draftToCancelledRejectedAfterActionDispatch() {
        val result = transition(KaiTaskState.DRAFT, KaiTaskState.CANCELLED,
            ctx.copy(actionsDispatched = 1))
        assertThat(result).isInstanceOf(TaskTransitionResult.Rejected::class.java)
        val rejected = result as TaskTransitionResult.Rejected
        assertThat(rejected.reason).contains("before any action dispatch")
    }

    @Test
    fun draftToRunningRejected() {
        val result = transition(KaiTaskState.DRAFT, KaiTaskState.RUNNING)
        assertThat(result).isInstanceOf(TaskTransitionResult.Rejected::class.java)
    }

    @Test
    fun planningToRunningRequiresContractAndBudget() {
        val noContract = transition(KaiTaskState.PLANNING, KaiTaskState.RUNNING,
            ctx.copy(hasCommittedContract = false, hasReservedBudget = true))
        assertThat(noContract).isInstanceOf(TaskTransitionResult.Rejected::class.java)

        val noBudget = transition(KaiTaskState.PLANNING, KaiTaskState.RUNNING,
            ctx.copy(hasCommittedContract = true, hasReservedBudget = false))
        assertThat(noBudget).isInstanceOf(TaskTransitionResult.Rejected::class.java)

        val both = transition(KaiTaskState.PLANNING, KaiTaskState.RUNNING,
            ctx.copy(hasCommittedContract = true, hasReservedBudget = true))
        assertThat(both).isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun planningToPausedNotCompletedCancelRequestedAccepted() {
        assertThat(transition(KaiTaskState.PLANNING, KaiTaskState.PAUSED))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
        assertThat(transition(KaiTaskState.PLANNING, KaiTaskState.NOT_COMPLETED))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
        assertThat(transition(KaiTaskState.PLANNING, KaiTaskState.CANCEL_REQUESTED))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun runningToVerifyingAccepted() {
        assertThat(transition(KaiTaskState.RUNNING, KaiTaskState.VERIFYING))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun runningToPlanningIsBoundedReplan() {
        val within = transition(KaiTaskState.RUNNING, KaiTaskState.PLANNING,
            ctx.copy(replanCount = 0, maxReplans = 2))
        assertThat(within).isInstanceOf(TaskTransitionResult.Accepted::class.java)

        val boundExhausted = transition(KaiTaskState.RUNNING, KaiTaskState.PLANNING,
            ctx.copy(replanCount = 2, maxReplans = 2))
        assertThat(boundExhausted).isInstanceOf(TaskTransitionResult.Rejected::class.java)
        val rejected = boundExhausted as TaskTransitionResult.Rejected
        assertThat(rejected.reason).contains("replan bound exhausted")
    }

    @Test
    fun runningToPausedAndCancelRequestedAccepted() {
        assertThat(transition(KaiTaskState.RUNNING, KaiTaskState.PAUSED))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
        assertThat(transition(KaiTaskState.RUNNING, KaiTaskState.CANCEL_REQUESTED))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun verifyingToAllOutcomesAccepted() {
        for (to in listOf(
            KaiTaskState.RUNNING, KaiTaskState.PAUSED, KaiTaskState.COMPLETED_WITH_EVIDENCE,
            KaiTaskState.PARTIALLY_COMPLETED, KaiTaskState.NOT_COMPLETED, KaiTaskState.CANCEL_REQUESTED
        )) {
            assertThat(transition(KaiTaskState.VERIFYING, to))
                .isInstanceOf(TaskTransitionResult.Accepted::class.java)
        }
    }

    @Test
    fun pausedToCancelledRequiresExplicitUserClose() {
        val rejected = transition(KaiTaskState.PAUSED, KaiTaskState.CANCELLED,
            ctx.copy(userExplicitClose = false, unresolvedActions = 3))
        assertThat(rejected).isInstanceOf(TaskTransitionResult.Rejected::class.java)
        val rej = rejected as TaskTransitionResult.Rejected
        assertThat(rej.reason).contains("explicit user-visible close action")

        val accepted = transition(KaiTaskState.PAUSED, KaiTaskState.CANCELLED,
            ctx.copy(userExplicitClose = true, unresolvedActions = 3))
        assertThat(accepted).isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun pausedToOtherStatesAccepted() {
        for (to in listOf(
            KaiTaskState.PLANNING, KaiTaskState.RUNNING, KaiTaskState.VERIFYING,
            KaiTaskState.PARTIALLY_COMPLETED, KaiTaskState.NOT_COMPLETED, KaiTaskState.CANCEL_REQUESTED
        )) {
            assertThat(transition(KaiTaskState.PAUSED, to))
                .isInstanceOf(TaskTransitionResult.Accepted::class.java)
        }
    }

    @Test
    fun cancelRequestedToCancelledRequiresZeroUnresolvedOrExplicitClose() {
        val rejected = transition(KaiTaskState.CANCEL_REQUESTED, KaiTaskState.CANCELLED,
            ctx.copy(unresolvedActions = 2, userExplicitClose = false))
        assertThat(rejected).isInstanceOf(TaskTransitionResult.Rejected::class.java)

        val acceptedZero = transition(KaiTaskState.CANCEL_REQUESTED, KaiTaskState.CANCELLED,
            ctx.copy(unresolvedActions = 0, userExplicitClose = false))
        assertThat(acceptedZero).isInstanceOf(TaskTransitionResult.Accepted::class.java)

        val acceptedExplicit = transition(KaiTaskState.CANCEL_REQUESTED, KaiTaskState.CANCELLED,
            ctx.copy(unresolvedActions = 2, userExplicitClose = true))
        assertThat(acceptedExplicit).isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun cancelRequestedToPausedAccepted() {
        assertThat(transition(KaiTaskState.CANCEL_REQUESTED, KaiTaskState.PAUSED))
            .isInstanceOf(TaskTransitionResult.Accepted::class.java)
    }

    @Test
    fun versionMismatchIsRejected() {
        val result = transition(KaiTaskState.DRAFT, KaiTaskState.PLANNING,
            ctx.copy(currentVersion = 5, expectedVersion = 3))
        assertThat(result).isInstanceOf(TaskTransitionResult.Rejected::class.java)
        val rej = result as TaskTransitionResult.Rejected
        assertThat(rej.reason).contains("version_mismatch")
        assertThat(rej.version).isEqualTo(5)
    }

    @Test
    fun terminalStatesRejectAllTransitions() {
        for (terminal in listOf(
            KaiTaskState.COMPLETED_WITH_EVIDENCE, KaiTaskState.PARTIALLY_COMPLETED,
            KaiTaskState.NOT_COMPLETED, KaiTaskState.CANCELLED
        )) {
            for (to in listOf(KaiTaskState.RUNNING, KaiTaskState.PLANNING, KaiTaskState.DRAFT)) {
                val result = transition(terminal, to)
                assertThat(result).isInstanceOf(TaskTransitionResult.Rejected::class.java)
                val rej = result as TaskTransitionResult.Rejected
                assertThat(rej.reason).contains("terminal")
            }
        }
    }
}
