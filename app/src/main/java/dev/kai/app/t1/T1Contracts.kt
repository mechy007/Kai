package dev.kai.app.t1

import dev.kai.app.runtime.EvidenceGrade

/**
 * G2/T1 Proposer runtime contracts (Blueprint §6.1–6.4).
 *
 * These are pure Kotlin value types: no Android framework types, no serialization library,
 * no network code. They describe the IntentFrame, the AcceptedTaskContract, plan drafts and
 * revisions, and the budget envelope that the [PlanValidator] and state machines operate on.
 */

/** How the user asked Kai to engage with the request. */
enum class InteractionMode {
    ANSWER,        // Direct answer, no plan.
    RESEARCH,      // Gather information, propose findings.
    PROPOSAL,      // Propose a plan; workers act at most in PROPOSAL_ONLY / qualified M0 (G2/T1).
    EXECUTION      // Execute actions (gated by approvals & risk tier).
}

/** Trusted risk classification — never trust model-suggested risk (§7.4). */
enum class RiskTier {
    R0_READ_ONLY,
    R1_REVERSIBLE_LOCAL,
    R2_CONSEQUENTIAL_EXEC,
    R3_EXTERNAL_IRREVERSIBLE
}

/** Data classes carried by a task step (§7.3 five dimensions). */
enum class DataClass {
    PUBLIC,
    PROJECT,
    PRIVATE,
    SECRET,
    AUDIO,
    DEVICE_CONTROL,
    FINANCIAL
}

/** Execution level available in G2/T1 (§8.1, §20.1): E0 static inspection and E1 user-run only. */
enum class ExecutionLevel {
    E0_NO_EXECUTION,
    E1_USER_RUN,
    E2_ISOLATED_RUNNER,
    CI_RECEIPT
}

/** Worker execution mode (§7.5 G2: M0 / proposal_only only in G2/T1). */
enum class WorkerMode { PROPOSAL_ONLY, M0, M1, M2 }

/** Android access dimension of the five independent permission dimensions (§7.3). */
enum class AndroidAccess { STANDARD, ACCESSIBILITY, ADB_SHIZUKU, ROOT, UNKNOWN }

/** Distribution profile gates R3 in release builds (§7.4, §7.8). */
enum class DistributionProfile { PLAY_CANDIDATE, PRIVATE_SIDELOAD, DEVELOPMENT_ONLY }

/**
 * Resource ceiling for a task or step (§6.1, §9.8 defaults: max 2 retries/step, max 2 replans/task).
 */
data class BudgetEnvelope(
    val maxTokens: Long,
    val maxWallTimeMs: Long,
    val maxToolCalls: Int,
    val maxWorkers: Int,
    val maxRetriesPerStep: Int = 2,
    val maxReplansPerTask: Int = 2,
    val maxOutputBytes: Long
)

/**
 * The user's intent as captured by the proposer (§6.1).
 * `proposedRisk` is a proposal ONLY — trusted policy classifies the actual action.
 */
data class IntentFrame(
    val intentId: String,
    val originalRequestRef: String,
    val originalRequestHash: String,
    val userGoal: String,
    val requiredOutcomes: List<String>,
    val optionalOutcomes: List<String>,
    val constraintsAndExclusions: List<String>,
    val workspaceScope: List<String>,
    val knownInputs: Map<String, String>,
    val missingRequiredInfo: List<String>,
    val proposedRisk: RiskTier,
    val dataClasses: Set<DataClass>,
    val requestedMode: InteractionMode,
    val budgetCeiling: BudgetEnvelope,
    val expectedEvidenceGrade: EvidenceGrade
)

/**
 * A single acceptance criterion. Criterion IDs are stable across replans (§6.2).
 * Required criteria must not be weakened or dropped without an explicit user-approved revision.
 */
data class AcceptanceCriterion(
    val criterionId: String,
    val description: String,
    val required: Boolean,
    val requiredEvidenceGrade: EvidenceGrade,
    val verificationMethod: String
)

/**
 * The contract accepted for a task. `criteria` is immutable within a revision (§6.2).
 */
data class AcceptedTaskContract(
    val taskId: String,
    val contractVersion: Int,
    val contractHash: String,
    val originalRequestRef: String,
    val originalRequestHash: String,
    val goal: String,
    val criteria: List<AcceptanceCriterion>,
    val knownInputs: Map<String, String> = emptyMap(), // Inputs recorded as known by the contract (§6.3 rule 3)
    val allowedPaths: List<String>,
    val forbiddenPaths: List<String>,
    val baseRevision: String?,
    val allowedWorkerModes: Set<WorkerMode>,
    val allowedRoles: Set<String>,
    val dataRestrictions: Set<DataClass>,
    val riskProfile: RiskTier,
    val budgetLimits: BudgetEnvelope,
    val stopCancelCleanupPolicy: String
)

/**
 * A single step in a plan draft. New or modified steps MUST receive new stepId values (§6.4).
 */
data class PlanStepDraft(
    val stepId: String,
    val orderIndex: Int,
    val kind: String,
    val ownerRole: String,
    val required: Boolean,
    val dependsOnStepIds: List<String>,
    val toolCapability: String,
    val targetScope: List<String>,
    val requiredInputs: List<String>,
    val outputArtifact: String?,
    val criterionIds: List<String>,
    val verifierIds: List<String>,
    val estimatedBudget: BudgetEnvelope,
    val requestedRisk: RiskTier,
    val requestedWorkerMode: WorkerMode,
    val failureRecoveryPath: String
)

/**
 * A versioned plan draft (§6.4). A replan creates planRevision + 1 with supersededRevision recorded.
 */
data class PlanDraft(
    val draftId: String,
    val taskId: String,
    val planRevision: Int,
    val schemaVersion: Int,
    val baseRevision: String?,
    val supersededRevision: Int?,
    val authorIdentity: String,
    val steps: List<PlanStepDraft>,
    val totalReservedBudget: BudgetEnvelope
)
