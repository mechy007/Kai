package dev.kai.app.t1

import com.google.common.truth.Truth.assertThat
import dev.kai.app.data.FakeT1Db
import dev.kai.app.data.T1SqliteStore
import org.junit.Test

class T1RuntimeCoordinatorTest {

    @Test
    fun submitPromptPersistsTaskPlanStepBudgetAndReturnsReport() {
        val db = FakeT1Db()
        val store = T1SqliteStore(db)
        val coordinator = T1RuntimeCoordinator(store)

        val result = coordinator.submitPrompt(prompt = "Add a new feature", taskId = "task-1")

        // Task persisted
        val task = store.getTask("task-1")
        assertThat(task).isNotNull()
        assertThat(task!!.state).isEqualTo("PLANNING")
        assertThat(task.version).isEqualTo(2) // DRAFT(1) -> PLANNING(2)
        assertThat(task.unresolvedActions).isEqualTo(0)
        assertThat(task.originalRequestRef).isEqualTo("req-task-1")

        // Plan persisted
        val plan = store.getPlan("task-1", 1)
        assertThat(plan).isNotNull()
        assertThat(plan!!.planRevision).isEqualTo(1)

        // Step persisted
        val steps = store.listStepsForTask("task-1", 1)
        assertThat(steps).hasSize(1)
        assertThat(steps[0].stepId).isEqualTo("step-1")
        assertThat(steps[0].state).isEqualTo("PENDING")
        assertThat(steps[0].kind).isEqualTo("static_inspect")

        // Budget ledger entry persisted
        val budget = store.listBudgetEntriesForTask("task-1")
        assertThat(budget).hasSize(1)
        assertThat(budget[0].unit).isEqualTo("TOOL_CALLS")
        assertThat(budget[0].reservedAmount).isEqualTo(2L)

        // Report returned
        assertThat(result.taskId).isEqualTo("task-1")
        assertThat(result.planRevision).isEqualTo(1)
        assertThat(result.report.reportSchemaVersion).isEqualTo(2)
        assertThat(result.report.originalGoal).isEqualTo("req-task-1")
        assertThat(result.report.acceptedCriteria).hasSize(1)
        assertThat(result.report.acceptedCriteria[0].criterionId).isEqualTo("crit-0")
    }

    @Test
    fun submitPromptWithCustomTaskId() {
        val db = FakeT1Db()
        val store = T1SqliteStore(db)
        val coordinator = T1RuntimeCoordinator(store)

        val result = coordinator.submitPrompt(prompt = "Hello", taskId = "custom-task-42")

        assertThat(result.taskId).isEqualTo("custom-task-42")
        assertThat(store.getTask("custom-task-42")).isNotNull()
    }

    @Test
    fun pauseAndCancelTaskViaStateMachineAndBuildReport() {
        val db = FakeT1Db()
        val store = T1SqliteStore(db)
        val coordinator = T1RuntimeCoordinator(store)

        coordinator.submitPrompt(prompt = "Inspect build", taskId = "task-lifecycle")

        val paused = coordinator.pauseTask("task-lifecycle", reason = "user_requested")
        assertThat(paused).isNotNull()
        assertThat(paused!!.state).isEqualTo("PAUSED")
        assertThat(paused.pauseReason).isEqualTo("user_requested")
        assertThat(paused.version).isEqualTo(3)

        val cancelled = coordinator.cancelTask("task-lifecycle")
        assertThat(cancelled).isNotNull()
        assertThat(cancelled!!.state).isEqualTo("CANCELLED")
        assertThat(cancelled.version).isEqualTo(4)

        val report = coordinator.buildReportForTask("task-lifecycle")
        assertThat(report).isNotNull()
        assertThat(report!!.outcome).isEqualTo(ReportOutcome.CANCELLED)
        val summary = coordinator.formatReportSummary(report)
        assertThat(summary).contains("ReportSchemaV2")
        assertThat(summary).contains("outcome=cancelled")
    }
}
