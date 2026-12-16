package dev.kai.app.t1

/**
 * Budget ledger status (Blueprint §9.8): warn at 80% of budget, checkpoint & pause at 100%.
 *
 * Usage source is labelled PROVIDER_REPORTED, LOCALLY_ESTIMATED or UNKNOWN and is persisted in
 * `kai_budget_ledger`; this class is the pure in-memory decision point used before dispatch.
 */
enum class BudgetStatus {
    OK,           // Under 80% — dispatch allowed.
    WARN_80,      // At or above 80% — warn, continue with checkpoint.
    PAUSED_100    // At or above 100% — pause the task; no further dispatch until budget is reset.
}

data class BudgetSnapshot(
    val unit: String,
    val reserved: Long,
    val consumed: Long,
    val limit: Long,
    val status: BudgetStatus
)

/**
 * Pure budget guard. All amounts are long counts (tokens, wall ms, tool calls, workers, retries,
 * replans, bytes, or cost micros). No Android or network dependencies.
 */
object BudgetLedger {

    /**
     * Returns the budget status for `consumed` against `limit`.
     * A limit <= 0 is treated as unconstrained (OK) unless something has already been consumed.
     */
    fun status(consumed: Long, limit: Long): BudgetStatus {
        if (limit <= 0) return if (consumed > 0) BudgetStatus.PAUSED_100 else BudgetStatus.OK
        val percent = consumed * 100 / limit
        return when {
            percent >= 100 -> BudgetStatus.PAUSED_100
            percent >= 80 -> BudgetStatus.WARN_80
            else -> BudgetStatus.OK
        }
    }

    fun shouldWarn(consumed: Long, limit: Long): Boolean = status(consumed, limit) == BudgetStatus.WARN_80
    fun shouldPause(consumed: Long, limit: Long): Boolean = status(consumed, limit) == BudgetStatus.PAUSED_100

    /**
     * Snapshot of a single ledger entry mirroring kai_budget_ledger columns.
     */
    fun snapshot(
        entryId: String,
        taskId: String,
        unit: String,
        reserved: Long,
        consumed: Long,
        limit: Long,
        usageSource: String
    ): BudgetSnapshot =
        BudgetSnapshot(unit, reserved, consumed, limit, status(consumed, limit))
}
