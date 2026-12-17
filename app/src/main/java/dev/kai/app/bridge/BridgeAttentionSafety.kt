package dev.kai.app.bridge

import dev.kai.app.t1.RiskTier

/**
 * A single attention feed item as returned by `GET /api/attention` (§1.3 B).
 *
 * `Text` is clipped to 1 line / 300 chars; `Full` preserves up to 16,000 chars so
 * multi-line commands cannot hide dangerous tails behind `Text`. Kai MUST evaluate
 * policy against `Full` when present, never `Text` alone.
 */
data class BridgeItem(
    val id: String,
    val kind: String,              // "approval" | "question" | "plan"
    val tool: String?,
    val text: String?,             // clipped (1 line / 300 chars)
    val full: String?,             // unclipped (up to 16,000 chars)
    val options: List<String>?,
    val since: Long?
)

/** A single chat in the attention feed. */
data class BridgeChat(
    val agent: String,             // "claude" | "opencode" | "codex" | "dsh"
    val id: String,
    val state: String,             // "working" | "done" | "error" | "stopped"
    val step: BridgeStep?,
    val waiting: List<BridgeItem>,
    val started: Long?,
    val ended: Long?,
    val finalText: String?,
    val error: String?,
    val seq: Long?
)

data class BridgeStep(
    val kind: String,              // "run" | "read" | "edit" | "search" | "web" | "agent" | "plan" | "tool"
    val text: String?
)

/** The outcome of evaluating an attention item against Kai's safety/risk policy. */
data class SafetyVerdict(
    /** True when Kai may approve the item (R0/R1 only). R2/R3 are always denied. */
    val approved: Boolean,
    /** Human-readable reason for the verdict. */
    val reason: String,
    /** Risk tier assigned by trusted Kotlin classification (never model-suggested). */
    val riskTier: RiskTier,
    /** The text actually evaluated (`full` when present, else `text`, else empty). */
    val evaluatedText: String
)

/**
 * Bridge attention safety (§1.3 B, §7.4).
 *
 * Evaluates risk against `Item.full` whenever present, falling back to `text`;
 * never `text` alone. R2 (consequential execution) and R3 (external/irreversible)
 * voice approvals are always denied — G2/T1 runs at E0/E1 only.
 */
object BridgeAttentionSafety {

    private val dangerousCommands = listOf(
        "rm ", "rmdir", "del ", "format", "mkfs", "dd ", ">: ", "chmod ", "chown ",
        "sudo ", "su ", "runas", "curl ", "wget ", "powershell", "cmd /c", "bash -c",
        "sh -c", "nohup", "&", "||", ";"
    )

    private val externalIrreversible = listOf(
        "push", "deploy", "publish", "delete", "drop table", "truncate",
        "remote", "clone --mirror", "force"
    )

    /**
     * Evaluates [item] and returns a [SafetyVerdict].
     *
     * Policy: the classification is performed in trusted Kotlin code against the
     * unclipped `full` text (falling back to `text` when `full` is absent).
     * R2/R3 are never approved.
     */
    fun evaluate(item: BridgeItem): SafetyVerdict {
        // Use `full` when present; fall back to `text`; never evaluate `text` alone
        // when `full` is available (the dangerous tail may be hidden in `full`).
        val evaluated = item.full?.takeIf { it.isNotBlank() }
            ?: item.text
            ?: ""

        val riskTier = classifyRisk(evaluated)
        val approved = riskTier != RiskTier.R2_CONSEQUENTIAL_EXEC &&
            riskTier != RiskTier.R3_EXTERNAL_IRREVERSIBLE

        val reason = when {
            !approved -> "Risk tier ${riskTier.name} voice approval denied (G2/T1 E0/E1 only)"
            riskTier == RiskTier.R1_REVERSIBLE_LOCAL -> "Approved: reversible local action"
            else -> "Approved: read-only action"
        }

        return SafetyVerdict(
            approved = approved,
            reason = reason,
            riskTier = riskTier,
            evaluatedText = evaluated
        )
    }

    /**
     * Classifies risk from raw text in trusted Kotlin code (§7.4).
     * Never trusts model-suggested risk. R3 is reserved for external/irreversible
     * operations and is denied in v1.
     */
    private fun classifyRisk(text: String): RiskTier {
        val lower = text.lowercase()
        // R3: external / irreversible — destructive network or data operations.
        if (externalIrreversible.any { lower.contains(it) }) {
            return RiskTier.R3_EXTERNAL_IRREVERSIBLE
        }
        // R2: consequential / code execution — shell or mutation commands.
        if (dangerousCommands.any { lower.contains(it) }) {
            return RiskTier.R2_CONSEQUENTIAL_EXEC
        }
        // R1: reversible local.
        if (lower.contains("edit") || lower.contains("write") || lower.contains("modify")) {
            return RiskTier.R1_REVERSIBLE_LOCAL
        }
        // R0: read-only default.
        return RiskTier.R0_READ_ONLY
    }
}
