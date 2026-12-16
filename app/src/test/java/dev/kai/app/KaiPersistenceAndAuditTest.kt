package dev.kai.app

import com.google.common.truth.Truth.assertThat
import dev.kai.app.data.KaiAuditEvent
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
}
