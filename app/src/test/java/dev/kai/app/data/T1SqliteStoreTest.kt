package dev.kai.app.data

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

class T1SqliteStoreTest {

    private fun newStore(db: T1Db = FakeT1Db()): T1SqliteStore = T1SqliteStore(db)

    // ------------------------------------------------------------------
    // kai_task CRUD
    // ------------------------------------------------------------------

    @Test
    fun createTaskPersistsAndGetTaskReturnsIt() {
        val db = FakeT1Db()
        val store = newStore(db)

        val row = store.createTask(
            taskId = "task-1",
            originalRequestRef = "req-1",
            originalRequestHash = "abc123",
            acceptedContractVersion = 1,
            acceptedContractHash = "hash1",
            acceptedContractJson = "{\"goal\":\"test\"}"
        )

        assertThat(row.taskId).isEqualTo("task-1")
        assertThat(row.state).isEqualTo("DRAFT")
        assertThat(row.version).isEqualTo(1)
        assertThat(row.unresolvedActions).isEqualTo(0)
        assertThat(row.currentPlanRevision).isEqualTo(0)

        val fetched = store.getTask("task-1")
        assertThat(fetched).isNotNull()
        assertThat(fetched!!.taskId).isEqualTo("task-1")
        assertThat(fetched.version).isEqualTo(1)
    }

    @Test
    fun getTaskReturnsNullForUnknownId() {
        val store = newStore()
        assertThat(store.getTask("nope")).isNull()
    }

    @Test
    fun listTasksReturnsAllTasks() {
        val db = FakeT1Db()
        val store = newStore(db)
        store.createTask(taskId = "task-1", originalRequestRef = "r1", originalRequestHash = "h1",
            acceptedContractVersion = 1, acceptedContractHash = "c1", acceptedContractJson = "{}")
        store.createTask(taskId = "task-2", originalRequestRef = "r2", originalRequestHash = "h2",
            acceptedContractVersion = 1, acceptedContractHash = "c2", acceptedContractJson = "{}")

        val tasks = store.listTasks()
        assertThat(tasks).hasSize(2)
        assertThat(tasks.map { it.taskId }.sorted()).containsExactly("task-1", "task-2")
    }

    @Test
    fun updateTaskStateChangesStateAndVersion() {
        val store = newStore()
        val row = store.createTask(
            taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}"
        )

        val updated = store.updateTaskState(
            taskId = "task-1", expectedVersion = 1, newState = "PLANNING", newVersion = 2
        )

