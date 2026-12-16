package dev.kai.app

import com.google.common.truth.Truth.assertThat
import dev.kai.app.data.BackupParseResult
import dev.kai.app.data.KaiAuditEvent
import dev.kai.app.data.KaiBackupCodec
import dev.kai.app.data.KaiBackupRoute
import dev.kai.app.data.KaiIntegrity
import dev.kai.app.data.KaiNote
import dev.kai.app.data.NoteAcceptanceStatus
import dev.kai.app.data.NoteScope
import dev.kai.app.data.NoteSource
import org.junit.Test

class KaiPersistenceAndAuditTest {

    private fun makeEvent(seq: Long, prevHash: String, payload: String): KaiAuditEvent {
        val payloadHash = KaiIntegrity.sha256Hex(payload)
        val utc = 1_765_000_000_000L + seq
        val eventId = "evt-$seq"
        val eventHash = KaiIntegrity.computeChainedEventHash(
            seq = seq,
            eventId = eventId,
            eventType = "test",
            schemaVersion = 1,
            payloadHash = payloadHash,
            prevHash = prevHash,
            utcTimeMs = utc
        )
        return KaiAuditEvent(
            seq = seq,
            eventId = eventId,
            eventType = "test",
            schemaVersion = 1,
            redactedPayloadJson = payload,
            payloadHash = payloadHash,
            prevHash = prevHash,
            eventHash = eventHash,
            utcTimeMs = utc
        )
    }

    @Test
    fun auditHashChainVerifiesAndDetectsTampering() {
        val e1 = makeEvent(1L, "GENESIS", "{\"step\":1}")
        val e2 = makeEvent(2L, e1.eventHash, "{\"step\":2}")

        assertThat(KaiIntegrity.verifyEventChain(listOf(e1, e2)).valid).isTrue()

        val tampered = e2.copy(redactedPayloadJson = "{\"step\":999}")
        val broken = KaiIntegrity.verifyEventChain(listOf(e1, tampered))
        assertThat(broken.valid).isFalse()
        assertThat(broken.failureReason).contains("Payload hash mismatch")
    }

    @Test
    fun secretRedactorAndExportGateBlockUnredactedSecrets() {
        val raw = "api_key=sk-1234567890abcdef token=gho_abcdef1234567890"
        assertThat(KaiIntegrity.containsSensitiveSecret(raw)).isTrue()

        val redacted = KaiIntegrity.redactSecrets(raw)
        assertThat(KaiIntegrity.containsSensitiveSecret(redacted)).isFalse()

        val leakyNote = KaiNote(
            id = "n1",
            title = "Leaky",
            content = "secret=my_super_secret_password",
            source = NoteSource.USER_STATEMENT,
            owner = "user",
            scope = NoteScope.GLOBAL,
            explicitFromUser = true,
            confidenceBasis = "direct",
            acceptanceStatus = NoteAcceptanceStatus.ACCEPTED,
            acceptedBy = "user",
            createdAtMs = 1L,
            updatedAtMs = 1L,
            expiresAtMs = null,
            contentHash = KaiIntegrity.sha256Hex("Leaky")
        )
        val blocked = KaiIntegrity.validateExport(listOf(leakyNote), emptyList())
        assertThat(blocked.allowed).isFalse()
        assertThat(blocked.blockedReason).contains("credential pattern")

        val safeNote = leakyNote.copy(content = "Normal user preference")
        val allowed = KaiIntegrity.validateExport(listOf(safeNote), emptyList())
        assertThat(allowed.allowed).isTrue()
        assertThat(allowed.sanitizedPayload).contains("Normal user preference")
    }

    @Test
    fun backupCodecRoundTripsEscapedFieldsAndRejectsCorruptionOrSecrets() {
        val note = KaiNote(
            id = "note-1",
            title = "Pipe | Title",
            content = "Line 1\nLine 2 | 100%",
            source = NoteSource.USER_STATEMENT,
            owner = "user",
            scope = NoteScope.GLOBAL,
            explicitFromUser = true,
            confidenceBasis = "direct",
            acceptanceStatus = NoteAcceptanceStatus.ACCEPTED,
            acceptedBy = "user",
            createdAtMs = 100L,
            updatedAtMs = 200L,
            expiresAtMs = null,
            contentHash = KaiIntegrity.sha256Hex("Pipe | Title\nLine 1\nLine 2 | 100%")
        )
        val route = KaiBackupRoute(
            id = "r1",
            providerName = "Local",
            modelId = "gemma",
            routeClass = "CONVERSATION",
            accessMethod = "LOCAL_INFERENCE",
            billingState = "ZERO_ADDITIONAL_COST",
            termsState = "ALLOWED",
            dataDestination = "On-device",
            dataRetentionSummary = "Session",
            capabilitiesTested = true,
            quotaHealth = "HEALTHY",
            verifiedAtEpochMs = 10L,
            expiresAtEpochMs = 20L,
            enabled = true
        )

        val serialized = KaiBackupCodec.serialize(listOf(note), listOf(route))
        assertThat(serialized.allowed).isTrue()
        val parsed = KaiBackupCodec.parse(serialized.sanitizedPayload!!)
        assertThat(parsed).isInstanceOf(BackupParseResult.Valid::class.java)
        val valid = parsed as BackupParseResult.Valid
        assertThat(valid.bundle.notes).containsExactly(note)
        assertThat(valid.bundle.routes).containsExactly(route)

        // Tamper one character -> checksum must reject
        val corrupted = serialized.sanitizedPayload.replace("Line 2", "Line 9")
        assertThat(KaiBackupCodec.parse(corrupted)).isInstanceOf(BackupParseResult.Invalid::class.java)

        // Unredacted secret -> serialize must block
        val secretNote = note.copy(
            content = "token=gho_1234567890abcdef",
            contentHash = KaiIntegrity.sha256Hex("Pipe | Title\ntoken=gho_1234567890abcdef")
        )
        assertThat(KaiBackupCodec.serialize(listOf(secretNote), emptyList()).allowed).isFalse()
    }
}
