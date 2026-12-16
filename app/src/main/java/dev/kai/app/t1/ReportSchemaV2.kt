package dev.kai.app.t1

/**
 * ReportSchemaV2 JSON contract (Blueprint Appendix A).
 *
 * Every final user-facing task report is synthesized deterministically from persisted SQLite
 * records (kai_task, kai_plan, kai_step, kai_action, kai_evidence, kai_model_capability).
 *
 * ReportBuilder.build(...) is a pure function over in-memory record snapshots — no Android,
 * no serialization library, no network — so it is unit-testable on the JVM. The runtime passes
 * the actual SQLite rows to it and serializes the result to JSON.
 */

/** Terminal report outcomes (Appendix A). Non-terminal tasks use a runtime status view, never these. */
enum class ReportOutcome(val wire: String) {
    COMPLETED_WITH_EVIDENCE("completed_with_evidence"),
    PARTIALLY_COMPLETED("partially_completed"),
    NOT_COMPLETED("not_completed"),
    CANCELLED("cancelled")
}

enum class CriterionStatus(val wire: String) {
    PASSED("passed"),
    FAILED("failed"),
    UNVERIFIED("unverified")
}

/** Provenance of a verification entry: app-observed fact vs worker/claim output (§7.6, Appendix A #4). */
enum class VerificationSource {
    OBSERVED_FACT,    // Kai-app observed (readback, diff, system state).
    WORKER_CLAIM      // Worker/model-reported output (E0/E1 evidence, never ISOLATED/CI_RECEIPT).
}

/** Snapshot of a persisted kai_task row, supplied to the builder. */
data class ReportTaskInput(
    val taskId: String,
    val tier: String,
    val state: String,
    val originalGoal: String,
    val acceptedContractVersion: Int,
    val currentPlanRevision: Int,
    val unresolvedActions: Int
)

/** Snapshot of an accepted criterion + its verification status. */
data class ReportCriterionInput(
    val criterionId: String,
    val description: String,
    val required: Boolean,
    val status: CriterionStatus,
    val evidenceIds: List<String>
)

/** One worker attempt (from kai_action / kai_step). */
data class ReportWorkerAttempt(
    val attemptId: String,
    val stepId: String,
    val workerRole: String,
    val workerMode: String,
    val independentReviewer: Boolean,
    val outcome: String
)

/** One provider disclosure entry (from kai_model_capability). */
data class ReportProviderInput(
    val providerName: String,
    val modelId: String,
    val accessMethod: String,
    val billingState: String,
    val termsVerifiedAtMs: Long,
    val dataDestination: String,
    val dataClasses: List<String>
)

/** One verification entry (from kai_evidence). */
data class ReportVerificationInput(
    val evidenceId: String,
    val type: String,
    val grade: String,
    val passed: Boolean,
    val summary: String,
    val source: VerificationSource
)

/** One unresolved action entry (from kai_action). */
data class ReportUnresolvedActionInput(
    val operationId: String,
    val actionKind: String,
    val state: String
)

/** One external data disclosure. */
data class ReportDataDisclosureInput(
    val destination: String,
    val dataClasses: List<String>,
    val retentionSummary: String
)

/** The materialized Schema V2 report. */
data class ReportV2(
    val reportSchemaVersion: Int = 2,
    val taskId: String,
    val tier: String,
    val outcome: ReportOutcome,
    val originalGoal: String,
    val acceptedCriteria: List<ReportCriterion>,
    val planRevision: Int,
    val baseRevision: String?,
    val finalRevision: String?,
    val changedPaths: List<String>,
    val completedSteps: List<String>,
    val incompleteSteps: List<String>,
    val workerAttempts: List<ReportWorkerAttempt>,
    val providers: List<ReportProviderInput>,
    val verification: List<ReportVerification>,
    val unresolvedActions: List<ReportUnresolvedAction>,
    val securityLimitations: List<String>,
    val dataDisclosures: List<ReportDataDisclosure>,
    val resourceNotes: List<String>,
    val uncertainties: List<String>,
    val recoveryState: String,
    val generatedAt: String
) {
    data class ReportCriterion(
        val criterionId: String,
        val required: Boolean,
        val criterion: String,
        val status: CriterionStatus,
        val evidenceIds: List<String>
    )
    data class ReportVerification(
        val evidenceId: String,
        val type: String,
        val grade: String,
        val passed: Boolean,
        val summary: String,
        val source: VerificationSource
    )
    data class ReportUnresolvedAction(
        val operationId: String,
        val actionKind: String,
        val state: String,
        val note: String
    )
    data class ReportDataDisclosure(
        val destination: String,
        val dataClasses: List<String>,
        val retentionSummary: String
    )
}

/**
 * Builds a ReportV2 from persisted inputs, enforcing Appendix A invariants:
 *
 * 1. report_schema_version == 2.
 * 2. outcome must be one of the four terminal wire values.
 * 3. completed_with_evidence is PROHIBITED (fails closed) if any required criterion
 *    has status != PASSED, or if unresolvedActions is non-empty.
 * 4. App-observed facts are distinguished from worker claims; USER/STATIC output is never
 *    reported as "tests passed".
 * 5. cancelled lists every unresolved action and states cancellation != rollback.
 * 6. Every external provider is disclosed with destination and data classes.
 */