        assertThat(updated.state).isEqualTo("PLANNING")
        assertThat(updated.version).isEqualTo(2)
    }

    @Test
    fun updateTaskStateRejectsStaleVersion() {
        val store = newStore()
        store.createTask(
            taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}"
        )

        store.updateTaskState(taskId = "task-1", expectedVersion = 1, newState = "PLANNING", newVersion = 2)

        assertThrows(T1SqliteStore.OptimisticLockException::class.java) {
            store.updateTaskState(taskId = "task-1", expectedVersion = 1, newState = "RUNNING", newVersion = 3)
        }
    }

    // ------------------------------------------------------------------
    // kai_plan
    // ------------------------------------------------------------------

    @Test
    fun createAndGetPlan() {
        val store = newStore()
        store.createTask(taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}")

        val plan = store.createPlan(
            taskId = "task-1", planRevision = 1, planJson = "{\"steps\":[]}",
            planHash = "phash", acceptedCriteriaJson = "[]", acceptedCriteriaHash = "chash",
            baseRevision = null, supersededRevision = null, authorIdentity = "user"
        )

        val fetched = store.getPlan("task-1", 1)
        assertThat(fetched).isNotNull()
        assertThat(fetched!!.planRevision).isEqualTo(1)
        assertThat(fetched.planJson).isEqualTo("{\"steps\":[]}")
    }

    @Test
    fun getPlanReturnsNullForMissingRevision() {
        val store = newStore()
        assertThat(store.getPlan("task-1", 99)).isNull()
    }

    // ------------------------------------------------------------------
    // kai_step
    // ------------------------------------------------------------------

    @Test
    fun createAndListSteps() {
        val store = newStore()
        store.createTask(taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}")
        store.createPlan(
            taskId = "task-1", planRevision = 1, planJson = "{}", planHash = "h",
            acceptedCriteriaJson = "[]", acceptedCriteriaHash = "h",
            baseRevision = null, supersededRevision = null, authorIdentity = "user"
        )

        store.createStep(
            taskId = "task-1", planRevision = 1, stepId = "step-1", orderIndex = 0,
            kind = "inspect", ownerRole = "coder", required = true,
            dependenciesJson = "[]", scopeJson = "[]", acceptanceCriteriaIdsJson = "[\"c1\"]",
            verifierRefsJson = "[\"v1\"]", workerMode = dev.kai.app.t1.WorkerMode.PROPOSAL_ONLY,
            riskTier = dev.kai.app.t1.RiskTier.R0_READ_ONLY
        )

        val steps = store.listStepsForTask("task-1", 1)
        assertThat(steps).hasSize(1)
        assertThat(steps[0].stepId).isEqualTo("step-1")
        assertThat(steps[0].orderIndex).isEqualTo(0)
    }

    // ------------------------------------------------------------------
    // kai_action optimistic locking
    // ------------------------------------------------------------------

    @Test
    fun createAndUpdateActionWithOptimisticLock() {
        val store = newStore()
        store.createTask(taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}")

        val action = store.createAction(
            operationId = "op-1", idempotencyKey = "idem-1", taskId = "task-1",
            planRevision = 1, stepId = "step-1", attemptId = "attempt-1",
            actionKind = "read", riskTier = dev.kai.app.t1.RiskTier.R0_READ_ONLY,
            canonicalRequestJson = "{}", requestHash = "rhash",
            adapterName = "test-adapter", adapterVersion = "1.0", adapterFingerprint = "fp"
        )

        assertThat(action.version).isEqualTo(1)
        assertThat(action.state).isEqualTo("INTENT_RECORDED")

        val updated = store.updateActionState(
            operationId = "op-1", expectedVersion = 1, newState = "SUCCEEDED", newVersion = 2
        )
        assertThat(updated.state).isEqualTo("SUCCEEDED")
        assertThat(updated.version).isEqualTo(2)

        // Stale version rejected
        assertThrows(T1SqliteStore.OptimisticLockException::class.java) {
            store.updateActionState(operationId = "op-1", expectedVersion = 1,
                newState = "FAILED", newVersion = 3)
        }
    }

    // ------------------------------------------------------------------
    // kai_budget_ledger
    // ------------------------------------------------------------------

    @Test
    fun createAndListBudgetEntries() {
        val store = newStore()
        store.createTask(taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}")

        store.createBudgetLedgerEntry(
            taskId = "task-1", dayUtc = "2026-12-16", unit = "TOOL_CALLS",
            reservedAmount = 10, consumedAmount = 0
        )

        val entries = store.listBudgetEntriesForTask("task-1")
        assertThat(entries).hasSize(1)
        assertThat(entries[0].unit).isEqualTo("TOOL_CALLS")
        assertThat(entries[0].reservedAmount).isEqualTo(10)
    }

    // ------------------------------------------------------------------
    // kai_evidence
    // ------------------------------------------------------------------

    @Test
    fun createAndListEvidence() {
        val store = newStore()
        store.createTask(taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}")

        store.createEvidence(
            taskId = "task-1", planRevision = 1, evidenceType = "DIFF",
            evidenceGrade = "STATIC", passed = true, sourceIdentity = "kai",
            contentHash = "chash"
        )

        val ev = store.listEvidenceForTask("task-1")
        assertThat(ev).hasSize(1)
        assertThat(ev[0].evidenceType).isEqualTo("DIFF")
        assertThat(ev[0].passed).isTrue()
    }

    // ------------------------------------------------------------------
    // startupRecovery
    // ------------------------------------------------------------------

    @Test
    fun startupRecoveryIncrementsVersionAndPausesTasks() {
        val db = FakeT1Db()
        val store = newStore(db)

        // Create a task in RUNNING state with version 3
        store.createTask(
            taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}"
        )
        // Manually advance to RUNNING with version 3 via direct row manipulation
        // First set it to RUNNING
        store.updateTaskState("task-1", expectedVersion = 1, newState = "RUNNING", newVersion = 2)
        store.updateTaskState("task-1", expectedVersion = 2, newState = "RUNNING", newVersion = 3)

        // Add an unresolved action
        store.createAction(
            operationId = "op-1", idempotencyKey = "idem-1", taskId = "task-1",
            planRevision = 1, stepId = "step-1", attemptId = "a1",
            actionKind = "read", riskTier = dev.kai.app.t1.RiskTier.R0_READ_ONLY,
            canonicalRequestJson = "{}", requestHash = "rh",
            adapterName = "ad", adapterVersion = "1.0", adapterFingerprint = "fp"
        )

        val recovered = store.startupRecovery()

        assertThat(recovered).containsExactly("task-1")

        val task = store.getTask("task-1")
        assertThat(task!!).isNotNull()
        assertThat(task.state).isEqualTo("PAUSED")
        assertThat(task.pauseReason).isEqualTo("app_restarted_with_unresolved_actions")
        // version should be 3 + 1 = 4 (incremented from current, never hardcoded to 1)
        assertThat(task.version).isEqualTo(4)
        assertThat(task.unresolvedActions).isEqualTo(1)
    }

    @Test
    fun startupRecoveryNoTasksToRecover() {
        val store = newStore()
        val recovered = store.startupRecovery()
        assertThat(recovered).isEmpty()
    }

    @Test
    fun startupRecoveryCompletedTaskNotRecovered() {
        val store = newStore()
        store.createTask(
            taskId = "task-1", originalRequestRef = "r", originalRequestHash = "h",
            acceptedContractVersion = 1, acceptedContractHash = "c", acceptedContractJson = "{}"
        )
        store.updateTaskState("task-1", expectedVersion = 1, newState = "COMPLETED_WITH_EVIDENCE", newVersion = 2)

        val recovered = store.startupRecovery()
        assertThat(recovered).isEmpty()

        val task = store.getTask("task-1")
        assertThat(task!!.state).isEqualTo("COMPLETED_WITH_EVIDENCE")
    }
}
