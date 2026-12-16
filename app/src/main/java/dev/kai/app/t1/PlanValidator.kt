package dev.kai.app.t1

/**
 * Mandatory PlanDraft validation rules (Blueprint §6.3 & §6.4).
 *
 * PlanValidator.validate(contract, draft, context) rejects a draft before commit/dispatch if any
 * rule fails. All checks are pure Kotlin — no Android, network, or model calls.
 */

data class PlanViolation(
    val code: String,
    val message: String,
    val stepId: String? = null,
    val criterionId: String? = null
)

sealed interface PlanValidationResult {
    object Valid : PlanValidationResult
    data class Invalid(val violations: List<PlanViolation>) : PlanValidationResult
}

/** True if this list begins with `prefix` (element-wise). */
private fun List<String>.startsWith(prefix: List<String>): Boolean =
    size >= prefix.size && subList(0, prefix.size) == prefix

/**
 * Context supplied by the runtime at validation time.
 *
 * @param registeredCapabilities capabilities trusted by the runtime/adapter health check.
 * @param distributionProfile current distribution profile (gates R3 in release).
 * @param replanCount how many replans this task has already committed.
 * @param committedRevisions previously committed plan drafts for this task (latest last),
 *   used to enforce criterion immutability and fresh step IDs across replans (§6.4).
 * @param isReleaseProfile true for release/profile builds where R3 is disabled (§7.4).
 */
data class PlanValidationContext(
    val registeredCapabilities: Set<String> = emptySet(),
    val distributionProfile: DistributionProfile = DistributionProfile.DEVELOPMENT_ONLY,
    val replanCount: Int = 0,
    val committedRevisions: List<PlanDraft> = emptyList(),
    val isReleaseProfile: Boolean = true
)

object PlanValidator {

    private fun contentSignature(step: PlanStepDraft): String =
        listOf(
            step.kind,
            step.targetScope.sorted().toString(),
            step.requiredInputs.sorted().toString(),
            step.outputArtifact ?: "",
            step.requestedRisk.name,
            step.requestedWorkerMode.name,
            step.failureRecoveryPath
        ).joinToString("|")

