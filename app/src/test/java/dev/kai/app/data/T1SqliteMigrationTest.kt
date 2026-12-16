package dev.kai.app.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * DDL-level verification of the SQLite v2 migration (Blueprint §11.1–11.6).
 *
 * SQLiteOpenHelper itself requires the Android framework, so this test asserts the schema
 * statements and version constants that onCreate/onUpgrade execute. The statements are
 * `internal` so they can be asserted without instantiating a database.
 */
class T1SqliteMigrationTest {

    @Test
    fun schemaVersionIsBumpedToV2() {
        assertThat(KaiSqliteOpenHelper.DB_VERSION).isEqualTo(2)
        assertThat(KaiSqliteOpenHelper.KAI_SCHEMA_VERSION).isEqualTo(2)
    }

    @Test
    fun v2MigrationCreatesAllSixRequiredTables() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS kai_task")
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS kai_plan")
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS kai_step")
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS kai_action")
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS kai_budget_ledger")
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS kai_evidence")
    }

    @Test
    fun v2TablesAreIdempotentAcrossCrashBoundaries() {
        for (stmt in KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS) {
            if (stmt.startsWith("CREATE TABLE", ignoreCase = true)) {
                assertThat(stmt).contains("IF NOT EXISTS")
            }
        }
    }

    @Test
    fun kaiTaskHasPrimaryKeyVersionAndStateCheck() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        val taskBlock = extractBlock(ddl, "kai_task")
        assertThat(taskBlock).contains("task_id TEXT PRIMARY KEY")
        assertThat(taskBlock).contains("version INTEGER NOT NULL DEFAULT 1")
        assertThat(taskBlock).contains("state TEXT NOT NULL CHECK (state IN (")
        assertThat(taskBlock).contains("'COMPLETED_WITH_EVIDENCE'")
        assertThat(taskBlock).contains("'CANCELLED'")
        assertThat(taskBlock).contains("unresolved_actions INTEGER NOT NULL DEFAULT 0")
        assertThat(taskBlock).contains("FOREIGN KEY (continuation_of) REFERENCES kai_task(task_id) ON DELETE RESTRICT")
    }

    @Test
    fun kaiPlanIsVersionedAndImmutable() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        val block = extractBlock(ddl, "kai_plan")
        assertThat(block).contains("plan_revision INTEGER NOT NULL")
        assertThat(block).contains("superseded_revision INTEGER")
        assertThat(block).contains("UNIQUE (task_id, plan_revision)")
        assertThat(block).contains("FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT")
    }

    @Test
    fun kaiStepHasStatesAndRetryBookkeeping() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        val block = extractBlock(ddl, "kai_step")
        assertThat(block).contains("step_id TEXT PRIMARY KEY")
        assertThat(block).contains("plan_revision INTEGER NOT NULL")
        assertThat(block).contains("retry_count INTEGER NOT NULL DEFAULT 0")
        assertThat(block).contains("approval_expiries INTEGER NOT NULL DEFAULT 0")
        assertThat(block).contains("last_failure_signature TEXT")
        assertThat(block).contains("FOREIGN KEY (task_id, plan_revision) REFERENCES kai_plan(task_id, plan_revision) ON DELETE RESTRICT")
        assertThat(block).contains("'UNKNOWN_EXTERNAL_STATE'")
        assertThat(block).contains("'SKIPPED_WITH_REASON'")
    }

    @Test
    fun kaiActionHasFullDispatchContract() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        val block = extractBlock(ddl, "kai_action")
        assertThat(block).contains("operation_id TEXT PRIMARY KEY")
        assertThat(block).contains("idempotency_key TEXT NOT NULL UNIQUE")
        assertThat(block).contains("request_hash TEXT NOT NULL")
        assertThat(block).contains("adapter_fingerprint TEXT NOT NULL")
        assertThat(block).contains("approval_token_hash TEXT")
        assertThat(block).contains("'RECONCILED_SUCCEEDED'")
        assertThat(block).contains("'RECONCILED_FAILED'")
        assertThat(block).contains("'CANCELLED_BEFORE_DISPATCH'")
        assertThat(block).contains("FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT")
        assertThat(block).contains("FOREIGN KEY (step_id) REFERENCES kai_step(step_id) ON DELETE RESTRICT")
    }

    @Test
    fun kaiBudgetLedgerHasUnitsAndStates() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        val block = extractBlock(ddl, "kai_budget_ledger")
        assertThat(block).contains("unit TEXT NOT NULL CHECK (unit IN ('TOKENS','WALL_MS','TOOL_CALLS','WORKERS','RETRIES','REPLANS','BYTES','COST_MICROS'))")
        assertThat(block).contains("usage_source TEXT NOT NULL CHECK (usage_source IN ('PROVIDER_REPORTED','LOCALLY_ESTIMATED','UNKNOWN'))")
        assertThat(block).contains("ledger_state TEXT NOT NULL CHECK (ledger_state IN ('RESERVED','COMMITTED','RELEASED','EXHAUSTED'))")
        assertThat(block).contains("FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT")
    }

    @Test
    fun kaiEvidenceHasGradesAndTypes() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        val block = extractBlock(ddl, "kai_evidence")
        assertThat(block).contains("evidence_type TEXT NOT NULL CHECK (evidence_type IN ('COMMAND','READBACK','DIFF','SOURCE_CHECK','RECEIPT','USER','NONE'))")
        assertThat(block).contains("evidence_grade TEXT NOT NULL CHECK (evidence_grade IN ('ISOLATED','CI_RECEIPT','USER','STATIC'))")
        assertThat(block).contains("passed INTEGER NOT NULL CHECK (passed IN (0,1))")
        assertThat(block).contains("content_hash TEXT NOT NULL")
        assertThat(block).contains("FOREIGN KEY (operation_id) REFERENCES kai_action(operation_id) ON DELETE RESTRICT")
    }

    @Test
    fun v2IndexesAreCreated() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        assertThat(ddl).contains("CREATE INDEX IF NOT EXISTS idx_kai_task_state ON kai_task(state, updated_at_ms)")
        assertThat(ddl).contains("CREATE INDEX IF NOT EXISTS idx_kai_step_task_rev ON kai_step(task_id, plan_revision, order_index)")
        assertThat(ddl).contains("CREATE INDEX IF NOT EXISTS idx_kai_action_task_state ON kai_action(task_id, state)")
        assertThat(ddl).contains("CREATE INDEX IF NOT EXISTS idx_kai_budget_task_day ON kai_budget_ledger(task_id, day_utc, unit)")
        assertThat(ddl).contains("CREATE INDEX IF NOT EXISTS idx_kai_evidence_task_crit ON kai_evidence(task_id, criterion_id)")
    }

    @Test
    fun noV1TableIsDroppedOrAltered() {
        val ddl = KaiSqliteOpenHelper.V2_SCHEMA_STATEMENTS.joinToString("\n")
        assertThat(ddl.contains("DROP TABLE")).isFalse()
        assertThat(ddl.contains("ALTER TABLE")).isFalse()
        assertThat(ddl.contains("DELETE FROM")).isFalse()
    }

    private fun extractBlock(ddl: String, tableName: String): String {
        val marker = "CREATE TABLE IF NOT EXISTS $tableName ("
        val start = ddl.indexOf(marker)
        assertThat(start).isAtLeast(0)
        // Find the matching closing paren for this block.
        var depth = 0
        var end = start
        for (i in start until ddl.length) {
            when (ddl[i]) {
                '(' -> depth++
                ')' -> { depth--; if (depth == 0) { end = i; break } }
            }
        }
        return ddl.substring(start, end + 1)
    }
}
