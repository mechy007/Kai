package dev.kai.app.t1

/**
 * Task state machine (Blueprint §9.1).
 *
 * States: DRAFT, PLANNING, RUNNING, VERIFYING, PAUSED, COMPLETED_WITH_EVIDENCE,
 * PARTIALLY_COMPLETED, NOT_COMPLETED, CANCEL_REQUESTED, CANCELLED.
 *
 * Transitions are strictly guarded. CANCELLED means stopped from Kai's side — not rolled back —
 * and no closure path deletes kai_action rows; unresolved actions are retained and reported.
 *
 * This is a pure Kotlin machine: it validates the edge, checks the optimistic version, and returns
 * the next state + version. The runtime persists the result atomically in SQLite.
 */

enum class KaiTaskState {
    DRAFT,
    PLANNING,
    RUNNING,
    VERIFYING,
    PAUSED,
    COMPLETED_WITH_EVIDENCE,
    PARTIALLY_COMPLETED,
    NOT_COMPLETED,
    CANCEL_REQUESTED,
    CANCELLED
}

data class TaskTransitionContext(
    /** How many actions have been dispatched for this task (DRAFT->CANCELLED requires zero). */
    val actionsDispatched: Int = 0,
    /** Replan count already committed for this task. */
    val replanCount: Int = 0,
    /** Maximum replans allowed (default 2 per §9.8). */
    val maxReplans: Int = 2,
    /** A valid AcceptedTaskContract + PlanRevision has been committed. */
    val hasCommittedContract: Boolean = false,
    /** A kai_budget_ledger reservation has been committed. */
    val hasReservedBudget: Boolean = false,
    /** Current number of unresolved kai_action records. */
    val unresolvedActions: Int = 0,
    /** Whether the user explicitly closed via a user-visible close action. */
    val userExplicitClose: Boolean = false,
    /** The version currently stored on the task row. */
    val currentVersion: Int = 1,
    /** The version the caller expects (optimistic concurrency guard). */
    val expectedVersion: Int = 1
)

sealed interface TaskTransitionResult {
    data class Accepted(val newState: KaiTaskState, val newVersion: Int) : TaskTransitionResult
    data class Rejected(val reason: String, val state: KaiTaskState, val version: Int) : TaskTransitionResult
}

object T1TaskStateMachine {

    private val TERMINAL = setOf(
        KaiTaskState.COMPLETED_WITH_EVIDENCE,
        KaiTaskState.PARTIALLY_COMPLETED,
        KaiTaskState.NOT_COMPLETED,
        KaiTaskState.CANCELLED
    )

    private val ALLOWED: Map<KaiTaskState, Set<KaiTaskState>> = mapOf(
        KaiTaskState.DRAFT to setOf(KaiTaskState.PLANNING, KaiTaskState.CANCELLED),
        KaiTaskState.PLANNING to setOf(KaiTaskState.RUNNING, KaiTaskState.PAUSED, KaiTaskState.NOT_COMPLETED, KaiTaskState.CANCEL_REQUESTED),
        KaiTaskState.RUNNING to setOf(KaiTaskState.VERIFYING, KaiTaskState.PAUSED, KaiTaskState.PLANNING, KaiTaskState.CANCEL_REQUESTED),
        KaiTaskState.VERIFYING to setOf(KaiTaskState.RUNNING, KaiTaskState.PAUSED, KaiTaskState.COMPLETED_WITH_EVIDENCE, KaiTaskState.PARTIALLY_COMPLETED, KaiTaskState.NOT_COMPLETED, KaiTaskState.CANCEL_REQUESTED),
        KaiTaskState.PAUSED to setOf(KaiTaskState.PLANNING, KaiTaskState.RUNNING, KaiTaskState.VERIFYING, KaiTaskState.PARTIALLY_COMPLETED, KaiTaskState.NOT_COMPLETED, KaiTaskState.CANCEL_REQUESTED, KaiTaskState.CANCELLED),
        KaiTaskState.CANCEL_REQUESTED to setOf(KaiTaskState.CANCELLED, KaiTaskState.PAUSED),
        KaiTaskState.COMPLETED_WITH_EVIDENCE to emptySet(),
        KaiTaskState.PARTIALLY_COMPLETED to emptySet(),
        KaiTaskState.NOT_COMPLETED to emptySet(),
        KaiTaskState.CANCELLED to emptySet()
    )