object ReportBuilder {

    private val CANCELLATION_NOTICE = "Cancellation does not imply rollback: no closure path deletes kai_action rows."

    /**
     * Builds the report for [task]. Throws [IllegalStateException] (fail closed) when the requested
     * [outcome] violates the completion gate — the caller must never emit a false completed report.
     */
    fun build(
        task: ReportTaskInput,
        outcome: ReportOutcome,
        criteria: List<ReportCriterionInput>,
        planRevision: Int,
        baseRevision: String?,
        finalRevision: String?,
        changedPaths: List<String>,
        completedSteps: List<String>,
        incompleteSteps: List<String>,
        workerAttempts: List<ReportWorkerAttempt>,
        providers: List<ReportProviderInput>,
        verification: List<ReportVerificationInput>,
        unresolvedActions: List<ReportUnresolvedActionInput>,
        securityLimitations: List<String> = emptyList(),
        dataDisclosures: List<ReportDataDisclosureInput> = emptyList(),
        resourceNotes: List<String> = emptyList(),
        uncertainties: List<String> = emptyList(),
        recoveryState: String = "none",
        generatedAt: String
    ): ReportV2 {
        // Invariant 1: schema version — always 2 by construction (default parameter).
        // Invariant 2: outcome must be one of the four terminal values (enforced by the enum type).

        // Invariant 3: completion gate — fail closed.
        val hasUnverifiedRequired = criteria.any { it.required && it.status != CriterionStatus.PASSED }
        if (outcome == ReportOutcome.COMPLETED_WITH_EVIDENCE) {
            if (hasUnverifiedRequired) {
                throw IllegalStateException(
                    "completed_with_evidence prohibited: one or more required acceptance criteria are not passed"
                )
            }
            if (task.unresolvedActions > 0 || unresolvedActions.isNotEmpty()) {
                throw IllegalStateException(
                    "completed_with_evidence prohibited: ${maxOf(task.unresolvedActions, unresolvedActions.size)} " +
                        "unresolved kai_action record(s) remain"
                )
            }
        }

        val statusById = criteria.associateBy { it.criterionId }

        // Invariant 4: distinguish observed facts from worker claims; never report USER/STATIC
        // output as verified "tests passed". Summaries stay factual and grade-accurate.
        val verificationEntries = verification.map { input ->
            val factualSummary = when {
                input.source == VerificationSource.WORKER_CLAIM ->
                    input.summary.ifBlank {
                        "Worker-reported ${input.grade} evidence; not app-verified"
                    }
                input.passed ->
                    input.summary.ifBlank { "App-observed ${input.grade} check passed (${input.type})" }
                else ->
                    input.summary.ifBlank { "App-observed ${input.grade} check did not pass (${input.type})" }
            }
            ReportV2.ReportVerification(
                evidenceId = input.evidenceId,
                type = input.type,
                grade = input.grade,
                passed = input.passed,
                summary = factualSummary,
                source = input.source
            )
        }

        // Invariant 5: cancelled lists every unresolved action + cancellation != rollback notice.
        val unresolvedEntries = unresolvedActions.map {
            ReportV2.ReportUnresolvedAction(
                operationId = it.operationId,
                actionKind = it.actionKind,
                state = it.state,
                note = if (outcome == ReportOutcome.CANCELLED) CANCELLATION_NOTICE else ""
            )
        }
        val securityNotes = if (outcome == ReportOutcome.CANCELLED) {
            securityLimitations + CANCELLATION_NOTICE
        } else securityLimitations

        // Invariant 6: provider disclosures are passed through verbatim (destination + data classes).
        val providerEntries = providers.map { p ->
            ReportProviderInput(
                providerName = p.providerName,
                modelId = p.modelId,
                accessMethod = p.accessMethod,
                billingState = p.billingState,
                termsVerifiedAtMs = p.termsVerifiedAtMs,
                dataDestination = p.dataDestination,
                dataClasses = p.dataClasses
            )
        }

        return ReportV2(
            taskId = task.taskId,
            tier = task.tier,
            outcome = outcome,
            originalGoal = task.originalGoal,
            acceptedCriteria = criteria.map { c ->
                ReportV2.ReportCriterion(
                    criterionId = c.criterionId,
                    required = c.required,
                    criterion = c.description,
                    status = c.status,
                    evidenceIds = c.evidenceIds
                )
            },
            planRevision = planRevision,
            baseRevision = baseRevision,
            finalRevision = finalRevision,
            changedPaths = changedPaths,
            completedSteps = completedSteps,
            incompleteSteps = incompleteSteps,
            workerAttempts = workerAttempts,
            providers = providerEntries,
            verification = verificationEntries,
            unresolvedActions = unresolvedEntries,
            securityLimitations = securityNotes,
            dataDisclosures = dataDisclosures.map { d ->
                ReportV2.ReportDataDisclosure(
                    destination = d.destination,
                    dataClasses = d.dataClasses,
                    retentionSummary = d.retentionSummary
                )
            },
            resourceNotes = resourceNotes,
            uncertainties = uncertainties,
            recoveryState = recoveryState,
            generatedAt = generatedAt
        )
    }
}
