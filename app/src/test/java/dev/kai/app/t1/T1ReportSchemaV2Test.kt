package dev.kai.app.t1

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.fail
import org.junit.Test

class T1ReportSchemaV2Test {

    private val task = ReportTaskInput(
        taskId = "task-1", tier = "T1", state = "COMPLETED_WITH_EVIDENCE",
        originalGoal = "Add a feature", acceptedContractVersion = 1,
        currentPlanRevision = 1, unresolvedActions = 0
    )

    private val passingCriteria = listOf(
        ReportCriterionInput("crit-1", "Build passes", required = true,
            status = CriterionStatus.PASSED, evidenceIds = listOf("ev-1")),
        ReportCriterionInput("crit-2", "Tests pass", required = true,
            status = CriterionStatus.PASSED, evidenceIds = listOf("ev-2"))
    )

    private val unverifiedCriteria = listOf(
        ReportCriterionInput("crit-1", "Build passes", required = true,
            status = CriterionStatus.PASSED, evidenceIds = listOf("ev-1")),
        ReportCriterionInput("crit-2", "Tests pass", required = true,
            status = CriterionStatus.UNVERIFIED, evidenceIds = emptyList())
    )

    private fun build(
        outcome: ReportOutcome = ReportOutcome.COMPLETED_WITH_EVIDENCE,
        criteria: List<ReportCriterionInput> = passingCriteria,
        unresolved: List<ReportUnresolvedActionInput> = emptyList(),
        taskUnresolved: Int = 0
    ): ReportV2 {
        val t = task.copy(unresolvedActions = taskUnresolved)
        return ReportBuilder.build(
            task = t, outcome = outcome, criteria = criteria,
            planRevision = 1, baseRevision = "abc123", finalRevision = "def456",
            changedPaths = listOf("app/src/main/Foo.kt"),
            completedSteps = listOf("step-1"), incompleteSteps = emptyList(),
            workerAttempts = listOf(
                ReportWorkerAttempt("att-1", "step-1", "coder", "PROPOSAL_ONLY", true, "SUCCEEDED")
            ),
            providers = listOf(
                ReportProviderInput("On-Device LiteRT-LM", "gemma-4b", "LOCAL_INFERENCE",
                    "ZERO_ADDITIONAL_COST", 1_765_890_000_000L, "On-device only",
                    listOf("PROJECT"))
            ),
            verification = listOf(
                ReportVerificationInput("ev-1", "DIFF", "STATIC", true,
                    "Proposed patch diff checked", VerificationSource.OBSERVED_FACT),
                ReportVerificationInput("ev-2", "COMMAND", "USER", true,
                    "", VerificationSource.WORKER_CLAIM)
            ),
            unresolvedActions = unresolved,
            dataDisclosures = listOf(
                ReportDataDisclosureInput("127.0.0.1:1234", listOf("PROJECT"), "Local session only")
            ),
            generatedAt = "2026-12-16T18:30:00Z"
        )
    }

    @Test
    fun schemaVersionIsTwo() {
        val report = build()
        assertThat(report.reportSchemaVersion).isEqualTo(2)
    }

    @Test
    fun completedWithEvidenceBuildsWhenAllRequiredPassAndNoUnresolved() {
        val report = build(ReportOutcome.COMPLETED_WITH_EVIDENCE)
        assertThat(report.outcome).isEqualTo(ReportOutcome.COMPLETED_WITH_EVIDENCE)
        assertThat(report.acceptedCriteria).containsExactly(
            ReportV2.ReportCriterion("crit-1", true, "Build passes", CriterionStatus.PASSED, listOf("ev-1")),
            ReportV2.ReportCriterion("crit-2", true, "Tests pass", CriterionStatus.PASSED, listOf("ev-2"))
        )
    }

    @Test
    fun completedWithEvidenceFailsClosedWhenRequiredCriterionUnverified() {
        try {
            build(ReportOutcome.COMPLETED_WITH_EVIDENCE, criteria = unverifiedCriteria)
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertThat(e.message).contains("required acceptance criteria are not passed")
        }
    }