    /**
     * Attempts a state transition `from -> to`.
     *
     * Returns `Accepted` with the incremented version when the edge and all guards hold,
     * otherwise `Rejected` with a reason (state and version unchanged).
     */
    fun transition(from: KaiTaskState, to: KaiTaskState, ctx: TaskTransitionContext): TaskTransitionResult {
        // Optimistic version check (§9.3).
        if (ctx.expectedVersion != ctx.currentVersion) {
            return TaskTransitionResult.Rejected(
                "version_mismatch: expected ${ctx.expectedVersion}, current ${ctx.currentVersion}",
                from,
                ctx.currentVersion
            )
        }
        // Terminal states are immutable (§9.1).
        if (from in TERMINAL) {
            return TaskTransitionResult.Rejected(
                "terminal state $from cannot transition", from, ctx.currentVersion
            )
        }
        val allowedNext = ALLOWED[from] ?: emptySet()
        if (to !in allowedNext) {
            return TaskTransitionResult.Rejected(
                "transition $from -> $to is not allowed", from, ctx.currentVersion
            )
        }

        // Rule-specific guards.
        when {
            from == KaiTaskState.DRAFT && to == KaiTaskState.CANCELLED ->
                if (ctx.actionsDispatched > 0) {
                    return TaskTransitionResult.Rejected(
                        "DRAFT -> CANCELLED only before any action dispatch", from, ctx.currentVersion
                    )
                }

            from == KaiTaskState.PLANNING && to == KaiTaskState.RUNNING ->
                if (!ctx.hasCommittedContract || !ctx.hasReservedBudget) {
                    return TaskTransitionResult.Rejected(
                        "PLANNING -> RUNNING requires committed AcceptedTaskContract + PlanRevision + reserved kai_budget_ledger",
                        from,
                        ctx.currentVersion
                    )
                }

            from == KaiTaskState.RUNNING && to == KaiTaskState.PLANNING ->
                // Bounded replan (§9.1, §9.8): replan_count < max_replans (default 2).
                if (ctx.replanCount >= ctx.maxReplans) {
                    return TaskTransitionResult.Rejected(
                        "RUNNING -> PLANNING replan bound exhausted (${ctx.replanCount}/${ctx.maxReplans})",
                        from,
                        ctx.currentVersion
                    )
                }

            from == KaiTaskState.PAUSED && to == KaiTaskState.CANCELLED ->
                // §9.1 cancellation correction: only via explicit user-visible close action.
                // Retains all unresolved kai_action records (unresolved_actions reported accurately).
                if (!ctx.userExplicitClose) {
                    return TaskTransitionResult.Rejected(
                        "PAUSED -> CANCELLED requires an explicit user-visible close action", from, ctx.currentVersion
                    )
                }

            from == KaiTaskState.CANCEL_REQUESTED && to == KaiTaskState.CANCELLED ->
                // -> CANCELLED only when unresolved_actions == 0 OR user explicitly closes
                // accepting unresolved actions; otherwise -> PAUSED (pause_reason = needs_review).
                if (ctx.unresolvedActions > 0 && !ctx.userExplicitClose) {
                    return TaskTransitionResult.Rejected(
                        "CANCEL_REQUESTED -> CANCELLED requires unresolved_actions == 0 or explicit user close",
                        from,
                        ctx.currentVersion
                    )
                }
        }

        return TaskTransitionResult.Accepted(to, ctx.currentVersion + 1)
    }
}
