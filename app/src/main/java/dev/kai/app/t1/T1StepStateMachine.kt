package dev.kai.app.t1

/**
 * Step state machine (Blueprint §9.2).
 *
 * States: PENDING, READY, AWAITING_APPROVAL, RUNNING, VERIFYING, PASSED, FAILED,
 * VERIFY_FAILED, UNKNOWN_EXTERNAL_STATE, SKIPPED_WITH_REASON, CANCELLED.
 *
 * PASSED/SKIPPED_WITH_REASON/CANCELLED are immutable. PASSED cannot be set by a worker or model.
 * Retry from FAILED/VERIFY_FAILED is bounded (max 2 retries per step, §9.8) and refused for policy
 * denials, invalid arguments, or quota exhaustion; a step may not retry after the same failure
 * signature twice.
 *
 * Pure Kotlin: validates the edge and returns the next state (+ retry/expiry bookkeeping hints).
 */

enum class KaiStepState {
    PENDING,
    READY,
    AWAITING_APPROVAL,
    RUNNING,
    VERIFYING,
    PASSED,
    FAILED,
    VERIFY_FAILED,
    UNKNOWN_EXTERNAL_STATE,
    SKIPPED_WITH_REASON,
    CANCELLED
}

data class StepTransitionContext(
    /** All required predecessor dependencies are PASSED (optional deps may be SKIPPED_WITH_REASON). */
    val allRequiredDepsPassed: Boolean = false,
    /** Step risk tier (used for AWAITING_APPROVAL gating). */
    val riskTier: RiskTier = RiskTier.R0_READ_ONLY,
    /** A valid, unexpired preapproval exists for this step. */
    val hasValidPreapproval: Boolean = false,
    /** Current retry count for this step. */
    val retryCount: Int = 0,
    /** Maximum retries allowed (default 2 per §9.8). */
    val maxRetries: Int = 2,
    /** The failure signature of the previous attempt, if any. */
    val previousFailureSignature: String? = null,
    /** The failure signature of the attempt being retried. */
    val currentFailureSignature: String? = null,
    /** True if the prior outcome was a policy denial, invalid args, or quota exhaustion (no retry). */
    val noRetryOutcome: Boolean = false,
    /** Adapter proves zero operations remain in flight (required for RUNNING -> CANCELLED). */
    val adapterZeroOpsInFlight: Boolean = false,
    /** Adapter reconciliation/readback produced a new kai_evidence record. */
    val evidenceRecorded: Boolean = false,
    /** PASSED cannot be set by a worker or model: true when the caller is a verifier/Kai. */
    val setByVerifier: Boolean = false,
    /** Number of approval expiries so far for this step. */
    val approvalExpiries: Int = 0,
    /** Max approval expiries before the parent task is paused (default 3 per §9.2). */
    val maxApprovalExpiries: Int = 3
)

sealed interface StepTransitionResult {
    data class Accepted(
        val newState: KaiStepState,
        val retryCount: Int,
        val approvalExpiries: Int,
        val pauseParentTask: Boolean = false
    ) : StepTransitionResult
    data class Rejected(
        val reason: String,
        val state: KaiStepState,
        val retryCount: Int,
        val approvalExpiries: Int
    ) : StepTransitionResult
}

object T1StepStateMachine {

    private val IMMUTABLE = setOf(KaiStepState.PASSED, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED)

    private val ALLOWED: Map<KaiStepState, Set<KaiStepState>> = mapOf(
        KaiStepState.PENDING to setOf(KaiStepState.READY, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED),
        KaiStepState.READY to setOf(KaiStepState.AWAITING_APPROVAL, KaiStepState.RUNNING, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED),
        KaiStepState.AWAITING_APPROVAL to setOf(KaiStepState.RUNNING, KaiStepState.READY, KaiStepState.FAILED, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED),
        KaiStepState.RUNNING to setOf(KaiStepState.VERIFYING, KaiStepState.FAILED, KaiStepState.UNKNOWN_EXTERNAL_STATE, KaiStepState.CANCELLED),
        KaiStepState.VERIFYING to setOf(KaiStepState.PASSED, KaiStepState.VERIFY_FAILED, KaiStepState.FAILED, KaiStepState.UNKNOWN_EXTERNAL_STATE),
        KaiStepState.FAILED to setOf(KaiStepState.READY, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED),
        KaiStepState.VERIFY_FAILED to setOf(KaiStepState.READY, KaiStepState.SKIPPED_WITH_REASON, KaiStepState.CANCELLED),
        KaiStepState.UNKNOWN_EXTERNAL_STATE to setOf(KaiStepState.VERIFYING),
        KaiStepState.PASSED to emptySet(),
        KaiStepState.SKIPPED_WITH_REASON to emptySet(),
        KaiStepState.CANCELLED to emptySet()
    )