    @Test
    fun completedWithEvidenceFailsClosedWhenUnresolvedActionsRemain() {
        try {
            build(ReportOutcome.COMPLETED_WITH_EVIDENCE, taskUnresolved = 1)
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertThat(e.message).contains("unresolved kai_action record(s) remain")
        }
        try {
            build(ReportOutcome.COMPLETED_WITH_EVIDENCE,
                unresolved = listOf(ReportUnresolvedActionInput("op-1", "edit", "UNKNOWN")))
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertThat(e.message).contains("unresolved kai_action record(s) remain")
        }
    }

    @Test
    fun partiallyCompletedAcceptsUnverifiedCriteria() {
        val report = build(ReportOutcome.PARTIALLY_COMPLETED, criteria = unverifiedCriteria)
        assertThat(report.outcome).isEqualTo(ReportOutcome.PARTIALLY_COMPLETED)
        assertThat(report.acceptedCriteria.map { it.status })
            .containsExactly(CriterionStatus.PASSED, CriterionStatus.UNVERIFIED)
    }

    @Test
    fun notCompletedAndCancelledAcceptAnyCriteria() {
        val notCompleted = build(ReportOutcome.NOT_COMPLETED, criteria = unverifiedCriteria)
        assertThat(notCompleted.outcome).isEqualTo(ReportOutcome.NOT_COMPLETED)

        val cancelled = build(ReportOutcome.CANCELLED, criteria = unverifiedCriteria)
        assertThat(cancelled.outcome).isEqualTo(ReportOutcome.CANCELLED)
    }

    @Test
    fun cancelledListsUnresolvedActionsAndCancellationNotice() {
        val unresolved = listOf(
            ReportUnresolvedActionInput("op-1", "edit", "UNKNOWN"),
            ReportUnresolvedActionInput("op-2", "delete", "RECONCILED_FAILED")
        )
        val report = build(ReportOutcome.CANCELLED, unresolved = unresolved, taskUnresolved = 2)
        assertThat(report.unresolvedActions).containsExactly(
            ReportV2.ReportUnresolvedAction("op-1", "edit", "UNKNOWN",
                "Cancellation does not imply rollback: no closure path deletes kai_action rows."),
            ReportV2.ReportUnresolvedAction("op-2", "delete", "RECONCILED_FAILED",
                "Cancellation does not imply rollback: no closure path deletes kai_action rows.")
        )
        assertThat(report.securityLimitations.any { it.contains("does not imply rollback") }).isTrue()
    }

    @Test
    fun workerClaimsAreDistinguishedFromObservedFacts() {
        val report = build()
        val userClaim = report.verification.first { it.evidenceId == "ev-2" }
        assertThat(userClaim.source).isEqualTo(VerificationSource.WORKER_CLAIM)
        assertThat(userClaim.summary).contains("Worker-reported")
        assertThat(userClaim.passed).isTrue()

        val observed = report.verification.first { it.evidenceId == "ev-1" }
        assertThat(observed.source).isEqualTo(VerificationSource.OBSERVED_FACT)
    }

    @Test
    fun providersAreDisclosedWithDestinationAndDataClasses() {
        val report = build()
        assertThat(report.providers).containsExactly(
            ReportProviderInput("On-Device LiteRT-LM", "gemma-4b", "LOCAL_INFERENCE",
                "ZERO_ADDITIONAL_COST", 1_765_890_000_000L, "On-device only",
                listOf("PROJECT"))
        )
        assertThat(report.dataDisclosures).containsExactly(
            ReportV2.ReportDataDisclosure("127.0.0.1:1234", listOf("PROJECT"), "Local session only")
        )
    }

    @Test
    fun nonTerminalStatesUseRuntimeViewNotFinalOutcomes() {
        // The four ReportOutcome values are the only terminal outcomes enforced by the enum type.
        assertThat(ReportOutcome.values().map { it.wire }).containsExactly(
            "completed_with_evidence", "partially_completed", "not_completed", "cancelled"
        )
        assertThat(CriterionStatus.values().map { it.wire }).containsExactly(
            "passed", "failed", "unverified"
        )
    }
}