    /**
     * Validates [draft] against [contract] under [context].
     *
     * Rules enforced:
     * 1. Dependency DAG cycle detection + unknown step references (Kahn's algorithm).
     * 2. Unknown tool or capability.
     * 3. Missing required input.
     * 4. Scope expansion (path escapes allowedPaths or intersects forbiddenPaths).
     * 5. Unprovable required criterion.
     * 6. Budget/resource envelope exceeded.
     * 7. Unqualified worker mode (G2/T1: only PROPOSAL_ONLY / qualified M0).
     * 8. R3 disallowed in release profile.
     * 9. Bounded replan + criteria immutability + fresh step IDs.
     */
    fun validate(
        contract: AcceptedTaskContract,
        draft: PlanDraft,
        context: PlanValidationContext = PlanValidationContext()
    ): PlanValidationResult {
        val violations = mutableListOf<PlanViolation>()

        val stepIds = draft.steps.map { it.stepId }.toSet()
        val stepById = draft.steps.associateBy { it.stepId }

        // 4. Canonicalize allowed/forbidden paths once.
        val allowedCanonical = contract.allowedPaths.map { canonicalize(it) }.filter { it.valid }
        val forbiddenCanonical = contract.forbiddenPaths.map { canonicalize(it) }.filter { it.valid }

        // 1. Cycle detection + unknown dependency references (Kahn's algorithm).
        val indegree = mutableMapOf<String, Int>()
        val dependents = mutableMapOf<String, MutableList<String>>()
        draft.steps.forEach { indegree[it.stepId] = 0; dependents[it.stepId] = mutableListOf() }
        var unknownRef = false
        draft.steps.forEach { step ->
            step.dependsOnStepIds.forEach { dep ->
                if (dep !in stepIds) {
                    unknownRef = true
                    violations += PlanViolation(
                        "unknown_step_dependency",
                        "Step ${step.stepId} depends on unknown stepId '$dep'",
                        step.stepId
                    )
                } else if (dep != step.stepId) {
                    indegree[step.stepId] = (indegree[step.stepId] ?: 0) + 1
                    dependents[dep]?.add(step.stepId)
                }
            }
        }
        if (!unknownRef) {
            // Self-dependency is a cycle of length 1.
            draft.steps.forEach { step ->
                if (step.dependsOnStepIds.contains(step.stepId)) {
                    violations += PlanViolation("self_dependency", "Step ${step.stepId} depends on itself", step.stepId)
                }
            }
        }
        if (violations.none { it.code == "unknown_step_dependency" }) {
            val queue = indegree.entries.filter { it.value == 0 }.map { it.key }.toMutableList()
            var visited = 0
            while (queue.isNotEmpty()) {
                val current = queue.removeAt(0)
                visited++
                dependents[current]?.forEach { dependent ->
                    indegree[dependent] = (indegree[dependent] ?: 1) - 1
                    if (indegree[dependent] == 0) queue.add(dependent)
                }
            }
            if (visited < draft.steps.size) {
                val cyclic = stepIds.minus(draft.steps.asSequence().filter { indegree[it.stepId] == 0 }.map { it.stepId }.toSet())
                violations += PlanViolation(
                    "dependency_cycle",
                    "Plan steps contain a dependency cycle or unreachable cycle members: ${cyclic.sorted().joinToString(",")}"
                )
            }
        }

        // 2. Unknown tool or capability.
        draft.steps.forEach { step ->
            if (step.toolCapability.isBlank() || step.toolCapability !in context.registeredCapabilities) {
                violations += PlanViolation(
                    "unknown_tool_capability",
                    "Step ${step.stepId} uses unregistered tool capability '${step.toolCapability}'",
                    step.stepId
                )
            }
        }

        // 3. Missing required input: must be a contract known input or produced by a predecessor step.
        val producedByPredecessor = draft.steps.associateWith { step ->
            draft.steps.filter { it.orderIndex < step.orderIndex }.mapNotNull { it.outputArtifact }.toSet()
        }
        draft.steps.forEach { step ->
            step.requiredInputs.forEach { input ->
                val satisfiable = input in contract.knownInputs || input in (producedByPredecessor[step] ?: emptySet())
                if (!satisfiable) {
                    violations += PlanViolation(
                        "missing_required_input",
                        "Step ${step.stepId} requires input '$input' which is neither a known contract input " +
                            "nor produced by a predecessor step",
                        step.stepId
                    )
                }
            }
        }

        // 4. Scope expansion: targetScope must stay within allowedPaths and avoid forbiddenPaths.
        draft.steps.forEach { step ->
            step.targetScope.forEach { path ->
                val canon = canonicalize(path)
                if (!canon.valid) {
                    violations += PlanViolation(
                        "scope_traversal",
                        "Step ${step.stepId} target scope '$path' uses '..' traversal or escapes root",
                        step.stepId
                    )
                    return@forEach
                }
                val withinAllowed = allowedCanonical.any { allowed ->
                    canon.parts.startsWith(allowed.parts) || allowed.parts.startsWith(canon.parts)
                }
                val intersectsForbidden = forbiddenCanonical.any { forbidden ->
                    canon.parts.startsWith(forbidden.parts) || forbidden.parts.startsWith(canon.parts)
                }
                if (!withinAllowed) {
                    violations += PlanViolation(
                        "scope_expansion",
                        "Step ${step.stepId} target scope '$path' escapes contract allowedPaths",
                        step.stepId
                    )
                }
                if (intersectsForbidden) {
                    violations += PlanViolation(
                        "scope_forbidden_intersection",
                        "Step ${step.stepId} target scope '$path' intersects contract forbiddenPaths",
                        step.stepId
                    )
                }
            }
        }

        // 5. Unprovable required criterion: every required criterion must be covered by a required step
        //    that lists it and arranges verification (verifierIds non-empty).
        val coveredCriteria = mutableSetOf<String>()
        draft.steps.filter { it.required }.forEach { step ->
            step.criterionIds.forEach { coveredCriteria.add(it) }
        }
        contract.criteria.filter { it.required }.forEach { criterion ->
            if (criterion.criterionId !in coveredCriteria) {
                violations += PlanViolation(
                    "unprovable_required_criterion",
                    "Required criterion '${criterion.criterionId}' (${criterion.description}) has no covering required step",
                    criterionId = criterion.criterionId
                )
            } else {
                // The covering step(s) must arrange verification.
                val coveringSteps = draft.steps.filter { it.required && it.criterionIds.contains(criterion.criterionId) }
                if (coveringSteps.none { it.verifierIds.isNotEmpty() }) {
                    violations += PlanViolation(
                        "criterion_without_verifier",
                        "Required criterion '${criterion.criterionId}' is covered by steps with no verifierIds; " +
                            "evidence grade ${criterion.requiredEvidenceGrade.name} cannot be satisfied",
                        criterionId = criterion.criterionId
                    )
                }
            }
        }

        // 6. Budget/resource envelope exceeded: sum of step budgets + draft total must not exceed limits.
        val summedTokens = draft.steps.sumOf { it.estimatedBudget.maxTokens }
        val summedWall = draft.steps.sumOf { it.estimatedBudget.maxWallTimeMs }
        val summedCalls = draft.steps.sumOf { it.estimatedBudget.maxToolCalls }
        val summedWorkers = draft.steps.sumOf { it.estimatedBudget.maxWorkers }
        val summedOutput = draft.steps.sumOf { it.estimatedBudget.maxOutputBytes }
        val limit = contract.budgetLimits
        val draftTotal = draft.totalReservedBudget
        if (summedTokens > limit.maxTokens || draftTotal.maxTokens > limit.maxTokens) {
            violations += PlanViolation("budget_tokens_exceeded", "Reserved tokens exceed contract budgetLimits.maxTokens")
        }
        if (summedWall > limit.maxWallTimeMs || draftTotal.maxWallTimeMs > limit.maxWallTimeMs) {
            violations += PlanViolation("budget_wall_time_exceeded", "Reserved wall time exceeds contract budgetLimits.maxWallTimeMs")
        }
        if (summedCalls > limit.maxToolCalls || draftTotal.maxToolCalls > limit.maxToolCalls) {
            violations += PlanViolation("budget_tool_calls_exceeded", "Reserved tool calls exceed contract budgetLimits.maxToolCalls")
        }
        if (summedWorkers > limit.maxWorkers || draftTotal.maxWorkers > limit.maxWorkers) {
            violations += PlanViolation("budget_workers_exceeded", "Reserved workers exceed contract budgetLimits.maxWorkers")
        }
        if (summedOutput > limit.maxOutputBytes || draftTotal.maxOutputBytes > limit.maxOutputBytes) {
            violations += PlanViolation("budget_output_bytes_exceeded", "Reserved output bytes exceed contract budgetLimits.maxOutputBytes")
        }

        // 7. Unqualified worker mode: G2/T1 allows only PROPOSAL_ONLY or S2-qualified M0.
        draft.steps.forEach { step ->
            if (step.requestedWorkerMode == WorkerMode.M1 || step.requestedWorkerMode == WorkerMode.M2) {
                violations += PlanViolation(
                    "unqualified_worker_mode",
                    "Step ${step.stepId} requests ${step.requestedWorkerMode.name}; G2/T1 permits only PROPOSAL_ONLY or qualified M0",
                    step.stepId
                )
            } else if (step.requestedWorkerMode !in contract.allowedWorkerModes) {
                violations += PlanViolation(
                    "unqualified_worker_mode",
                    "Step ${step.stepId} requests ${step.requestedWorkerMode.name} which is not in contract.allowedWorkerModes",
                    step.stepId
                )
            }
        }

        // 8. R3 disallowed in release profile (§7.4).
        if (context.isReleaseProfile) {
            draft.steps.filter { it.requestedRisk == RiskTier.R3_EXTERNAL_IRREVERSIBLE }.forEach { step ->
                violations += PlanViolation(
                    "r3_disallowed_in_release",
                    "Step ${step.stepId} requests R3_EXTERNAL_IRREVERSIBLE, disabled in release profile",
                    step.stepId
                )
            }
        }

        // 9. Bounded replan + criteria immutability + fresh step IDs.
        if (context.replanCount > contract.budgetLimits.maxReplansPerTask) {
            violations += PlanViolation(
                "replan_bound_exceeded",
                "replanCount ${context.replanCount} exceeds maxReplansPerTask ${contract.budgetLimits.maxReplansPerTask}"
            )
        }
        if (context.committedRevisions.isNotEmpty()) {
            val latest = context.committedRevisions.last()
            val priorStepsById = latest.steps.associateBy { it.stepId }
            // Criteria covered by required steps in the prior committed revision.
            val priorCoveredCriteria =
                latest.steps.filter { it.required }.flatMap { it.criterionIds }.toSet()
            val newCoveredCriteria =
                draft.steps.filter { it.required }.flatMap { it.criterionIds }.toSet()
            val contractRequiredIds = contract.criteria.filter { it.required }.map { it.criterionId }.toSet()
            // Required criteria must not be weakened or dropped across revisions (§6.4).
            (priorCoveredCriteria - contractRequiredIds).forEach { criterionId ->
                violations += PlanViolation(
                    "required_criterion_dropped",
                    "Required criterion '$criterionId' covered in a prior committed revision is no longer required; " +
                        "dropping requires an explicit user-approved contract/plan revision",
                    criterionId = criterionId
                )
            }
            // A newly required criterion needs an explicit user-approved contract revision.
            contract.criteria.filter { it.required }.forEach { criterion ->
                if (criterion.criterionId !in priorCoveredCriteria) {
                    violations += PlanViolation(
                        "required_criterion_new_without_approval",
                        "Required criterion '${criterion.criterionId}' is newly required without an explicit user-approved contract change",
                        criterionId = criterion.criterionId
                    )
                }
            }
            // New or modified steps must carry fresh step IDs.
            draft.steps.forEach { step ->
                val prior = priorStepsById[step.stepId]
                if (prior != null && contentSignature(prior) != contentSignature(step)) {
                    violations += PlanViolation(
                        "step_id_reused_for_modified_step",
                        "Step ${step.stepId} already exists in a prior committed revision with different content; " +
                            "modified steps must receive a fresh stepId (§6.4)",
                        step.stepId
                    )
                }
            }
        }

        return if (violations.isEmpty()) PlanValidationResult.Valid
        else PlanValidationResult.Invalid(violations.toList())
    }

    private data class CanonicalPath(val parts: List<String>, val valid: Boolean)

    /**
     * Canonicalizes a workspace path: splits on '/', drops empty and '.', resolves '..' by popping.
     * Returns valid=false if '..' would escape the path root (traversal/symlink-escape indicator).
     */
    private fun canonicalize(path: String): CanonicalPath {
        val parts = mutableListOf<String>()
        for (segment in path.split('/').filter { it.isNotEmpty() && it != "." }) {
            when {
                segment == ".." -> {
                    if (parts.isEmpty()) return CanonicalPath(parts, false) // traversal escapes root
                    parts.removeAt(parts.lastIndex)
                }
                else -> parts.add(segment)
            }
        }
        return CanonicalPath(parts.toList(), true)
    }
}
