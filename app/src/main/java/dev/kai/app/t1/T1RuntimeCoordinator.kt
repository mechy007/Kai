package dev.kai.app.t1

import dev.kai.app.data.T1SqliteStore
import dev.kai.app.data.T1SqliteStore.TaskRow
import dev.kai.app.runtime.EvidenceGrade
import org.json.JSONArray
import org.json.JSONObject

/**
 * G2/T1 runtime coordinator (§2.2–2.7).
 *
 * Bridges voice/text prompts -> [IntentFrame] / [AcceptedTaskContract] -> [PlanValidator] ->
 * SQLite persistence via [T1SqliteStore] -> [ReportSchemaV2]. All steps are deterministic and
 * unit-testable on the JVM.
 *
 * Clean-room: pure Kotlin + org.json, zero code copied from the GPL-3.0 bridge.
 */
class T1RuntimeCoordinator(
    private val store: T1SqliteStore,
    private val validator: PlanValidator = PlanValidator
) {

    /** Outcome of submitting a task through the coordinator. */
    data class SubmitResult(
        val taskId: String,
        val planRevision: Int,
        val report: ReportV2
    )

    /**
     * Submits a user prompt (voice transcript or text) through the full G2/T1 pipeline:
     *
     * 1. Build an [IntentFrame] from the prompt.
     * 2. Build an [AcceptedTaskContract] from the frame.
     * 3. Build a single-step [PlanDraft] and validate with [PlanValidator].
     * 4. Persist task + plan + step + budget ledger entry to SQLite.
     * 5. Build and return a [ReportV2].
     *
     * G2/T1 operates at E0/E1 only: the single step is a PROPOSAL_ONLY / R0 read-only
     * proposal step; no actions are dispatched.
     */
    fun submitPrompt(
        prompt: String,
        taskId: String = "task-${java.util.UUID.randomUUID()}",
        authorIdentity: String = "user"
    ): SubmitResult {
        // 1. Intent frame from the prompt (§6.1).
        val intentFrame = buildIntentFrame(prompt, taskId)

        // 2. Accepted task contract (§6.2).
        val contract = buildContract(intentFrame, authorIdentity)

        // 3. Plan draft: one proposal step covering each required criterion.
        val draft = buildPlanDraft(contract, authorIdentity)

        // 4. Validate before commit/dispatch (§6.3–6.4).
        val validation = validator.validate(contract, draft,
            PlanValidationContext(
                registeredCapabilities = setOf("fs.read", "code.edit", "diff.inspect"),
                distributionProfile = DistributionProfile.DEVELOPMENT_ONLY,
                replanCount = 0,
                isReleaseProfile = false
            ))
        if (validation !is PlanValidationResult.Valid) {
            val violations = (validation as PlanValidationResult.Invalid).violations
            throw IllegalStateException("Plan validation failed: ${violations.joinToString("; ") { it.message }}")
        }

        // 5. Persist to SQLite (task in DRAFT -> PLANNING, plan, step, budget ledger).
        store.createTask(
            taskId = taskId,
            tier = "T1",
            originalRequestRef = intentFrame.originalRequestRef,
            originalRequestHash = intentFrame.originalRequestHash,
            acceptedContractVersion = contract.contractVersion,
            acceptedContractHash = contract.contractHash,
            acceptedContractJson = contractToJson(contract),
            continuationOf = null
        )
        val plan = store.createPlan(
            taskId = taskId,
            planRevision = draft.planRevision,
            planJson = planDraftToJson(draft),
            planHash = sha256Hex(draft.toString()),
            acceptedCriteriaJson = criteriaToJson(contract.criteria),
            acceptedCriteriaHash = sha256Hex(
                contract.criteria.joinToString(",") { it.criterionId }),
            baseRevision = contract.baseRevision,
            supersededRevision = null,
            authorIdentity = authorIdentity
        )
        for (step in draft.steps) {
            store.createStep(
                taskId = taskId,
                planRevision = draft.planRevision,
                stepId = step.stepId,
                orderIndex = step.orderIndex,
                kind = step.kind,
                ownerRole = step.ownerRole,
                required = step.required,
                dependenciesJson = step.dependsOnStepIds.toJsonArray().toString(),
                scopeJson = step.targetScope.toJsonArray().toString(),
                acceptanceCriteriaIdsJson = step.criterionIds.toJsonArray().toString(),
                verifierRefsJson = step.verifierIds.toJsonArray().toString(),
                workerMode = step.requestedWorkerMode,
                riskTier = step.requestedRisk,
                initialState = "PENDING"
            )
        }
        // Reserve a static-analysis budget entry (E0).
        store.createBudgetLedgerEntry(
            taskId = taskId,
            dayUtc = java.time.Instant.ofEpochMilli(System.currentTimeMillis())
                .toString().substring(0, 10),
            unit = "TOOL_CALLS",
            reservedAmount = draft.totalReservedBudget.maxToolCalls.toLong(),
            usageSource = "LOCALLY_ESTIMATED",
            ledgerState = "RESERVED"
        )

        // Move task DRAFT -> PLANNING (contract + budget reserved).
        store.updateTaskState(taskId, expectedVersion = 1, newState = "PLANNING", newVersion = 2)

        // 6. Build ReportSchemaV2 from persisted records.
        val report = buildReport(taskId, plan.planRevision)

        return SubmitResult(taskId = taskId, planRevision = plan.planRevision, report = report)
    }

    // ------------------------------------------------------------------
    // Pipeline step 1: IntentFrame from a prompt
    // ------------------------------------------------------------------

    private fun buildIntentFrame(prompt: String, taskId: String): IntentFrame {
        val nowMs = System.currentTimeMillis()
        return IntentFrame(
            intentId = "intent-${java.util.UUID.randomUUID()}",
            originalRequestRef = "req-$taskId",
            originalRequestHash = dev.kai.app.t1.sha256Hex(prompt),
            userGoal = prompt,
            requiredOutcomes = listOf("Proposal produced for review"),
            optionalOutcomes = emptyList(),
            constraintsAndExclusions = listOf("No workspace mutations; E0/E1 only"),
            workspaceScope = listOf("app/src"),
            knownInputs = mapOf("prompt" to prompt),
            missingRequiredInfo = emptyList(),
            proposedRisk = RiskTier.R0_READ_ONLY,
            dataClasses = setOf(DataClass.PROJECT),
            requestedMode = InteractionMode.PROPOSAL,
            budgetCeiling = BudgetEnvelope(
                maxTokens = 50_000, maxWallTimeMs = 600_000, maxToolCalls = 10,
                maxWorkers = 1, maxOutputBytes = 500_000
            ),
            expectedEvidenceGrade = EvidenceGrade.STATIC
        )
    }

    // ------------------------------------------------------------------
    // Pipeline step 2: AcceptedTaskContract from an IntentFrame
    // ------------------------------------------------------------------

    private fun buildContract(frame: IntentFrame, authorIdentity: String): AcceptedTaskContract {
        val criteria = frame.requiredOutcomes.mapIndexed { index, outcome ->
            AcceptanceCriterion(
                criterionId = "crit-$index",
                description = outcome,
                required = true,
                requiredEvidenceGrade = EvidenceGrade.STATIC,
                verificationMethod = "diff"
            )
        }
        return AcceptedTaskContract(
            taskId = frame.intentId,
            contractVersion = 1,
            contractHash = dev.kai.app.t1.sha256Hex(frame.userGoal),
            originalRequestRef = frame.originalRequestRef,
            originalRequestHash = frame.originalRequestHash,
            goal = frame.userGoal,
            criteria = criteria,
            knownInputs = frame.knownInputs,
            allowedPaths = frame.workspaceScope,
            forbiddenPaths = emptyList(),
            baseRevision = null,
            allowedWorkerModes = setOf(WorkerMode.PROPOSAL_ONLY),
            allowedRoles = setOf("coder", "reviewer"),
            dataRestrictions = frame.dataClasses,
            riskProfile = RiskTier.R0_READ_ONLY,
            budgetLimits = frame.budgetCeiling,
            stopCancelCleanupPolicy = "stop-dispatch-then-cancel"
        )
    }

    // ------------------------------------------------------------------
    // Pipeline step 3: PlanDraft from a contract
    // ------------------------------------------------------------------

    private fun buildPlanDraft(contract: AcceptedTaskContract, authorIdentity: String): PlanDraft {
        val steps = contract.criteria.mapIndexed { index, criterion ->
            PlanStepDraft(
                stepId = "step-${index + 1}",
                orderIndex = index,
                kind = "static_inspect",
                ownerRole = "coder",
                required = criterion.required,
                dependsOnStepIds = if (index == 0) emptyList() else listOf("step-$index"),
                toolCapability = "fs.read",
                targetScope = contract.allowedPaths,
                requiredInputs = emptyList(),
                outputArtifact = "inspection-${index + 1}.md",
                criterionIds = listOf(criterion.criterionId),
                verifierIds = listOf("verifier-1"),
                estimatedBudget = BudgetEnvelope(
                    maxTokens = 5_000, maxWallTimeMs = 120_000, maxToolCalls = 2,
                    maxWorkers = 1, maxOutputBytes = 100_000
                ),
                requestedRisk = RiskTier.R0_READ_ONLY,
                requestedWorkerMode = WorkerMode.PROPOSAL_ONLY,
                failureRecoveryPath = "revert inspection"
            )
        }
        val total = steps.fold(BudgetEnvelope(0, 0, 0, 0, maxOutputBytes = 0)) { acc, s ->
            BudgetEnvelope(
                maxTokens = acc.maxTokens + s.estimatedBudget.maxTokens,
                maxWallTimeMs = acc.maxWallTimeMs + s.estimatedBudget.maxWallTimeMs,
                maxToolCalls = acc.maxToolCalls + s.estimatedBudget.maxToolCalls,
                maxWorkers = acc.maxWorkers + s.estimatedBudget.maxWorkers,
                maxOutputBytes = acc.maxOutputBytes + s.estimatedBudget.maxOutputBytes
            )
        }
        return PlanDraft(
            draftId = "draft-${java.util.UUID.randomUUID()}",
            taskId = contract.taskId,
            planRevision = 1,
            schemaVersion = 2,
            baseRevision = contract.baseRevision,
            supersededRevision = null,
            authorIdentity = authorIdentity,
            steps = steps,
            totalReservedBudget = total
        )
    }

    // ------------------------------------------------------------------
    // Task lifecycle controls & ReportSchemaV2 synthesis
    // ------------------------------------------------------------------

    /** Transitions an active task (`PLANNING`/`RUNNING`/`VERIFYING`) to `PAUSED` via [T1TaskStateMachine]. */
    fun pauseTask(taskId: String, reason: String = "paused_by_user"): TaskRow? {
        val task = store.getTask(taskId) ?: return null
        val fromState = KaiTaskState.valueOf(task.state)
        val transition = T1TaskStateMachine.transition(
            from = fromState,
            to = KaiTaskState.PAUSED,
            ctx = TaskTransitionContext(
                unresolvedActions = task.unresolvedActions,
                currentVersion = task.version,
                expectedVersion = task.version
            )
        )
        return when (transition) {
            is TaskTransitionResult.Accepted -> store.updateTaskState(
                taskId = taskId,
                expectedVersion = task.version,
                newState = transition.newState.name,
                newVersion = transition.newVersion,
                pauseReason = reason
            )
            is TaskTransitionResult.Rejected -> null
        }
    }

    /**
     * Cancels a task via [T1TaskStateMachine]. Retains all `kai_action` rows (`CANCELLED`
     * means stopped from Kai's side, not rolled back).
     */
    fun cancelTask(taskId: String): TaskRow? {
        var task = store.getTask(taskId) ?: return null
        var fromState = KaiTaskState.valueOf(task.state)
        val actions = store.listActionsForTask(taskId)

        if (fromState in setOf(KaiTaskState.PLANNING, KaiTaskState.RUNNING, KaiTaskState.VERIFYING)) {
            val req = T1TaskStateMachine.transition(
                from = fromState,
                to = KaiTaskState.CANCEL_REQUESTED,
                ctx = TaskTransitionContext(
                    actionsDispatched = actions.size,
                    unresolvedActions = task.unresolvedActions,
                    currentVersion = task.version,
                    expectedVersion = task.version
                )
            )
            if (req !is TaskTransitionResult.Accepted) return null
            task = store.updateTaskState(
                taskId = taskId,
                expectedVersion = task.version,
                newState = req.newState.name,
                newVersion = req.newVersion
            )
            fromState = KaiTaskState.CANCEL_REQUESTED
        }

        val close = T1TaskStateMachine.transition(
            from = fromState,
            to = KaiTaskState.CANCELLED,
            ctx = TaskTransitionContext(
                actionsDispatched = actions.size,
                unresolvedActions = task.unresolvedActions,
                userExplicitClose = true,
                currentVersion = task.version,
                expectedVersion = task.version
            )
        )
        return when (close) {
            is TaskTransitionResult.Accepted -> store.updateTaskState(
                taskId = taskId,
                expectedVersion = task.version,
                newState = close.newState.name,
                newVersion = close.newVersion,
                closedAtMs = System.currentTimeMillis()
            )
            is TaskTransitionResult.Rejected -> null
        }
    }

    /** Builds a [ReportV2] snapshot from persisted SQLite rows for [taskId]. */
    fun buildReportForTask(taskId: String): ReportV2? {
        val task = store.getTask(taskId) ?: return null
        return buildReport(taskId, maxOf(1, task.currentPlanRevision))
    }

    /** Formats a [ReportV2] into a concise human-readable summary for the Tasks & Bridge UI. */
    fun formatReportSummary(report: ReportV2): String = buildString {
        appendLine("ReportSchemaV${report.reportSchemaVersion} · outcome=${report.outcome.wire}")
        appendLine("task=${report.taskId} · planRev=${report.planRevision} · recovery=${report.recoveryState}")
        appendLine("criteria=${report.acceptedCriteria.size} · completedSteps=${report.completedSteps.size} · incompleteSteps=${report.incompleteSteps.size}")
        appendLine("unresolvedActions=${report.unresolvedActions.size}")
        if (report.securityLimitations.isNotEmpty()) {
            appendLine("security: ${report.securityLimitations.joinToString("; ")}")
        }
        if (report.uncertainties.isNotEmpty()) {
            append("uncertainties: ${report.uncertainties.joinToString("; ")}")
        }
    }

    // ------------------------------------------------------------------
    // Pipeline step 6: ReportSchemaV2 from persisted records
    // ------------------------------------------------------------------

    private fun buildReport(taskId: String, planRevision: Int): ReportV2 {
        val task = store.getTask(taskId) ?: error("Task $taskId not persisted")
        val criteriaInputs = buildCriterionInputs(task)
        val actions = store.listActionsForTask(taskId)
        val resolvedActionStates = setOf(
            "SUCCEEDED", "FAILED", "RECONCILED_SUCCEEDED", "RECONCILED_FAILED", "CANCELLED_BEFORE_DISPATCH"
        )
        val unresolvedInputs = actions
            .filter { it.state !in resolvedActionStates }
            .map { ReportUnresolvedActionInput(it.operationId, it.actionKind, it.state) }
        val steps = store.listStepsForTask(taskId, planRevision)
        val completedSteps = steps.filter { it.state == "SUCCEEDED" }.map { it.stepId }
        val incompleteSteps = steps.filter { it.state != "SUCCEEDED" }.map { it.stepId }
        val outcome = when (task.state) {
            "CANCELLED", "CANCEL_REQUESTED" -> ReportOutcome.CANCELLED
            "NOT_COMPLETED" -> ReportOutcome.NOT_COMPLETED
            else -> ReportOutcome.PARTIALLY_COMPLETED
        }
        return ReportBuilder.build(
            task = dev.kai.app.t1.ReportTaskInput(
                taskId = task.taskId,
                tier = task.tier,
                state = task.state,
                originalGoal = task.originalRequestRef,
                acceptedContractVersion = task.acceptedContractVersion,
                currentPlanRevision = task.currentPlanRevision,
                unresolvedActions = task.unresolvedActions
            ),
            outcome = outcome,
            criteria = criteriaInputs,
            planRevision = planRevision,
            baseRevision = null,
            finalRevision = null,
            changedPaths = emptyList(),
            completedSteps = completedSteps,
            incompleteSteps = incompleteSteps,
            workerAttempts = emptyList(),
            providers = emptyList(),
            verification = emptyList(),
            unresolvedActions = unresolvedInputs,
            securityLimitations = listOf("G2/T1 E0/E1 only: no isolated/CI_RECEIPT evidence possible"),
            dataDisclosures = listOf(
                dev.kai.app.t1.ReportDataDisclosureInput("127.0.0.1:1234", listOf("PROJECT"), "Local session only")
            ),
            resourceNotes = listOf("Budget reserved at plan revision ${task.currentPlanRevision}"),
            uncertainties = listOf("Tests not executed (E1 user-run only)"),
            recoveryState = task.pauseReason ?: "none",
            generatedAt = java.time.Instant.ofEpochMilli(System.currentTimeMillis()).toString()
        )
    }

    private fun buildCriterionInputs(task: dev.kai.app.data.T1SqliteStore.TaskRow): List<dev.kai.app.t1.ReportCriterionInput> {
        // Criteria are stored inside accepted_contract_json; parse them back out.
        return try {
            val json = org.json.JSONObject(task.acceptedContractJson)
            val criteria = json.optJSONArray("criteria")
            if (criteria == null) emptyList()
            else (0 until criteria.length()).map { i ->
                val c = criteria.getJSONObject(i)
                dev.kai.app.t1.ReportCriterionInput(
                    criterionId = c.optString("criterionId", ""),
                    description = c.optString("description", ""),
                    required = c.optBoolean("required", false),
                    status = dev.kai.app.t1.CriterionStatus.UNVERIFIED,
                    evidenceIds = emptyList()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ------------------------------------------------------------------
    // JSON serialization helpers for persistence
    // ------------------------------------------------------------------

    private fun contractToJson(contract: AcceptedTaskContract): String {
        val json = JSONObject().apply {
            put("taskId", contract.taskId)
            put("contractVersion", contract.contractVersion)
            put("contractHash", contract.contractHash)
            put("originalRequestRef", contract.originalRequestRef)
            put("originalRequestHash", contract.originalRequestHash)
            put("goal", contract.goal)
            put("criteria", criteriaToJsonArray(contract.criteria))
            put("knownInputs", mapToJson(contract.knownInputs))
            put("allowedPaths", contract.allowedPaths.toJsonArray())
            put("forbiddenPaths", contract.forbiddenPaths.toJsonArray())
            contract.baseRevision?.let { put("baseRevision", it) }
            put("allowedWorkerModes", contract.allowedWorkerModes.joinToString(",") { it.name })
            put("allowedRoles", contract.allowedRoles.toJsonArray())
            put("dataRestrictions", contract.dataRestrictions.joinToString(",") { it.name })
            put("riskProfile", contract.riskProfile.name)
            put("budgetLimits", budgetToJson(contract.budgetLimits))
            put("stopCancelCleanupPolicy", contract.stopCancelCleanupPolicy)
        }
        return json.toString()
    }

    private fun criteriaToJson(criteria: List<AcceptanceCriterion>): String =
        criteriaToJsonArray(criteria).toString()

    private fun criteriaToJsonArray(criteria: List<AcceptanceCriterion>): JSONArray =
        JSONArray(criteria.map { c ->
            JSONObject().apply {
                put("criterionId", c.criterionId)
                put("description", c.description)
                put("required", c.required)
                put("requiredEvidenceGrade", c.requiredEvidenceGrade.name)
                put("verificationMethod", c.verificationMethod)
            }
        })

    private fun planDraftToJson(draft: PlanDraft): String {
        val json = JSONObject().apply {
            put("draftId", draft.draftId)
            put("taskId", draft.taskId)
            put("planRevision", draft.planRevision)
            put("schemaVersion", draft.schemaVersion)
            put("baseRevision", draft.baseRevision)
            put("supersededRevision", draft.supersededRevision)
            put("authorIdentity", draft.authorIdentity)
            put("steps", JSONArray(draft.steps.map { step ->
                JSONObject().apply {
                    put("stepId", step.stepId)
                    put("orderIndex", step.orderIndex)
                    put("kind", step.kind)
                    put("ownerRole", step.ownerRole)
                    put("required", step.required)
                    put("dependsOnStepIds", step.dependsOnStepIds.toJsonArray())
                    put("toolCapability", step.toolCapability)
                    put("targetScope", step.targetScope.toJsonArray())
                    put("requiredInputs", step.requiredInputs.toJsonArray())
                    put("outputArtifact", step.outputArtifact)
                    put("criterionIds", step.criterionIds.toJsonArray())
                    put("verifierIds", step.verifierIds.toJsonArray())
                    put("estimatedBudget", budgetToJson(step.estimatedBudget))
                    put("requestedRisk", step.requestedRisk.name)
                    put("requestedWorkerMode", step.requestedWorkerMode.name)
                    put("failureRecoveryPath", step.failureRecoveryPath)
                }
            }))
            put("totalReservedBudget", budgetToJson(draft.totalReservedBudget))
        }
        return json.toString()
    }

    private fun budgetToJson(b: BudgetEnvelope): JSONObject =
        JSONObject().apply {
            put("maxTokens", b.maxTokens)
            put("maxWallTimeMs", b.maxWallTimeMs)
            put("maxToolCalls", b.maxToolCalls)
            put("maxWorkers", b.maxWorkers)
            put("maxRetriesPerStep", b.maxRetriesPerStep)
            put("maxReplansPerTask", b.maxReplansPerTask)
            put("maxOutputBytes", b.maxOutputBytes)
        }

    private fun mapToJson(m: Map<String, String>): JSONObject =
        JSONObject(m)

    private fun Iterable<String>.toJsonArray(): JSONArray = JSONArray(this.toList())
}
