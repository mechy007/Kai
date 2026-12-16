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

data class KaiBackupRoute(
    val id: String,
    val providerName: String,
    val modelId: String,
    val routeClass: String,
    val accessMethod: String,
    val billingState: String,
    val termsState: String,
    val dataDestination: String,
    val dataRetentionSummary: String,
    val capabilitiesTested: Boolean,
    val quotaHealth: String,
    val verifiedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val enabled: Boolean
)

data class KaiBackupBundle(
    val schemaVersion: Int,
    val notes: List<KaiNote>,
    val routes: List<KaiBackupRoute>
)

sealed class BackupParseResult {
    data class Valid(val bundle: KaiBackupBundle) : BackupParseResult()
    data class Invalid(val reason: String) : BackupParseResult()
}

/**
 * Pure-Kotlin S5-lite backup/restore codec (Blueprint §11.6 & §15.6).
 * Excludes credentials, approval tokens, cookies, raw audio, screenshots, and action replay records.
 */
object KaiBackupCodec {
    private const val HEADER_PREFIX = "KAI_BACKUP_V1"
    const val SUPPORTED_SCHEMA_VERSION = 1

    fun serialize(notes: List<KaiNote>, routes: List<KaiBackupRoute>): ExportValidationResult {
        val activeNotes = notes.filter { !it.deleted }
        val body = buildString {
            append("$HEADER_PREFIX|$SUPPORTED_SCHEMA_VERSION|${activeNotes.size}|${routes.size}\n")
            activeNotes.forEach { n ->
                append(
                    listOf(
                        "NOTE",
                        esc(n.id),
                        esc(n.title),
                        esc(n.content),
                        n.source.name,
                        esc(n.owner),
                        n.scope.name,
                        n.explicitFromUser.toString(),
                        esc(n.confidenceBasis),
                        n.acceptanceStatus.name,
                        esc(n.acceptedBy ?: ""),
                        n.createdAtMs.toString(),
                        n.updatedAtMs.toString(),
                        n.contentHash
                    ).joinToString("|")
                )
                append('\n')
            }
            routes.forEach { r ->
                append(
                    listOf(
                        "ROUTE",
                        esc(r.id),
                        esc(r.providerName),
                        esc(r.modelId),
                        r.routeClass,
                        r.accessMethod,
                        r.billingState,
                        r.termsState,
                        esc(r.dataDestination),
                        esc(r.dataRetentionSummary),
                        r.capabilitiesTested.toString(),
                        r.quotaHealth,
                        r.verifiedAtEpochMs.toString(),
                        r.expiresAtEpochMs.toString(),
                        r.enabled.toString()
                    ).joinToString("|")
                )
                append('\n')
            }
        }
        if (KaiIntegrity.containsSensitiveSecret(body)) {
            return ExportValidationResult(
                allowed = false,
                sanitizedPayload = null,
                blockedReason = "Backup blocked: sensitive credential pattern detected"
            )
        }
        val checksum = KaiIntegrity.sha256Hex(body)
        return ExportValidationResult(allowed = true, sanitizedPayload = "${body}SHA256|$checksum")
    }

    fun parse(raw: String): BackupParseResult {
        if (KaiIntegrity.containsSensitiveSecret(raw)) {
            return BackupParseResult.Invalid("Backup rejected: contains sensitive credential pattern")
        }
        val lines = raw.trimEnd().split('\n')
        if (lines.size < 2) return BackupParseResult.Invalid("Backup truncated")

        val checksumLine = lines.last()
        if (!checksumLine.startsWith("SHA256|")) {
            return BackupParseResult.Invalid("Missing backup SHA256 footer")
        }
        val expectedDigest = checksumLine.removePrefix("SHA256|")
        val body = lines.dropLast(1).joinToString("\n") + "\n"
        if (KaiIntegrity.sha256Hex(body) != expectedDigest) {
            return BackupParseResult.Invalid("Backup checksum mismatch")
        }

        val headerParts = lines.first().split('|')
        if (headerParts.size != 4 || headerParts[0] != HEADER_PREFIX) {
            return BackupParseResult.Invalid("Unsupported backup header")
        }
        val schemaVersion = headerParts[1].toIntOrNull()
            ?: return BackupParseResult.Invalid("Invalid schema version")
        if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return BackupParseResult.Invalid("Unsupported schema version: $schemaVersion")
        }

