package dev.kai.app.data

import android.content.ContentValues
import dev.kai.app.t1.BudgetEnvelope
import dev.kai.app.t1.DataClass
import dev.kai.app.t1.RiskTier
import dev.kai.app.t1.WorkerMode
import java.util.UUID

/**
 * Durable SQLite v2 T1 store (§2.6, §9.1–9.8).
 *
 * Wraps an injected [T1Db] (real: [KaiSqliteT1Db] over [KaiSqliteOpenHelper]; tests: [FakeT1Db])
 * and provides transactional DAO methods for `kai_task`, `kai_plan`, `kai_step`, `kai_action`,
 * `kai_budget_ledger` and `kai_evidence`. Every mutating operation appends an audit event via
 * `appendAuditEventInTx` inside the same short SQLite transaction, and optimistic `version`
 * checks reject conflicting updates with [OptimisticLockException].
 *
 * Clean-room: pure Kotlin/Android SQLite, zero code copied from the GPL-3.0 bridge.
 */
class T1SqliteStore(private val db: T1Db) {

    /** Thrown when an optimistic `version` check fails on a concurrent update. */
    class OptimisticLockException(message: String) : Exception(message)

    // ------------------------------------------------------------------
    // Transaction helper
    // ------------------------------------------------------------------

    private fun <R> writeTx(block: () -> R): R = db.inTransaction(block)

    // ------------------------------------------------------------------
    // kai_task
    // ------------------------------------------------------------------

    data class TaskRow(
        val taskId: String,
        val tier: String,
        val state: String,
        val pauseReason: String?,
        val originalRequestRef: String,
        val originalRequestHash: String,
        val acceptedContractVersion: Int,
        val acceptedContractHash: String,
        val acceptedContractJson: String,
        val currentPlanRevision: Int,
        val replanCount: Int,
        val unresolvedActions: Int,
        val continuationOf: String?,
        val version: Int,
        val createdAtMs: Long,
        val updatedAtMs: Long,
        val closedAtMs: Long?
    )

