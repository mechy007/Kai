package dev.kai.app.t1

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class T1StepStateMachineTest {

    private val ctx = StepTransitionContext()

    private fun transition(from: KaiStepState, to: KaiStepState,
                           context: StepTransitionContext = ctx): StepTransitionResult =
        T1StepStateMachine.transition(from, to, context)

    private fun assertAccepted(result: StepTransitionResult): StepTransitionResult.Accepted {
        assertThat(result).isInstanceOf(StepTransitionResult.Accepted::class.java)
        return result as StepTransitionResult.Accepted
    }

    private fun assertRejected(result: StepTransitionResult): StepTransitionResult.Rejected {
        assertThat(result).isInstanceOf(StepTransitionResult.Rejected::class.java)
        return result as StepTransitionResult.Rejected
    }

    @Test
    fun pendingToReadyRequiresAllRequiredDepsPassed() {
        val rejected = transition(KaiStepState.PENDING, KaiStepState.READY,
            ctx.copy(allRequiredDepsPassed = false))
        assertThat(assertRejected(rejected).reason).contains("all required predecessor dependencies PASSED")

        val result = transition(KaiStepState.PENDING, KaiStepState.READY,
            ctx.copy(allRequiredDepsPassed = true))
        assertThat(assertAccepted(result).newState).isEqualTo(KaiStepState.READY)
    }

    @Test
    fun pendingToSkippedAndCancelledAccepted() {
        assertThat(transition(KaiStepState.PENDING, KaiStepState.SKIPPED_WITH_REASON))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.PENDING, KaiStepState.CANCELLED))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun readyToAwaitingApprovalRequiresR2WithoutPreapproval() {
        val notR2 = transition(KaiStepState.READY, KaiStepState.AWAITING_APPROVAL,
            ctx.copy(riskTier = RiskTier.R0_READ_ONLY, hasValidPreapproval = false))
        assertThat(notR2).isInstanceOf(StepTransitionResult.Rejected::class.java)

        val preapproved = transition(KaiStepState.READY, KaiStepState.AWAITING_APPROVAL,
            ctx.copy(riskTier = RiskTier.R2_CONSEQUENTIAL_EXEC, hasValidPreapproval = true))
        assertThat(preapproved).isInstanceOf(StepTransitionResult.Rejected::class.java)

        val ok = transition(KaiStepState.READY, KaiStepState.AWAITING_APPROVAL,
            ctx.copy(riskTier = RiskTier.R2_CONSEQUENTIAL_EXEC, hasValidPreapproval = false))
        assertThat(ok).isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun readyToRunningSkippedCancelledAccepted() {
        assertThat(transition(KaiStepState.READY, KaiStepState.RUNNING))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.READY, KaiStepState.SKIPPED_WITH_REASON))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.READY, KaiStepState.CANCELLED))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun awaitingApprovalExpiryIncrementsExpiriesAndPausesAtThree() {
        val first = transition(KaiStepState.AWAITING_APPROVAL, KaiStepState.READY,
            ctx.copy(approvalExpiries = 0, maxApprovalExpiries = 3))
        val firstAcc = assertAccepted(first)
        assertThat(firstAcc.approvalExpiries).isEqualTo(1)
        assertThat(firstAcc.pauseParentTask).isFalse()

        val third = transition(KaiStepState.AWAITING_APPROVAL, KaiStepState.READY,
            ctx.copy(approvalExpiries = 2, maxApprovalExpiries = 3))
        val thirdAcc = assertAccepted(third)
        assertThat(thirdAcc.approvalExpiries).isEqualTo(3)
        assertThat(thirdAcc.pauseParentTask).isTrue()
    }

    @Test
    fun awaitingApprovalToRunningReadySkippedCancelledAccepted() {
        for (to in listOf(KaiStepState.RUNNING, KaiStepState.READY,
            KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED)) {
            assertThat(transition(KaiStepState.AWAITING_APPROVAL, to))
                .isInstanceOf(StepTransitionResult.Accepted::class.java)
        }
    }

    @Test
    fun awaitingApprovalDenialIsNonRetryableFailed() {
        val result = transition(KaiStepState.AWAITING_APPROVAL, KaiStepState.FAILED)
        assertThat(result).isInstanceOf(StepTransitionResult.Accepted::class.java)
        val accepted = result as StepTransitionResult.Accepted
        assertThat(accepted.retryCount).isEqualTo(0) // denial does not consume a retry
    }

    @Test
    fun runningToVerifyingFailedUnknownAccepted() {
        assertThat(transition(KaiStepState.RUNNING, KaiStepState.VERIFYING))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.RUNNING, KaiStepState.FAILED))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.RUNNING, KaiStepState.UNKNOWN_EXTERNAL_STATE))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun runningToCancelledRequiresZeroOpsInFlight() {
        val rejected = transition(KaiStepState.RUNNING, KaiStepState.CANCELLED,
            ctx.copy(adapterZeroOpsInFlight = false))
        assertThat(assertRejected(rejected).reason).contains("zero operations in flight")

        val accepted = transition(KaiStepState.RUNNING, KaiStepState.CANCELLED,
            ctx.copy(adapterZeroOpsInFlight = true))
        assertThat(assertAccepted(accepted).newState).isEqualTo(KaiStepState.CANCELLED)
    }

    @Test
    fun verifyingToPassedRequiresVerifier() {
        val byWorker = transition(KaiStepState.VERIFYING, KaiStepState.PASSED,
            ctx.copy(setByVerifier = false))
        assertThat(byWorker).isInstanceOf(StepTransitionResult.Rejected::class.java)
        assertThat(assertRejected(byWorker).reason).contains("worker or model")

        val byVerifier = transition(KaiStepState.VERIFYING, KaiStepState.PASSED,
            ctx.copy(setByVerifier = true))
        assertThat(byVerifier).isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun verifyingToVerifyFailedFailedUnknownAccepted() {
        assertThat(transition(KaiStepState.VERIFYING, KaiStepState.VERIFY_FAILED))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.VERIFYING, KaiStepState.FAILED))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
        assertThat(transition(KaiStepState.VERIFYING, KaiStepState.UNKNOWN_EXTERNAL_STATE))
            .isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun unknownExternalStateToVerifyingRequiresEvidence() {
        val rejected = transition(KaiStepState.UNKNOWN_EXTERNAL_STATE, KaiStepState.VERIFYING,
            ctx.copy(evidenceRecorded = false))
        assertThat(rejected).isInstanceOf(StepTransitionResult.Rejected::class.java)

        val accepted = transition(KaiStepState.UNKNOWN_EXTERNAL_STATE, KaiStepState.VERIFYING,
            ctx.copy(evidenceRecorded = true))
        assertThat(accepted).isInstanceOf(StepTransitionResult.Accepted::class.java)
    }

    @Test
    fun failedToReadyIsBoundedRetry() {
        val firstRetry = transition(KaiStepState.FAILED, KaiStepState.READY,
            ctx.copy(retryCount = 0, maxRetries = 2, noRetryOutcome = false,
                previousFailureSignature = null, currentFailureSignature = "sig-1"))
        assertThat(firstRetry).isInstanceOf(StepTransitionResult.Accepted::class.java)
        val acc = firstRetry as StepTransitionResult.Accepted
        assertThat(acc.retryCount).isEqualTo(1)

        val boundExhausted = transition(KaiStepState.FAILED, KaiStepState.READY,
            ctx.copy(retryCount = 2, maxRetries = 2, noRetryOutcome = false))
        assertThat(boundExhausted).isInstanceOf(StepTransitionResult.Rejected::class.java)
        assertThat(assertRejected(boundExhausted).reason).contains("retry bound exhausted")
    }

    @Test
    fun failedToReadyRefusedNoRetryOutcome() {
        val result = transition(KaiStepState.FAILED, KaiStepState.READY,
            ctx.copy(noRetryOutcome = true))
        assertThat(result).isInstanceOf(StepTransitionResult.Rejected::class.java)
        assertThat(assertRejected(result).reason).contains("policy denial / invalid args / quota exhaustion")
    }

    @Test
    fun failedToReadyRefusesRepeatedFailureSignature() {
        val result = transition(KaiStepState.FAILED, KaiStepState.READY,
            ctx.copy(retryCount = 0, maxRetries = 2, noRetryOutcome = false,
                previousFailureSignature = "sig-1", currentFailureSignature = "sig-1"))
        assertThat(result).isInstanceOf(StepTransitionResult.Rejected::class.java)
        assertThat(assertRejected(result).reason).contains("same failure signature repeated")
    }

    @Test
    fun verifyFailedToReadyFollowsSameRules() {
        val ok = transition(KaiStepState.VERIFY_FAILED, KaiStepState.READY,
            ctx.copy(retryCount = 0, maxRetries = 2, noRetryOutcome = false))
        assertThat(ok).isInstanceOf(StepTransitionResult.Accepted::class.java)

        val refused = transition(KaiStepState.VERIFY_FAILED, KaiStepState.READY,
            ctx.copy(noRetryOutcome = true))
        assertThat(refused).isInstanceOf(StepTransitionResult.Rejected::class.java)
    }

    @Test
    fun failedSkippedCancelledToSkippedAndCancelledAccepted() {
        for (from in listOf(KaiStepState.FAILED, KaiStepState.VERIFY_FAILED)) {
            assertThat(transition(from, KaiStepState.SKIPPED_WITH_REASON))
                .isInstanceOf(StepTransitionResult.Accepted::class.java)
            assertThat(transition(from, KaiStepState.CANCELLED))
                .isInstanceOf(StepTransitionResult.Accepted::class.java)
        }
    }

    @Test
    fun immutableStatesRejectAllTransitions() {
        for (immutable in listOf(KaiStepState.PASSED, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED)) {
            for (to in listOf(KaiStepState.RUNNING, KaiStepState.PENDING, KaiStepState.VERIFYING)) {
                val result = transition(immutable, to)
                assertThat(result).isInstanceOf(StepTransitionResult.Rejected::class.java)
                assertThat(assertRejected(result).reason).contains("is immutable")
            }
        }
    }
}
