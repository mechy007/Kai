package dev.kai.app.t1

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class T1BudgetLedgerTest {

    @Test
    fun under80PercentIsOk() {
        assertThat(BudgetLedger.status(79, 100)).isEqualTo(BudgetStatus.OK)
        assertThat(BudgetLedger.status(0, 1000)).isEqualTo(BudgetStatus.OK)
        assertThat(BudgetLedger.shouldWarn(79, 100)).isFalse()
        assertThat(BudgetLedger.shouldPause(79, 100)).isFalse()
    }

    @Test
    fun at80PercentWarns() {
        assertThat(BudgetLedger.status(80, 100)).isEqualTo(BudgetStatus.WARN_80)
        assertThat(BudgetLedger.shouldWarn(80, 100)).isTrue()
        assertThat(BudgetLedger.shouldPause(80, 100)).isFalse()
        // Boundary just below 80%.
        assertThat(BudgetLedger.status(79, 100)).isEqualTo(BudgetStatus.OK)
    }

    @Test
    fun at100PercentPauses() {
        assertThat(BudgetLedger.status(100, 100)).isEqualTo(BudgetStatus.PAUSED_100)
        assertThat(BudgetLedger.shouldPause(100, 100)).isTrue()
        assertThat(BudgetLedger.shouldWarn(100, 100)).isFalse()
        // Above 100% also pauses.
        assertThat(BudgetLedger.status(150, 100)).isEqualTo(BudgetStatus.PAUSED_100)
    }

    @Test
    fun unconstrainedLimitIsOkUnlessConsumed() {
        assertThat(BudgetLedger.status(0, 0)).isEqualTo(BudgetStatus.OK)
        assertThat(BudgetLedger.status(5, 0)).isEqualTo(BudgetStatus.PAUSED_100)
        assertThat(BudgetLedger.status(5, -1)).isEqualTo(BudgetStatus.PAUSED_100)
    }

    @Test
    fun snapshotMirrorsLedgerColumns() {
        val snap = BudgetLedger.snapshot(
            entryId = "e-1", taskId = "t-1", unit = "TOKENS",
            reserved = 100_000, consumed = 85_000, limit = 100_000,
            usageSource = "LOCALLY_ESTIMATED"
        )
        assertThat(snap.unit).isEqualTo("TOKENS")
        assertThat(snap.reserved).isEqualTo(100_000)
        assertThat(snap.consumed).isEqualTo(85_000)
        assertThat(snap.limit).isEqualTo(100_000)
        assertThat(snap.status).isEqualTo(BudgetStatus.WARN_80)
    }
}