    /**
     * Attempts a step state transition `from -> to`.
     *
     * Returns `Accepted` with updated bookkeeping when the edge and all guards hold,
     * otherwise `Rejected` with a reason (state and bookkeeping unchanged).
     */
    fun transition(from: KaiStepState, to: KaiStepState, ctx: StepTransitionContext): StepTransitionResult {
        // Immutable terminal-ish states (§9.2).
        if (from in IMMUTABLE) {
            return StepTransitionResult.Rejected(
                "state $from is immutable", from, ctx.retryCount, ctx.approvalExpiries
            )
        }
        val allowedNext = ALLOWED[from] ?: emptySet()
        if (to !in allowedNext) {
            return StepTransitionResult.Rejected(
                "transition $from -> $to is not allowed", from, ctx.retryCount, ctx.approvalExpiries
            )
        }

        val nextRetry = ctx.retryCount
        val nextExpiries = ctx.approvalExpiries
        var pauseParent = false

        when {
            from == KaiStepState.PENDING && to == KaiStepState.READY ->
                // -> READY only when all required predecessor dependencies are PASSED.
                if (!ctx.allRequiredDepsPassed) {
                    return StepTransitionResult.Rejected(
                        "PENDING -> READY requires all required predecessor dependencies PASSED",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }

            from == KaiStepState.READY && to == KaiStepState.AWAITING_APPROVAL ->
                // -> AWAITING_APPROVAL for R2 without valid preapproval.
                if (ctx.riskTier != RiskTier.R2_CONSEQUENTIAL_EXEC || ctx.hasValidPreapproval) {
                    return StepTransitionResult.Rejected(
                        "READY -> AWAITING_APPROVAL only for R2 without valid preapproval",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }

            from == KaiStepState.AWAITING_APPROVAL && to == KaiStepState.READY -> {
                // Expiry returns to READY, increments approval_expiries (does NOT consume a retry);
                // 3 expiries pause the parent task (needs_approval).
                val expiries = ctx.approvalExpiries + 1
                if (expiries >= ctx.maxApprovalExpiries) pauseParent = true
                return StepTransitionResult.Accepted(to, ctx.retryCount, expiries, pauseParent)
            }

            from == KaiStepState.AWAITING_APPROVAL && to == KaiStepState.FAILED ->
                // Denial -> non-retryable FAILED.
                return StepTransitionResult.Accepted(to, ctx.retryCount, ctx.approvalExpiries)

            from == KaiStepState.RUNNING && to == KaiStepState.CANCELLED ->
                // Allowed only when adapter proves zero operations remain in flight.
                if (!ctx.adapterZeroOpsInFlight) {
                    return StepTransitionResult.Rejected(
                        "RUNNING -> CANCELLED only when adapter proves zero operations in flight",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }

            from == KaiStepState.VERIFYING && to == KaiStepState.PASSED ->
                // PASSED cannot be set by worker or model.
                if (!ctx.setByVerifier) {
                    return StepTransitionResult.Rejected(
                        "VERIFYING -> PASSED cannot be set by a worker or model",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }

            from == KaiStepState.UNKNOWN_EXTERNAL_STATE && to == KaiStepState.VERIFYING ->
                // Allowed only after adapter reconciliation/readback produced a new kai_evidence record.
                if (!ctx.evidenceRecorded) {
                    return StepTransitionResult.Rejected(
                        "UNKNOWN_EXTERNAL_STATE -> VERIFYING only after adapter reconciliation evidence",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }

            (from == KaiStepState.FAILED || from == KaiStepState.VERIFY_FAILED) && to == KaiStepState.READY -> {
                // Retry bounded: retry_count < maxRetries; no repeat after same failure signature twice;
                // no retry on policy denial / invalid args / quota exhaustion.
                if (ctx.noRetryOutcome) {
                    return StepTransitionResult.Rejected(
                        "$from -> READY refused: prior outcome is policy denial / invalid args / quota exhaustion",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }
                if (ctx.retryCount >= ctx.maxRetries) {
                    return StepTransitionResult.Rejected(
                        "$from -> READY retry bound exhausted (${ctx.retryCount}/${ctx.maxRetries})",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }
                if (ctx.currentFailureSignature != null &&
                    ctx.currentFailureSignature == ctx.previousFailureSignature) {
                    return StepTransitionResult.Rejected(
                        "$from -> READY refused: same failure signature repeated (${ctx.currentFailureSignature})",
                        from, ctx.retryCount, ctx.approvalExpiries
                    )
                }
                return StepTransitionResult.Accepted(to, ctx.retryCount + 1, ctx.approvalExpiries)
            }
        }

        return StepTransitionResult.Accepted(to, nextRetry, nextExpiries, pauseParent)
    }
}