        val notes = mutableListOf<KaiNote>()
        val routes = mutableListOf<KaiBackupRoute>()

        for (line in lines.drop(1).dropLast(1)) {
            if (line.isBlank()) continue
            val parts = line.split('|')
            when (parts.firstOrNull()) {
                "NOTE" -> {
                    if (parts.size != 14) return BackupParseResult.Invalid("Malformed NOTE record")
                    val title = unesc(parts[2])
                    val content = unesc(parts[3])
                    val expectedHash = KaiIntegrity.sha256Hex("$title\n$content")
                    if (parts[13] != expectedHash) {
                        return BackupParseResult.Invalid("Note content hash mismatch for ${unesc(parts[1])}")
                    }
                    notes += KaiNote(
                        id = unesc(parts[1]),
                        title = title,
                        content = content,
                        source = runCatching { NoteSource.valueOf(parts[4]) }.getOrElse {
                            return BackupParseResult.Invalid("Invalid NoteSource")
                        },
                        owner = unesc(parts[5]),
                        scope = runCatching { NoteScope.valueOf(parts[6]) }.getOrElse {
                            return BackupParseResult.Invalid("Invalid NoteScope")
                        },
                        explicitFromUser = parts[7].toBooleanStrictOrNull()
                            ?: return BackupParseResult.Invalid("Invalid explicit flag"),
                        confidenceBasis = unesc(parts[8]),
                        acceptanceStatus = runCatching { NoteAcceptanceStatus.valueOf(parts[9]) }.getOrElse {
                            return BackupParseResult.Invalid("Invalid NoteAcceptanceStatus")
                        },
                        acceptedBy = unesc(parts[10]).ifEmpty { null },
                        createdAtMs = parts[11].toLongOrNull()
                            ?: return BackupParseResult.Invalid("Invalid createdAtMs"),
                        updatedAtMs = parts[12].toLongOrNull()
                            ?: return BackupParseResult.Invalid("Invalid updatedAtMs"),
                        expiresAtMs = null,
                        contentHash = parts[13],
                        deleted = false
                    )
                }
                "ROUTE" -> {
                    if (parts.size != 15) return BackupParseResult.Invalid("Malformed ROUTE record")
                    routes += KaiBackupRoute(
                        id = unesc(parts[1]),
                        providerName = unesc(parts[2]),
                        modelId = unesc(parts[3]),
                        routeClass = parts[4],
                        accessMethod = parts[5],
                        billingState = parts[6],
                        termsState = parts[7],
                        dataDestination = unesc(parts[8]),
                        dataRetentionSummary = unesc(parts[9]),
                        capabilitiesTested = parts[10].toBooleanStrictOrNull()
                            ?: return BackupParseResult.Invalid("Invalid tested flag"),
                        quotaHealth = parts[11],
                        verifiedAtEpochMs = parts[12].toLongOrNull()
                            ?: return BackupParseResult.Invalid("Invalid verifiedAtEpochMs"),
                        expiresAtEpochMs = parts[13].toLongOrNull()
                            ?: return BackupParseResult.Invalid("Invalid expiresAtEpochMs"),
                        enabled = parts[14].toBooleanStrictOrNull()
                            ?: return BackupParseResult.Invalid("Invalid enabled flag")
                    )
                }
                else -> return BackupParseResult.Invalid("Unknown record tag: ${parts.firstOrNull()}")
            }
        }

        return BackupParseResult.Valid(KaiBackupBundle(schemaVersion, notes, routes))
    }

    private fun esc(s: String): String = s
        .replace("%", "%25")
        .replace("|", "%7C")
        .replace("\n", "%0A")
        .replace("\r", "%0D")

    private fun unesc(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length) {
                when (s.substring(i, i + 3)) {
                    "%25" -> { out.append('%'); i += 3; continue }
                    "%7C" -> { out.append('|'); i += 3; continue }
                    "%0A" -> { out.append('\n'); i += 3; continue }
                    "%0D" -> { out.append('\r'); i += 3; continue }
                }
            }
            out.append(s[i])
            i++
        }
        return out.toString()
    }
}