    fun createTask(
        taskId: String,
        tier: String = "T1",
        originalRequestRef: String,
        originalRequestHash: String,
        acceptedContractVersion: Int,
        acceptedContractHash: String,
        acceptedContractJson: String,
        continuationOf: String? = null
    ): TaskRow = writeTx {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("task_id", taskId)
            put("tier", tier)
            put("state", "DRAFT")
            putNull("pause_reason")
            put("original_request_ref", originalRequestRef)
            put("original_request_hash", originalRequestHash)
            put("accepted_contract_version", acceptedContractVersion)
            put("accepted_contract_hash", acceptedContractHash)
            put("accepted_contract_json", acceptedContractJson)
            put("current_plan_revision", 0)
            put("replan_count", 0)
            put("unresolved_actions", 0)
            put("continuation_of", continuationOf)
            put("version", 1)
            put("created_at_ms", now)
            put("updated_at_ms", now)
            putNull("closed_at_ms")
        }
        db.insert("kai_task", values)
        db.appendAuditEventInTx("task_created", "{\"task_id\":\"$taskId\",\"tier\":\"$tier\"}")
        TaskRow(
            taskId = taskId, tier = tier, state = "DRAFT", pauseReason = null,
            originalRequestRef = originalRequestRef, originalRequestHash = originalRequestHash,
            acceptedContractVersion = acceptedContractVersion, acceptedContractHash = acceptedContractHash,
            acceptedContractJson = acceptedContractJson, currentPlanRevision = 0,
            replanCount = 0, unresolvedActions = 0, continuationOf = continuationOf,
            version = 1, createdAtMs = now, updatedAtMs = now, closedAtMs = null
        )
    }

    /** List all tasks ordered by updated_at_ms descending. */
    fun listTasks(): List<TaskRow> {
        val rows = db.queryForList(
            "SELECT task_id, tier, state, pause_reason, original_request_ref, original_request_hash, " +
                "accepted_contract_version, accepted_contract_hash, accepted_contract_json, " +
                "current_plan_revision, replan_count, unresolved_actions, continuation_of, " +
                "version, created_at_ms, updated_at_ms, closed_at_ms FROM kai_task ORDER BY updated_at_ms DESC",
            emptyArray()
        )
        return rows.map { mapTask(it) }
    }

    fun getTask(taskId: String): TaskRow? {
        val rows = db.queryForList(
            "SELECT task_id, tier, state, pause_reason, original_request_ref, original_request_hash, " +
                "accepted_contract_version, accepted_contract_hash, accepted_contract_json, " +
                "current_plan_revision, replan_count, unresolved_actions, continuation_of, " +
                "version, created_at_ms, updated_at_ms, closed_at_ms FROM kai_task WHERE task_id = ?",
            arrayOf(taskId)
        )
        return if (rows.isEmpty()) null else mapTask(rows[0])
    }

    /** Optimistic update of a task's state + version. Rejects with [OptimisticLockException] on conflict. */
    fun updateTaskState(
        taskId: String,
        expectedVersion: Int,
        newState: String,
        newVersion: Int,
        pauseReason: String? = null,
        unresolvedActions: Int? = null,
        closedAtMs: Long? = null
    ): TaskRow = writeTx {
        val values = ContentValues().apply {
            put("state", newState)
            put("version", newVersion)
            put("updated_at_ms", System.currentTimeMillis())
            put("pause_reason", pauseReason)
            if (unresolvedActions != null) put("unresolved_actions", unresolvedActions)
            if (closedAtMs != null) put("closed_at_ms", closedAtMs)
        }
        val affected = db.update("kai_task", values, "task_id = ? AND version = ?",
            arrayOf(taskId, expectedVersion.toString()))
        if (affected == 0) {
            throw OptimisticLockException(
                "task $taskId version conflict: expected $expectedVersion (concurrent update)"
            )
        }
        db.appendAuditEventInTx("task_state_changed",
            "{\"task_id\":\"$taskId\",\"state\":\"$newState\",\"version\":$newVersion}")
        getTask(taskId)!!
    }

    /** Recompute and persist the unresolved_actions count for a task (keeps kai_action honest). */
    fun refreshUnresolvedActions(taskId: String): Int = writeTx {
        val count = db.queryForList(
            "SELECT COUNT(*) AS cnt FROM kai_action WHERE task_id = ? AND state NOT IN (" +
                "'SUCCEEDED','FAILED','RECONCILED_SUCCEEDED','RECONCILED_FAILED','CANCELLED_BEFORE_DISPATCH')",
            arrayOf(taskId)
        ).firstOrNull()?.get("cnt")?.toString()?.toInt() ?: 0
        db.update("kai_task", ContentValues().apply { put("unresolved_actions", count) },
            "task_id = ?", arrayOf(taskId))
        count
    }

    // ------------------------------------------------------------------
    // kai_plan
    // ------------------------------------------------------------------

    data class PlanRow(
        val planId: String,
        val taskId: String,
        val planRevision: Int,
        val schemaVersion: Int,
        val planJson: String,
        val planHash: String,
        val acceptedCriteriaJson: String,
        val acceptedCriteriaHash: String,
        val baseRevision: String?,
        val supersededRevision: Int?,
        val authorIdentity: String,
        val committedAtMs: Long
    )

    fun createPlan(
        taskId: String,
        planRevision: Int,
        planJson: String,
        planHash: String,
        acceptedCriteriaJson: String,
        acceptedCriteriaHash: String,
        baseRevision: String?,
        supersededRevision: Int?,
        authorIdentity: String
    ): PlanRow = writeTx {
        val now = System.currentTimeMillis()
        val planId = "plan-${UUID.randomUUID()}"
        val values = ContentValues().apply {
            put("plan_id", planId)
            put("task_id", taskId)
            put("plan_revision", planRevision)
            put("schema_version", 2)
            put("plan_json", planJson)
            put("plan_hash", planHash)
            put("accepted_criteria_json", acceptedCriteriaJson)
            put("accepted_criteria_hash", acceptedCriteriaHash)
            put("base_revision", baseRevision)
            put("superseded_revision", supersededRevision)
            put("author_identity", authorIdentity)
            put("committed_at_ms", now)
        }
        db.insert("kai_plan", values)
        db.appendAuditEventInTx("plan_committed",
            "{\"task_id\":\"$taskId\",\"plan_revision\":$planRevision,\"plan_id\":\"$planId\"}")
        PlanRow(planId, taskId, planRevision, 2, planJson, planHash, acceptedCriteriaJson,
            acceptedCriteriaHash, baseRevision, supersededRevision, authorIdentity, now)
    }

    /** Read a plan for a task at a given revision. */
    fun getPlan(taskId: String, planRevision: Int): PlanRow? {
        val rows = db.queryForList(
            "SELECT plan_id, task_id, plan_revision, schema_version, plan_json, plan_hash, " +
                "accepted_criteria_json, accepted_criteria_hash, base_revision, superseded_revision, " +
                "author_identity, committed_at_ms FROM kai_plan WHERE task_id = ? AND plan_revision = ?",
            arrayOf(taskId, planRevision.toString())
        )
        return if (rows.isEmpty()) null else mapPlan(rows[0])
    }

    // ------------------------------------------------------------------
    // kai_step
    // ------------------------------------------------------------------

    data class StepRow(
        val stepId: String,
        val taskId: String,
        val planRevision: Int,
        val orderIndex: Int,
        val kind: String,
        val ownerRole: String,
        val required: Boolean,
        val dependenciesJson: String,
        val scopeJson: String,
        val acceptanceCriteriaIdsJson: String,
        val verifierRefsJson: String,
        val workerMode: String,
        val riskTier: String,
        val state: String,
        val retryCount: Int,
        val approvalExpiries: Int,
        val lastFailureSignature: String?,
        val version: Int,
        val updatedAtMs: Long
    )

    fun createStep(
        taskId: String,
        planRevision: Int,
        stepId: String,
        orderIndex: Int,
        kind: String,
        ownerRole: String,
        required: Boolean,
        dependenciesJson: String,
        scopeJson: String,
        acceptanceCriteriaIdsJson: String,
        verifierRefsJson: String,
        workerMode: WorkerMode,
        riskTier: RiskTier,
        initialState: String = "PENDING"
    ): StepRow = writeTx {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("step_id", stepId)
            put("task_id", taskId)
            put("plan_revision", planRevision)
            put("order_index", orderIndex)
            put("kind", kind)
            put("owner_role", ownerRole)
            put("required", if (required) 1 else 0)
            put("dependencies_json", dependenciesJson)
            put("scope_json", scopeJson)
            put("acceptance_criteria_ids_json", acceptanceCriteriaIdsJson)
            put("verifier_refs_json", verifierRefsJson)
            put("worker_mode", workerMode.name)
            put("risk_tier", riskTier.name)
            put("state", initialState)
            put("retry_count", 0)
            put("approval_expiries", 0)
            putNull("last_failure_signature")
            put("version", 1)
            put("updated_at_ms", now)
        }
        db.insert("kai_step", values)
        db.appendAuditEventInTx("step_created",
            "{\"task_id\":\"$taskId\",\"step_id\":\"$stepId\",\"plan_revision\":$planRevision}")
        StepRow(stepId, taskId, planRevision, orderIndex, kind, ownerRole, required,
            dependenciesJson, scopeJson, acceptanceCriteriaIdsJson, verifierRefsJson,
            workerMode.name, riskTier.name, initialState, 0, 0, null, 1, now)
    }

    /** List steps for a task at a given plan revision, ordered by order_index. */
    fun listStepsForTask(taskId: String, planRevision: Int): List<StepRow> {
        val rows = db.queryForList(
            "SELECT step_id, task_id, plan_revision, order_index, kind, owner_role, required, " +
                "dependencies_json, scope_json, acceptance_criteria_ids_json, verifier_refs_json, " +
                "worker_mode, risk_tier, state, retry_count, approval_expiries, last_failure_signature, " +
                "version, updated_at_ms FROM kai_step WHERE task_id = ? AND plan_revision = ? ORDER BY order_index",
            arrayOf(taskId, planRevision.toString())
        )
        return rows.map { mapStep(it) }
    }

    // ------------------------------------------------------------------
    // kai_action
    // ------------------------------------------------------------------

    data class ActionRow(
        val operationId: String,
        val idempotencyKey: String,
        val taskId: String,
        val planRevision: Int,
        val stepId: String,
        val attemptId: String,
        val actionKind: String,
        val riskTier: String,
        val canonicalRequestJson: String,
        val requestHash: String,
        val adapterName: String,
        val adapterVersion: String,
        val adapterFingerprint: String,
        val approvalTokenHash: String?,
        val state: String,
        val attemptCount: Int,
        val resultRef: String?,
        val errorDetail: String?,
        val version: Int,
        val createdAtMs: Long,
        val dispatchedAtMs: Long?,
        val updatedAtMs: Long
    )

    fun createAction(
        operationId: String,
        idempotencyKey: String,
        taskId: String,
        planRevision: Int,
        stepId: String,
        attemptId: String,
        actionKind: String,
        riskTier: RiskTier,
        canonicalRequestJson: String,
        requestHash: String,
        adapterName: String,
        adapterVersion: String,
        adapterFingerprint: String,
        approvalTokenHash: String? = null,
        initialState: String = "INTENT_RECORDED"
    ): ActionRow = writeTx {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("operation_id", operationId)
            put("idempotency_key", idempotencyKey)
            put("task_id", taskId)
            put("plan_revision", planRevision)
            put("step_id", stepId)
            put("attempt_id", attemptId)
            put("action_kind", actionKind)
            put("risk_tier", riskTier.name)
            put("canonical_request_json", canonicalRequestJson)
            put("request_hash", requestHash)
            put("adapter_name", adapterName)
            put("adapter_version", adapterVersion)
            put("adapter_fingerprint", adapterFingerprint)
            put("approval_token_hash", approvalTokenHash)
            put("state", initialState)
            put("attempt_count", 0)
            putNull("result_ref")
            putNull("error_detail")
            put("version", 1)
            put("created_at_ms", now)
            putNull("dispatched_at_ms")
            put("updated_at_ms", now)
        }
        db.insert("kai_action", values)
        // Record the unresolved action against the task.
        db.execSQL("UPDATE kai_task SET unresolved_actions = unresolved_actions + 1, updated_at_ms = ? WHERE task_id = ?",
            arrayOf(now.toString(), taskId))
        db.appendAuditEventInTx("action_intent_recorded",
            "{\"operation_id\":\"$operationId\",\"task_id\":\"$taskId\",\"step_id\":\"$stepId\",\"state\":\"$initialState\"}")
        ActionRow(operationId, idempotencyKey, taskId, planRevision, stepId, attemptId,
            actionKind, riskTier.name, canonicalRequestJson, requestHash, adapterName,
            adapterVersion, adapterFingerprint, approvalTokenHash, initialState, 0,
            null, null, 1, now, null, now)
    }

    fun updateActionState(
        operationId: String,
        expectedVersion: Int,
        newState: String,
        newVersion: Int,
        resultRef: String? = null,
        errorDetail: String? = null,
        dispatchedAtMs: Long? = null
    ): ActionRow = writeTx {
        val values = ContentValues().apply {
            put("state", newState)
            put("version", newVersion)
            put("updated_at_ms", System.currentTimeMillis())
            put("result_ref", resultRef)
            put("error_detail", errorDetail)
            if (dispatchedAtMs != null) put("dispatched_at_ms", dispatchedAtMs)
        }
        val affected = db.update("kai_action", values, "operation_id = ? AND version = ?",
            arrayOf(operationId, expectedVersion.toString()))
        if (affected == 0) {
            throw OptimisticLockException(
                "action $operationId version conflict: expected $expectedVersion (concurrent update)"
            )
        }
        // Keep task unresolved_actions honest when an action reaches a terminal state.
        val isTerminal = newState in listOf("SUCCEEDED", "FAILED", "RECONCILED_SUCCEEDED",
            "RECONCILED_FAILED", "CANCELLED_BEFORE_DISPATCH")
        if (isTerminal) {
            val taskId = db.queryForList(
                "SELECT task_id FROM kai_action WHERE operation_id = ?", arrayOf(operationId)
            ).firstOrNull()?.get("task_id")?.toString()
            if (taskId != null) {
                refreshUnresolvedActionsLocked(taskId)
            }
        }
        db.appendAuditEventInTx("action_state_changed",
            "{\"operation_id\":\"$operationId\",\"state\":\"$newState\",\"version\":$newVersion}")
        getAction(operationId)!!
    }

    fun getAction(operationId: String): ActionRow? {
        val rows = db.queryForList(
            "SELECT operation_id, idempotency_key, task_id, plan_revision, step_id, attempt_id, " +
                "action_kind, risk_tier, canonical_request_json, request_hash, adapter_name, " +
                "adapter_version, adapter_fingerprint, approval_token_hash, state, attempt_count, " +
                "result_ref, error_detail, version, created_at_ms, dispatched_at_ms, updated_at_ms " +
                "FROM kai_action WHERE operation_id = ?", arrayOf(operationId)
        )
        return if (rows.isEmpty()) null else mapAction(rows[0])
    }

    /** List all actions recorded for a task, ordered by creation time ascending. */
    fun listActionsForTask(taskId: String): List<ActionRow> {
        val rows = db.queryForList(
            "SELECT operation_id, idempotency_key, task_id, plan_revision, step_id, attempt_id, " +
                "action_kind, risk_tier, canonical_request_json, request_hash, adapter_name, " +
                "adapter_version, adapter_fingerprint, approval_token_hash, state, attempt_count, " +
                "result_ref, error_detail, version, created_at_ms, dispatched_at_ms, updated_at_ms " +
                "FROM kai_action WHERE task_id = ? ORDER BY created_at_ms ASC", arrayOf(taskId)
        )
        return rows.map { mapAction(it) }
    }

    // ------------------------------------------------------------------
    // kai_budget_ledger
    // ------------------------------------------------------------------

    data class BudgetLedgerRow(
        val entryId: String,
        val taskId: String,
        val stepId: String?,
        val agentId: String?,
        val modelId: String?,
        val providerName: String?,
        val dayUtc: String,
        val unit: String,
        val reservedAmount: Long,
        val consumedAmount: Long,
        val usageSource: String,
        val ledgerState: String,
        val operationId: String?,
        val createdAtMs: Long,
        val updatedAtMs: Long
    )

    fun createBudgetLedgerEntry(
        taskId: String,
        dayUtc: String,
        unit: String,
        reservedAmount: Long = 0,
        consumedAmount: Long = 0,
        usageSource: String = "LOCALLY_ESTIMATED",
        ledgerState: String = "RESERVED",
        stepId: String? = null,
        agentId: String? = null,
        modelId: String? = null,
        providerName: String? = null,
        operationId: String? = null
    ): BudgetLedgerRow = writeTx {
        val now = System.currentTimeMillis()
        val entryId = "ledger-${UUID.randomUUID()}"
        val values = ContentValues().apply {
            put("entry_id", entryId)
            put("task_id", taskId)
            put("step_id", stepId)
            put("agent_id", agentId)
            put("model_id", modelId)
            put("provider_name", providerName)
            put("day_utc", dayUtc)
            put("unit", unit)
            put("reserved_amount", reservedAmount)
            put("consumed_amount", consumedAmount)
            put("usage_source", usageSource)
            put("ledger_state", ledgerState)
            put("operation_id", operationId)
            put("created_at_ms", now)
            put("updated_at_ms", now)
        }
        db.insert("kai_budget_ledger", values)
        db.appendAuditEventInTx("budget_ledger_entry",
            "{\"task_id\":\"$taskId\",\"unit\":\"$unit\",\"entry_id\":\"$entryId\"}")
        BudgetLedgerRow(entryId, taskId, stepId, agentId, modelId, providerName, dayUtc,
            unit, reservedAmount, consumedAmount, usageSource, ledgerState, operationId, now, now)
    }

    /** List budget ledger entries for a task. */
    fun listBudgetEntriesForTask(taskId: String): List<BudgetLedgerRow> {
        val rows = db.queryForList(
            "SELECT entry_id, task_id, step_id, agent_id, model_id, provider_name, day_utc, unit, " +
                "reserved_amount, consumed_amount, usage_source, ledger_state, operation_id, " +
                "created_at_ms, updated_at_ms FROM kai_budget_ledger WHERE task_id = ? ORDER BY created_at_ms",
            arrayOf(taskId)
        )
        return rows.map { mapBudgetLedger(it) }
    }

    // ------------------------------------------------------------------
    // kai_evidence
    // ------------------------------------------------------------------

    data class EvidenceRow(
        val evidenceId: String,
        val taskId: String,
        val planRevision: Int,
        val stepId: String?,
        val criterionId: String?,
        val evidenceType: String,
        val evidenceGrade: String,
        val passed: Boolean,
        val sourceIdentity: String,
        val sourceRevision: String?,
        val checkId: String?,
        val checkVersion: String?,
        val checkDefinitionHash: String?,
        val operationId: String?,
        val contentHash: String,
        val boundedMetadataJson: String,
        val retentionPolicy: String,
        val createdAtMs: Long
    )

    fun createEvidence(
        taskId: String,
        planRevision: Int,
        evidenceType: String,
        evidenceGrade: String,
        passed: Boolean,
        sourceIdentity: String,
        contentHash: String,
        boundedMetadataJson: String = "{}",
        retentionPolicy: String = "session",
        stepId: String? = null,
        criterionId: String? = null,
        sourceRevision: String? = null,
        checkId: String? = null,
        checkVersion: String? = null,
        checkDefinitionHash: String? = null,
        operationId: String? = null
    ): EvidenceRow = writeTx {
        val now = System.currentTimeMillis()
        val evidenceId = "ev-${UUID.randomUUID()}"
        val values = ContentValues().apply {
            put("evidence_id", evidenceId)
            put("task_id", taskId)
            put("plan_revision", planRevision)
            put("step_id", stepId)
            put("criterion_id", criterionId)
            put("evidence_type", evidenceType)
            put("evidence_grade", evidenceGrade)
            put("passed", if (passed) 1 else 0)
            put("source_identity", sourceIdentity)
            put("source_revision", sourceRevision)
            put("check_id", checkId)
            put("check_version", checkVersion)
            put("check_definition_hash", checkDefinitionHash)
            put("operation_id", operationId)
            put("content_hash", contentHash)
            put("bounded_metadata_json", boundedMetadataJson)
            put("retention_policy", retentionPolicy)
            put("created_at_ms", now)
        }
        db.insert("kai_evidence", values)
        db.appendAuditEventInTx("evidence_recorded",
            "{\"task_id\":\"$taskId\",\"evidence_id\":\"$evidenceId\",\"type\":\"$evidenceType\",\"grade\":\"$evidenceGrade\"}")
        EvidenceRow(evidenceId, taskId, planRevision, stepId, criterionId, evidenceType,
            evidenceGrade, passed, sourceIdentity, sourceRevision, checkId, checkVersion,
            checkDefinitionHash, operationId, contentHash, boundedMetadataJson, retentionPolicy, now)
    }

    /** List evidence for a task. */
    fun listEvidenceForTask(taskId: String): List<EvidenceRow> {
        val rows = db.queryForList(
            "SELECT evidence_id, task_id, plan_revision, step_id, criterion_id, evidence_type, " +
                "evidence_grade, passed, source_identity, source_revision, check_id, check_version, " +
                "check_definition_hash, operation_id, content_hash, bounded_metadata_json, " +
                "retention_policy, created_at_ms FROM kai_evidence WHERE task_id = ? ORDER BY created_at_ms",
            arrayOf(taskId)
        )
        return rows.map { mapEvidence(it) }
    }

    // ------------------------------------------------------------------
    // Startup recovery (§2.5)
    // ------------------------------------------------------------------

    /**
     * Startup recovery: reconcile any task left in `PLANNING`/`RUNNING`/`VERIFYING` with
     * unresolved actions into `PAUSED` (`pause_reason = "app_restarted_with_unresolved_actions"`)
     * and keep `kai_action` honest.
     *
     * Returns the list of taskIds that were recovered.
     */
    fun startupRecovery(): List<String> = writeTx {
        val recovered = mutableListOf<String>()
        val rows = db.queryForList(
            "SELECT task_id, unresolved_actions, version FROM kai_task WHERE state IN " +
                "('PLANNING','RUNNING','VERIFYING')", emptyArray()
        )
        for (row in rows) {
            val taskId = row["task_id"]?.toString() ?: continue
            val currentVersion = (row["version"]?.toString()?.toIntOrNull() ?: 0)
            val unresolvedCount = refreshUnresolvedActionsLocked(taskId)
            val now = System.currentTimeMillis()
            val affected = db.update("kai_task",
                ContentValues().apply {
                    put("state", "PAUSED")
                    put("pause_reason", "app_restarted_with_unresolved_actions")
                    put("updated_at_ms", now)
                    put("version", currentVersion + 1)
                    put("unresolved_actions", unresolvedCount)
                },
                "task_id = ? AND version = ?", arrayOf(taskId, currentVersion.toString()))
            if (affected > 0) {
                db.appendAuditEventInTx("task_recovered_on_startup",
                    "{\"task_id\":\"$taskId\",\"state\":\"PAUSED\",\"pause_reason\":\"app_restarted_with_unresolved_actions\"}")
                recovered += taskId
            }
        }
        recovered
    }

    // ------------------------------------------------------------------
    // Internal helpers
    // ------------------------------------------------------------------

    private fun refreshUnresolvedActionsLocked(taskId: String): Int {
        val count = db.queryForList(
            "SELECT COUNT(*) AS cnt FROM kai_action WHERE task_id = ? AND state NOT IN (" +
                "'SUCCEEDED','FAILED','RECONCILED_SUCCEEDED','RECONCILED_FAILED','CANCELLED_BEFORE_DISPATCH')",
            arrayOf(taskId)
        ).firstOrNull()?.get("cnt")?.toString()?.toInt() ?: 0
        db.update("kai_task", ContentValues().apply { put("unresolved_actions", count) },
            "task_id = ?", arrayOf(taskId))
        return count
    }

    private fun mapTask(row: Map<String, Any?>): TaskRow =
        TaskRow(
            taskId = asString(row["task_id"]), tier = asString(row["tier"]), state = asString(row["state"]),
            pauseReason = asNullableString(row["pause_reason"]),
            originalRequestRef = asString(row["original_request_ref"]), originalRequestHash = asString(row["original_request_hash"]),
            acceptedContractVersion = asInt(row["accepted_contract_version"]), acceptedContractHash = asString(row["accepted_contract_hash"]),
            acceptedContractJson = asString(row["accepted_contract_json"]),
            currentPlanRevision = asInt(row["current_plan_revision"]), replanCount = asInt(row["replan_count"]),
            unresolvedActions = asInt(row["unresolved_actions"]),
            continuationOf = asNullableString(row["continuation_of"]),
            version = asInt(row["version"]), createdAtMs = asLong(row["created_at_ms"]), updatedAtMs = asLong(row["updated_at_ms"]),
            closedAtMs = asNullableLong(row["closed_at_ms"])
        )

    private fun mapPlan(row: Map<String, Any?>): PlanRow =
        PlanRow(
            planId = asString(row["plan_id"]), taskId = asString(row["task_id"]),
            planRevision = asInt(row["plan_revision"]), schemaVersion = asInt(row["schema_version"]),
            planJson = asString(row["plan_json"]), planHash = asString(row["plan_hash"]),
            acceptedCriteriaJson = asString(row["accepted_criteria_json"]),
            acceptedCriteriaHash = asString(row["accepted_criteria_hash"]),
            baseRevision = asNullableString(row["base_revision"]),
            supersededRevision = asNullableInt(row["superseded_revision"]),
            authorIdentity = asString(row["author_identity"]), committedAtMs = asLong(row["committed_at_ms"])
        )

    private fun mapStep(row: Map<String, Any?>): StepRow =
        StepRow(
            stepId = asString(row["step_id"]), taskId = asString(row["task_id"]),
            planRevision = asInt(row["plan_revision"]), orderIndex = asInt(row["order_index"]),
            kind = asString(row["kind"]), ownerRole = asString(row["owner_role"]),
            required = asInt(row["required"]) == 1,
            dependenciesJson = asString(row["dependencies_json"]), scopeJson = asString(row["scope_json"]),
            acceptanceCriteriaIdsJson = asString(row["acceptance_criteria_ids_json"]),
            verifierRefsJson = asString(row["verifier_refs_json"]),
            workerMode = asString(row["worker_mode"]), riskTier = asString(row["risk_tier"]),
            state = asString(row["state"]), retryCount = asInt(row["retry_count"]),
            approvalExpiries = asInt(row["approval_expiries"]),
            lastFailureSignature = asNullableString(row["last_failure_signature"]),
            version = asInt(row["version"]), updatedAtMs = asLong(row["updated_at_ms"])
        )

    private fun mapAction(row: Map<String, Any?>): ActionRow =
        ActionRow(
            operationId = asString(row["operation_id"]), idempotencyKey = asString(row["idempotency_key"]),
            taskId = asString(row["task_id"]), planRevision = asInt(row["plan_revision"]),
            stepId = asString(row["step_id"]), attemptId = asString(row["attempt_id"]),
            actionKind = asString(row["action_kind"]), riskTier = asString(row["risk_tier"]),
            canonicalRequestJson = asString(row["canonical_request_json"]),
            requestHash = asString(row["request_hash"]), adapterName = asString(row["adapter_name"]),
            adapterVersion = asString(row["adapter_version"]),
            adapterFingerprint = asString(row["adapter_fingerprint"]),
            approvalTokenHash = asNullableString(row["approval_token_hash"]),
            state = asString(row["state"]), attemptCount = asInt(row["attempt_count"]),
            resultRef = asNullableString(row["result_ref"]), errorDetail = asNullableString(row["error_detail"]),
            version = asInt(row["version"]), createdAtMs = asLong(row["created_at_ms"]),
            dispatchedAtMs = asNullableLong(row["dispatched_at_ms"]), updatedAtMs = asLong(row["updated_at_ms"])
        )

    private fun mapBudgetLedger(row: Map<String, Any?>): BudgetLedgerRow =
        BudgetLedgerRow(
            entryId = asString(row["entry_id"]), taskId = asString(row["task_id"]),
            stepId = asNullableString(row["step_id"]), agentId = asNullableString(row["agent_id"]),
            modelId = asNullableString(row["model_id"]), providerName = asNullableString(row["provider_name"]),
            dayUtc = asString(row["day_utc"]), unit = asString(row["unit"]),
            reservedAmount = asLong(row["reserved_amount"]), consumedAmount = asLong(row["consumed_amount"]),
            usageSource = asString(row["usage_source"]), ledgerState = asString(row["ledger_state"]),
            operationId = asNullableString(row["operation_id"]),
            createdAtMs = asLong(row["created_at_ms"]), updatedAtMs = asLong(row["updated_at_ms"])
        )

    private fun mapEvidence(row: Map<String, Any?>): EvidenceRow =
        EvidenceRow(
            evidenceId = asString(row["evidence_id"]), taskId = asString(row["task_id"]),
            planRevision = asInt(row["plan_revision"]), stepId = asNullableString(row["step_id"]),
            criterionId = asNullableString(row["criterion_id"]),
            evidenceType = asString(row["evidence_type"]), evidenceGrade = asString(row["evidence_grade"]),
            passed = asInt(row["passed"]) == 1, sourceIdentity = asString(row["source_identity"]),
            sourceRevision = asNullableString(row["source_revision"]),
            checkId = asNullableString(row["check_id"]), checkVersion = asNullableString(row["check_version"]),
            checkDefinitionHash = asNullableString(row["check_definition_hash"]),
            operationId = asNullableString(row["operation_id"]),
            contentHash = asString(row["content_hash"]),
            boundedMetadataJson = asString(row["bounded_metadata_json"]),
            retentionPolicy = asString(row["retention_policy"]), createdAtMs = asLong(row["created_at_ms"])
        )

    private fun asString(v: Any?): String = v?.toString() ?: ""
    private fun asNullableString(v: Any?): String? = v?.toString()
    private fun asInt(v: Any?): Int = v?.toString()?.toIntOrNull() ?: 0
    private fun asNullableInt(v: Any?): Int? = v?.toString()?.toIntOrNull()
    private fun asLong(v: Any?): Long = v?.toString()?.toLongOrNull() ?: 0L
    private fun asNullableLong(v: Any?): Long? = v?.toString()?.toLongOrNull()
}
