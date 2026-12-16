package dev.kai.app.t1

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class T1PlanValidatorTest {

    private val criteria = listOf(
        AcceptanceCriterion("crit-build", "Build passes", required = true,
            requiredEvidenceGrade = dev.kai.app.runtime.EvidenceGrade.STATIC, verificationMethod = "diff"),
        AcceptanceCriterion("crit-tests", "Regression tests pass", required = true,
            requiredEvidenceGrade = dev.kai.app.runtime.EvidenceGrade.USER, verificationMethod = "e1-command"),
        AcceptanceCriterion("crit-docs", "Docs updated", required = false,
            requiredEvidenceGrade = dev.kai.app.runtime.EvidenceGrade.STATIC, verificationMethod = "diff")
    )

    private val defaultContract = AcceptedTaskContract(
        taskId = "task-1",
        contractVersion = 1,
        contractHash = "abc",
        originalRequestRef = "req-1",
        originalRequestHash = "hash-1",
        goal = "Add a feature",
        criteria = criteria,
        knownInputs = mapOf("goal" to "Add a feature"),
        allowedPaths = listOf("app/src/main", "app/src/test"),
        forbiddenPaths = listOf("app/src/main/secrets"),
        baseRevision = null,
        allowedWorkerModes = setOf(WorkerMode.PROPOSAL_ONLY, WorkerMode.M0),
        allowedRoles = setOf("coder", "reviewer"),
        dataRestrictions = setOf(dev.kai.app.t1.DataClass.PROJECT),
        riskProfile = RiskTier.R1_REVERSIBLE_LOCAL,
        budgetLimits = BudgetEnvelope(
            maxTokens = 100_000, maxWallTimeMs = 3_600_000, maxToolCalls = 50,
            maxWorkers = 2, maxOutputBytes = 1_000_000
        ),
        stopCancelCleanupPolicy = "stop-dispatch-then-cancel"
    )

    private val validStep = PlanStepDraft(
        stepId = "step-1", orderIndex = 0, kind = "edit", ownerRole = "coder", required = true,
        dependsOnStepIds = emptyList(), toolCapability = "code.edit",
        targetScope = listOf("app/src/main/Foo.kt"), requiredInputs = listOf("goal"),
        outputArtifact = "Foo.kt", criterionIds = listOf("crit-build"),
        verifierIds = listOf("verifier-1"), estimatedBudget = BudgetEnvelope(
            maxTokens = 10_000, maxWallTimeMs = 300_000, maxToolCalls = 5, maxWorkers = 1,
            maxOutputBytes = 100_000
        ), requestedRisk = RiskTier.R1_REVERSIBLE_LOCAL,
        requestedWorkerMode = WorkerMode.PROPOSAL_ONLY, failureRecoveryPath = "revert"
    )

    private val defaultContext = PlanValidationContext(
        registeredCapabilities = setOf("code.edit", "code.delete", "fs.read"),
        distributionProfile = DistributionProfile.DEVELOPMENT_ONLY,
        replanCount = 0,
        isReleaseProfile = false
    )

    private val validStep2 = validStep.copy(
        stepId = "step-2", orderIndex = 1, dependsOnStepIds = listOf("step-1"),
        criterionIds = listOf("crit-tests"), requiredInputs = emptyList(),
        outputArtifact = "tests-pass.md", verifierIds = listOf("verifier-2")
    )

    private val validDraft = PlanDraft(
        draftId = "draft-1", taskId = "task-1", planRevision = 1, schemaVersion = 2,
        baseRevision = null, supersededRevision = null, authorIdentity = "proposer",
        steps = listOf(validStep, validStep2), totalReservedBudget = BudgetEnvelope(
            maxTokens = 20_000, maxWallTimeMs = 600_000, maxToolCalls = 10, maxWorkers = 2,
            maxOutputBytes = 200_000
        )
    )

    private fun validate(
        contract: AcceptedTaskContract = defaultContract,
        draft: PlanDraft = validDraft,
        context: PlanValidationContext = defaultContext
    ): PlanValidationResult = PlanValidator.validate(contract, draft, context)

    @Test
    fun validPlanPasses() {
        assertThat(validate()).isInstanceOf(PlanValidationResult.Valid::class.java)
    }

    @Test
    fun dependencyCycleIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(stepId = "a", dependsOnStepIds = listOf("b")),
            validStep.copy(stepId = "b", dependsOnStepIds = listOf("a"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "dependency_cycle" }).isTrue()
    }

    @Test
    fun selfDependencyIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(stepId = "a", dependsOnStepIds = listOf("a"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "self_dependency" }).isTrue()
    }

    @Test
    fun unknownStepDependencyIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(stepId = "a", dependsOnStepIds = listOf("ghost"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "unknown_step_dependency" }).isTrue()
    }

    @Test
    fun unknownCapabilityIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(toolCapability = "network.unknown")
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "unknown_tool_capability" }).isTrue()
    }

    @Test
    fun missingRequiredInputIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(requiredInputs = listOf("goal", "nonexistent-input"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "missing_required_input" }).isTrue()
    }

    @Test
    fun inputProducedByPredecessorSatisfiesRequirement() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(stepId = "step-1", outputArtifact = "intermediate.txt"),
            validStep.copy(stepId = "step-2", orderIndex = 1, dependsOnStepIds = listOf("step-1"),
                criterionIds = listOf("crit-tests"), requiredInputs = listOf("intermediate.txt"),
                outputArtifact = "tests-pass.md", verifierIds = listOf("verifier-2"))
        ))
        assertThat(validate(draft = draft)).isInstanceOf(PlanValidationResult.Valid::class.java)
    }

    @Test
    fun scopeExpansionBeyondAllowedPathsIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(targetScope = listOf("/etc/passwd"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "scope_expansion" }).isTrue()
    }

    @Test
    fun scopeIntersectingForbiddenPathsIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(targetScope = listOf("app/src/main/secrets/key.txt"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "scope_forbidden_intersection" }).isTrue()
    }

    @Test
    fun pathTraversalIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(targetScope = listOf("../../../etc/passwd"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "scope_traversal" }).isTrue()
    }

    @Test
    fun unprovableRequiredCriterionIsRejected() {
        val contract = defaultContract.copy(criteria = listOf(
            AcceptanceCriterion("crit-orphan", "Orphan required", required = true,
                requiredEvidenceGrade = dev.kai.app.runtime.EvidenceGrade.STATIC,
                verificationMethod = "diff")
        ))
        val result = validate(contract = contract)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "unprovable_required_criterion" }).isTrue()
    }

    @Test
    fun requiredCriterionWithoutVerifierIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(verifierIds = emptyList())
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "criterion_without_verifier" }).isTrue()
    }

    @Test
    fun budgetTokensExceededIsRejected() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(estimatedBudget = BudgetEnvelope(
                maxTokens = 200_000, maxWallTimeMs = 300_000, maxToolCalls = 5,
                maxWorkers = 1, maxOutputBytes = 100_000
            ))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "budget_tokens_exceeded" }).isTrue()
    }

    @Test
    fun draftTotalBudgetExceededIsRejected() {
        val draft = validDraft.copy(totalReservedBudget = BudgetEnvelope(
            maxTokens = 200_000, maxWallTimeMs = 300_000, maxToolCalls = 5,
            maxWorkers = 1, maxOutputBytes = 100_000
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "budget_tokens_exceeded" }).isTrue()
    }

    @Test
    fun unqualifiedWorkerModeM1M2Rejected() {
        for (mode in listOf(WorkerMode.M1, WorkerMode.M2)) {
            val draft = validDraft.copy(steps = listOf(validStep.copy(requestedWorkerMode = mode)))
            val result = validate(draft = draft)
            assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
            val invalid = result as PlanValidationResult.Invalid
            assertThat(invalid.violations.any { it.code == "unqualified_worker_mode" }).isTrue()
        }
    }

    @Test
    fun workerModeNotInContractIsRejected() {
        val contract = defaultContract.copy(allowedWorkerModes = setOf(WorkerMode.PROPOSAL_ONLY))
        val draft = validDraft.copy(steps = listOf(validStep.copy(requestedWorkerMode = WorkerMode.M0)))
        val result = validate(contract = contract, draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
    }

    @Test
    fun r3DisallowedInReleaseProfile() {
        val context = defaultContext.copy(isReleaseProfile = true)
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(requestedRisk = RiskTier.R3_EXTERNAL_IRREVERSIBLE)
        ))
        val result = validate(context = context, draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "r3_disallowed_in_release" }).isTrue()
    }

    @Test
    fun r3AllowedInNonRelease() {
        val context = defaultContext.copy(isReleaseProfile = false)
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(requestedRisk = RiskTier.R3_EXTERNAL_IRREVERSIBLE),
            validStep2.copy(requestedRisk = RiskTier.R3_EXTERNAL_IRREVERSIBLE)
        ))
        assertThat(validate(context = context, draft = draft))
            .isInstanceOf(PlanValidationResult.Valid::class.java)
    }

    @Test
    fun replanBoundExceededIsRejected() {
        val context = defaultContext.copy(replanCount = 3)
        val result = validate(context = context)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "replan_bound_exceeded" }).isTrue()
    }

    @Test
    fun replanWithinBoundIsAllowed() {
        val context = defaultContext.copy(replanCount = 2)
        assertThat(validate(context = context))
            .isInstanceOf(PlanValidationResult.Valid::class.java)
    }

    @Test
    fun requiredCriterionDroppedInReplanIsRejected() {
        val priorRevision = validDraft
        val contract = defaultContract.copy(criteria = listOf(
            criteria.first(), // crit-build kept
            // crit-tests dropped
        ))
        val context = defaultContext.copy(
            replanCount = 1,
            committedRevisions = listOf(priorRevision)
        )
        val result = validate(contract = contract, context = context)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "required_criterion_dropped" }).isTrue()
    }

    @Test
    fun stepIdReusedForModifiedStepIsRejected() {
        val priorRevision = validDraft
        val modifiedStep = validStep.copy(targetScope = listOf("app/src/main/Other.kt"))
        val draft = validDraft.copy(steps = listOf(modifiedStep))
        val context = defaultContext.copy(
            replanCount = 1,
            committedRevisions = listOf(priorRevision)
        )
        val result = validate(draft = draft, context = context)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.any { it.code == "step_id_reused_for_modified_step" }).isTrue()
    }

    @Test
    fun unchangedStepReusedAcrossRevisionIsAllowed() {
        val priorRevision = validDraft
        val context = defaultContext.copy(
            replanCount = 1,
            committedRevisions = listOf(priorRevision)
        )
        assertThat(validate(context = context))
            .isInstanceOf(PlanValidationResult.Valid::class.java)
    }

    @Test
    fun allViolationsReportedTogether() {
        val draft = validDraft.copy(steps = listOf(
            validStep.copy(stepId = "a", toolCapability = "bad.cap", dependsOnStepIds = listOf("b")),
            validStep.copy(stepId = "b", dependsOnStepIds = listOf("a"))
        ))
        val result = validate(draft = draft)
        assertThat(result).isInstanceOf(PlanValidationResult.Invalid::class.java)
        val invalid = result as PlanValidationResult.Invalid
        assertThat(invalid.violations.size).isAtLeast(2)
    }
}
