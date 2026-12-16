package dev.kai.app.data

import java.security.MessageDigest

enum class NoteSource {
    USER_STATEMENT,
    ACCEPTED_TASK_RESULT,
    IMPORTED_DOCUMENT,
    MODEL_SUGGESTION
}

enum class NoteScope {
    GLOBAL,
    PROJECT,
    TASK
}

enum class NoteAcceptanceStatus {
    PENDING_REVIEW,
    ACCEPTED,
    REJECTED
}

/**
 * Provenance-tracked note record (Blueprint §11.5).
 * Model-inferred notes start as [NoteAcceptanceStatus.PENDING_REVIEW] and never overwrite user facts silently.
 */
data class KaiNote(
    val id: String,
    val title: String,
    val content: String,
    val source: NoteSource,
    val owner: String,
    val scope: NoteScope,
    val explicitFromUser: Boolean,
    val confidenceBasis: String,
    val acceptanceStatus: NoteAcceptanceStatus,
    val acceptedBy: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val expiresAtMs: Long?,
    val contentHash: String,
    val deleted: Boolean = false
)

/**
 * Append-only hash-chained audit record (Blueprint §11.4).
 */
data class KaiAuditEvent(
    val seq: Long,
    val eventId: String,
    val eventType: String,
    val schemaVersion: Int,
    val redactedPayloadJson: String,
    val payloadHash: String,
    val prevHash: String,
    val eventHash: String,
    val utcTimeMs: Long
)

data class ChainVerificationResult(
    val valid: Boolean,
    val checkedCount: Int,
    val failureReason: String? = null
)

data class ExportValidationResult(
    val allowed: Boolean,
    val sanitizedPayload: String?,
    val blockedReason: String? = null
)

/**
 * Canonical SHA-256 hashing, hash-chain verification, and secret redaction checks (Blueprint §11.4 & §15.6).
 */
object KaiIntegrity {

    private val secretPatterns = listOf(
        Regex("""(?i)(api[_-]?key|token|secret|password|authorization|bearer)\s*[:=]\s*[^\s,"'}]+"""),
        Regex("""gho_[A-Za-z0-9_]{10,}"""),
        Regex("""ghp_[A-Za-z0-9_]{10,}"""),
        Regex("""sk-[A-Za-z0-9_-]{12,}""")
    )

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun computeChainedEventHash(
        seq: Long,
        eventId: String,
        eventType: String,
        schemaVersion: Int,
        payloadHash: String,
        prevHash: String,
        utcTimeMs: Long
    ): String {
        val canonical = listOf(
            seq.toString(),
            eventId,
            eventType,
            schemaVersion.toString(),
            payloadHash,
            prevHash,
            utcTimeMs.toString()
        ).joinToString("|") { part -> "${part.length}:$part" }
        return sha256Hex(canonical)
    }

    fun verifyEventChain(events: List<KaiAuditEvent>): ChainVerificationResult {
        var expectedPrev = "GENESIS"
        events.sortedBy { it.seq }.forEach { event ->
            if (event.prevHash != expectedPrev) {
                return ChainVerificationResult(
                    valid = false,
                    checkedCount = events.size,
                    failureReason = "Chain break at seq=${event.seq}"
                )
            }
            val expectedPayloadHash = sha256Hex(event.redactedPayloadJson)
            if (event.payloadHash != expectedPayloadHash) {
                return ChainVerificationResult(
                    valid = false,
                    checkedCount = events.size,
                    failureReason = "Payload hash mismatch at seq=${event.seq}"
                )
            }
            val expectedEventHash = computeChainedEventHash(
                seq = event.seq,
                eventId = event.eventId,
                eventType = event.eventType,
                schemaVersion = event.schemaVersion,
                payloadHash = event.payloadHash,
                prevHash = event.prevHash,
                utcTimeMs = event.utcTimeMs
            )
            if (event.eventHash != expectedEventHash) {
                return ChainVerificationResult(
                    valid = false,
                    checkedCount = events.size,
                    failureReason = "Event hash mismatch at seq=${event.seq}"
                )
            }
            expectedPrev = event.eventHash
        }
        return ChainVerificationResult(valid = true, checkedCount = events.size)
    }

    fun containsSensitiveSecret(raw: String): Boolean =
        secretPatterns.any { it.containsMatchIn(raw) }

    fun redactSecrets(raw: String): String {
        var redacted = raw
        secretPatterns.forEach { pattern ->
            redacted = pattern.replace(redacted, "[REDACTED]")
        }
        return redacted
    }

    /**
     * Fails closed if any secret pattern remains in export text or if audit chain verification fails.
     */
    fun validateExport(
        notes: List<KaiNote>,
        events: List<KaiAuditEvent>
    ): ExportValidationResult {
        val chainCheck = verifyEventChain(events)
        if (!chainCheck.valid) {
            return ExportValidationResult(
                allowed = false,
                sanitizedPayload = null,
                blockedReason = "Audit integrity failed: ${chainCheck.failureReason}"
            )
        }
        val activeNotes = notes.filter { !it.deleted }
        val payload = buildString {
            appendLine("{")
            appendLine("  \"export_schema_version\": 1,")
            appendLine("  \"notes_count\": ${activeNotes.size},")
            appendLine("  \"audit_events_count\": ${events.size},")
            appendLine("  \"notes\": [")
            activeNotes.forEachIndexed { index, note ->
                val comma = if (index < activeNotes.lastIndex) "," else ""
                appendLine(
                    "    {\"id\":\"${escapeJson(note.id)}\",\"title\":\"${escapeJson(note.title)}\"," +
                        "\"source\":\"${note.source.name}\",\"scope\":\"${note.scope.name}\"," +
                        "\"acceptance\":\"${note.acceptanceStatus.name}\",\"hash\":\"${note.contentHash}\"," +
                        "\"content\":\"${escapeJson(note.content)}\"}$comma"
                )
            }
            appendLine("  ]")
            append("}")
        }
        if (containsSensitiveSecret(payload)) {
            return ExportValidationResult(
                allowed = false,
                sanitizedPayload = null,
                blockedReason = "Export blocked: sensitive credential pattern detected"
            )
        }
        return ExportValidationResult(allowed = true, sanitizedPayload = payload)
    }

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")
}
