package dev.kai.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.kai.app.policy.AccessMethod
import dev.kai.app.policy.BillingState
import dev.kai.app.policy.ProviderRouteRecord
import dev.kai.app.policy.QuotaHealth
import dev.kai.app.policy.RouteClass
import dev.kai.app.policy.TermsState
import java.util.UUID

/**
 * S5-lite SQLite persistence for standalone Kai (`kai.db`).
 * Tracks Kai schema version in `kai_meta`, enforces foreign keys, runs `PRAGMA integrity_check`,
 * and stores append-only hash-chained audit events and provenance-tagged notes.
 */
class KaiSqliteOpenHelper(
    context: Context,
    dbName: String = "kai.db"
) : SQLiteOpenHelper(context, dbName, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS kai_meta (
                    meta_key TEXT PRIMARY KEY,
                    meta_value TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS kai_note (
                    id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    content TEXT NOT NULL,
                    source TEXT NOT NULL,
                    owner TEXT NOT NULL,
                    scope TEXT NOT NULL,
                    explicit_from_user INTEGER NOT NULL,
                    confidence_basis TEXT NOT NULL,
                    acceptance_status TEXT NOT NULL,
                    accepted_by TEXT,
                    created_at_ms INTEGER NOT NULL,
                    updated_at_ms INTEGER NOT NULL,
                    expires_at_ms INTEGER,
                    content_hash TEXT NOT NULL,
                    deleted INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS kai_model_capability (
                    id TEXT PRIMARY KEY,
                    provider_name TEXT NOT NULL,
                    model_id TEXT NOT NULL,
                    route_class TEXT NOT NULL,
                    access_method TEXT NOT NULL,
                    billing_state TEXT NOT NULL,
                    terms_state TEXT NOT NULL,
                    data_destination TEXT NOT NULL,
                    data_retention_summary TEXT NOT NULL,
                    capabilities_tested INTEGER NOT NULL,
                    quota_health TEXT NOT NULL,
                    verified_at_ms INTEGER NOT NULL,
                    expires_at_ms INTEGER NOT NULL,
                    enabled INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS kai_action_event (
                    seq INTEGER PRIMARY KEY AUTOINCREMENT,
                    event_id TEXT NOT NULL UNIQUE,
                    event_type TEXT NOT NULL,
                    schema_version INTEGER NOT NULL,
                    redacted_payload_json TEXT NOT NULL,
                    payload_hash TEXT NOT NULL,
                    prev_hash TEXT NOT NULL,
                    event_hash TEXT NOT NULL,
                    utc_time_ms INTEGER NOT NULL
                )
                """.trimIndent()
            )
            upsertMeta(db, "kai_schema_version", KAI_SCHEMA_VERSION.toString())
            upsertMeta(db, "migration_status", "clean_v1")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Idempotent S5-lite schema initialization for forward upgrades.
        onCreate(db)
    }

    fun runStartupIntegrityCheck(): Boolean {
        val db = readableDatabase
        val integrityOk = db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
            cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
        }
        val fkOk = db.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
            !cursor.moveToFirst()
        }
        return integrityOk && fkOk && KaiIntegrity.verifyEventChain(listAuditEvents()).valid
    }

    fun appendAuditEvent(eventType: String, rawPayloadJson: String): KaiAuditEvent {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val event = appendAuditEventInTx(db, eventType, rawPayloadJson)
            db.setTransactionSuccessful()
            return event
        } finally {
            db.endTransaction()
        }
    }

    private fun appendAuditEventInTx(
        db: SQLiteDatabase,
        eventType: String,
        rawPayloadJson: String
    ): KaiAuditEvent {
        val redacted = KaiIntegrity.redactSecrets(rawPayloadJson)
        val payloadHash = KaiIntegrity.sha256Hex(redacted)
        val now = System.currentTimeMillis()
        val eventId = "evt-${UUID.randomUUID()}"
        val (lastSeq, prevHash) = db.rawQuery(
            "SELECT seq, event_hash FROM kai_action_event ORDER BY seq DESC LIMIT 1",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getLong(0) to cursor.getString(1)
            } else {
                0L to "GENESIS"
            }
        }
        val nextSeq = lastSeq + 1L
        val eventHash = KaiIntegrity.computeChainedEventHash(
            seq = nextSeq,
            eventId = eventId,
            eventType = eventType,
            schemaVersion = 1,
            payloadHash = payloadHash,
            prevHash = prevHash,
            utcTimeMs = now
        )
        val values = ContentValues().apply {
            put("seq", nextSeq)
            put("event_id", eventId)
            put("event_type", eventType)
            put("schema_version", 1)
            put("redacted_payload_json", redacted)
            put("payload_hash", payloadHash)
            put("prev_hash", prevHash)
            put("event_hash", eventHash)
            put("utc_time_ms", now)
        }
        db.insertOrThrow("kai_action_event", null, values)
        return KaiAuditEvent(
            seq = nextSeq,
            eventId = eventId,
            eventType = eventType,
            schemaVersion = 1,
            redactedPayloadJson = redacted,
            payloadHash = payloadHash,
            prevHash = prevHash,
            eventHash = eventHash,
            utcTimeMs = now
        )
    }

    fun listAuditEvents(): List<KaiAuditEvent> {
        val db = readableDatabase
        return db.rawQuery(
            "SELECT seq, event_id, event_type, schema_version, redacted_payload_json, payload_hash, prev_hash, event_hash, utc_time_ms FROM kai_action_event ORDER BY seq ASC",
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        KaiAuditEvent(
                            seq = cursor.getLong(0),
                            eventId = cursor.getString(1),
                            eventType = cursor.getString(2),
                            schemaVersion = cursor.getInt(3),
                            redactedPayloadJson = cursor.getString(4),
                            payloadHash = cursor.getString(5),
                            prevHash = cursor.getString(6),
                            eventHash = cursor.getString(7),
                            utcTimeMs = cursor.getLong(8)
                        )
                    )
                }
            }
        }
    }

    fun saveNote(
        title: String,
        content: String,
        source: NoteSource,
        scope: NoteScope,
        explicitFromUser: Boolean,
        confidenceBasis: String = if (explicitFromUser) "direct_user_input" else "model_inference"
    ): KaiNote {
        val safeTitle = KaiIntegrity.redactSecrets(title.trim())
        val safeContent = KaiIntegrity.redactSecrets(content.trim())
        val now = System.currentTimeMillis()
        val id = "note-${UUID.randomUUID()}"
        val acceptance = if (explicitFromUser) {
            NoteAcceptanceStatus.ACCEPTED
        } else {
            NoteAcceptanceStatus.PENDING_REVIEW
        }
        val acceptedBy = if (explicitFromUser) "user" else null
        val contentHash = KaiIntegrity.sha256Hex("$safeTitle\n$safeContent")

        val note = KaiNote(
            id = id,
            title = safeTitle,
            content = safeContent,
            source = source,
            owner = "user",
            scope = scope,
            explicitFromUser = explicitFromUser,
            confidenceBasis = confidenceBasis,
            acceptanceStatus = acceptance,
            acceptedBy = acceptedBy,
            createdAtMs = now,
            updatedAtMs = now,
            expiresAtMs = null,
            contentHash = contentHash,
            deleted = false
        )

        val values = ContentValues().apply {
            put("id", note.id)
            put("title", note.title)
            put("content", note.content)
            put("source", note.source.name)
            put("owner", note.owner)
            put("scope", note.scope.name)
            put("explicit_from_user", if (note.explicitFromUser) 1 else 0)
            put("confidence_basis", note.confidenceBasis)
            put("acceptance_status", note.acceptanceStatus.name)
            put("accepted_by", note.acceptedBy)
            put("created_at_ms", note.createdAtMs)
            put("updated_at_ms", note.updatedAtMs)
            put("content_hash", note.contentHash)
            put("deleted", 0)
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("kai_note", null, values)
            appendAuditEventInTx(db, "note_created", "{\"note_id\":\"${note.id}\",\"source\":\"${note.source.name}\"}")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return note
    }

    fun setNoteAcceptance(noteId: String, status: NoteAcceptanceStatus) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("acceptance_status", status.name)
            put("accepted_by", "user")
            put("updated_at_ms", System.currentTimeMillis())
        }
        db.beginTransaction()
        try {
            db.update("kai_note", values, "id = ?", arrayOf(noteId))
            appendAuditEventInTx(db, "note_acceptance_changed", "{\"note_id\":\"$noteId\",\"status\":\"${status.name}\"}")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteNotePermanently(noteId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("kai_note", "id = ?", arrayOf(noteId))
            appendAuditEventInTx(db, "note_deleted", "{\"note_id\":\"$noteId\"}")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun listActiveNotes(): List<KaiNote> {
        return readableDatabase.rawQuery(
            """
            SELECT id, title, content, source, owner, scope, explicit_from_user, confidence_basis,
                   acceptance_status, accepted_by, created_at_ms, updated_at_ms, expires_at_ms,
                   content_hash, deleted
            FROM kai_note WHERE deleted = 0 ORDER BY updated_at_ms DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        KaiNote(
                            id = cursor.getString(0),
                            title = cursor.getString(1),
                            content = cursor.getString(2),
                            source = NoteSource.valueOf(cursor.getString(3)),
                            owner = cursor.getString(4),
                            scope = NoteScope.valueOf(cursor.getString(5)),
                            explicitFromUser = cursor.getInt(6) == 1,
                            confidenceBasis = cursor.getString(7),
                            acceptanceStatus = NoteAcceptanceStatus.valueOf(cursor.getString(8)),
                            acceptedBy = cursor.getString(9),
                            createdAtMs = cursor.getLong(10),
                            updatedAtMs = cursor.getLong(11),
                            expiresAtMs = if (cursor.isNull(12)) null else cursor.getLong(12),
                            contentHash = cursor.getString(13),
                            deleted = cursor.getInt(14) == 1
                        )
                    )
                }
            }
        }
    }

    fun upsertProviderRoute(route: ProviderRouteRecord) {
        val values = ContentValues().apply {
            put("id", route.id)
            put("provider_name", route.providerName)
            put("model_id", route.modelId)
            put("route_class", route.routeClass.name)
            put("access_method", route.accessMethod.name)
            put("billing_state", route.billingState.name)
            put("terms_state", route.termsState.name)
            put("data_destination", route.dataDestination)
            put("data_retention_summary", route.dataRetentionSummary)
            put("capabilities_tested", if (route.capabilitiesTested) 1 else 0)
            put("quota_health", route.quotaHealth.name)
            put("verified_at_ms", route.verifiedAtEpochMs)
            put("expires_at_ms", route.expiresAtEpochMs)
            put("enabled", if (route.enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("kai_model_capability", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listProviderRoutes(): List<ProviderRouteRecord> {
        return readableDatabase.rawQuery(
            """
            SELECT id, provider_name, model_id, route_class, access_method, billing_state, terms_state,
                   data_destination, data_retention_summary, capabilities_tested, quota_health,
                   verified_at_ms, expires_at_ms, enabled
            FROM kai_model_capability ORDER BY provider_name ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ProviderRouteRecord(
                            id = cursor.getString(0),
                            providerName = cursor.getString(1),
                            modelId = cursor.getString(2),
                            routeClass = RouteClass.valueOf(cursor.getString(3)),
                            accessMethod = AccessMethod.valueOf(cursor.getString(4)),
                            billingState = BillingState.valueOf(cursor.getString(5)),
                            termsState = TermsState.valueOf(cursor.getString(6)),
                            dataDestination = cursor.getString(7),
                            dataRetentionSummary = cursor.getString(8),
                            capabilitiesTested = cursor.getInt(9) == 1,
                            quotaHealth = QuotaHealth.valueOf(cursor.getString(10)),
                            verifiedAtEpochMs = cursor.getLong(11),
                            expiresAtEpochMs = cursor.getLong(12),
                            enabled = cursor.getInt(13) == 1
                        )
                    )
                }
            }
        }
    }

    fun exportBackup(): ExportValidationResult {
        val notes = listActiveNotes()
        val routes = listProviderRoutes().map {
            KaiBackupRoute(
                id = it.id,
                providerName = it.providerName,
                modelId = it.modelId,
                routeClass = it.routeClass.name,
                accessMethod = it.accessMethod.name,
                billingState = it.billingState.name,
                termsState = it.termsState.name,
                dataDestination = it.dataDestination,
                dataRetentionSummary = it.dataRetentionSummary,
                capabilitiesTested = it.capabilitiesTested,
                quotaHealth = it.quotaHealth.name,
                verifiedAtEpochMs = it.verifiedAtEpochMs,
                expiresAtEpochMs = it.expiresAtEpochMs,
                enabled = it.enabled
            )
        }
        return KaiBackupCodec.serialize(notes, routes)
    }

    fun restoreBackup(rawBackup: String): BackupParseResult {
        val parsed = KaiBackupCodec.parse(rawBackup)
        if (parsed !is BackupParseResult.Valid) return parsed

        val db = writableDatabase
        db.beginTransaction()
        try {
            parsed.bundle.notes.forEach { note ->
                val values = ContentValues().apply {
                    put("id", note.id)
                    put("title", note.title)
                    put("content", note.content)
                    put("source", note.source.name)
                    put("owner", note.owner)
                    put("scope", note.scope.name)
                    put("explicit_from_user", if (note.explicitFromUser) 1 else 0)
                    put("confidence_basis", note.confidenceBasis)
                    put("acceptance_status", note.acceptanceStatus.name)
                    put("accepted_by", note.acceptedBy)
                    put("created_at_ms", note.createdAtMs)
                    put("updated_at_ms", note.updatedAtMs)
                    put("content_hash", note.contentHash)
                    put("deleted", 0)
                }
                db.insertWithOnConflict("kai_note", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            parsed.bundle.routes.forEach { route ->
                val values = ContentValues().apply {
                    put("id", route.id)
                    put("provider_name", route.providerName)
                    put("model_id", route.modelId)
                    put("route_class", route.routeClass)
                    put("access_method", route.accessMethod)
                    put("billing_state", route.billingState)
                    put("terms_state", route.termsState)
                    put("data_destination", route.dataDestination)
                    put("data_retention_summary", route.dataRetentionSummary)
                    put("capabilities_tested", if (route.capabilitiesTested) 1 else 0)
                    put("quota_health", route.quotaHealth)
                    put("verified_at_ms", route.verifiedAtEpochMs)
                    put("expires_at_ms", route.expiresAtEpochMs)
                    put("enabled", if (route.enabled) 1 else 0)
                }
                db.insertWithOnConflict("kai_model_capability", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            appendAuditEventInTx(
                db,
                "backup_restored",
                "{\"notes\":${parsed.bundle.notes.size},\"routes\":${parsed.bundle.routes.size}}"
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return parsed
    }

    fun seedDefaultDisclosureRoutesIfEmpty() {
        if (listProviderRoutes().isNotEmpty()) return
        val now = System.currentTimeMillis()
        val oneDayMs = 86_400_000L
        upsertProviderRoute(
            ProviderRouteRecord(
                id = "route-local-unconfigured",
                providerName = "On-Device LiteRT-LM (Not Installed)",
                modelId = "unconfigured",
                routeClass = RouteClass.LOCAL_INFERENCE,
                accessMethod = AccessMethod.LOCAL_INFERENCE,
                billingState = BillingState.ZERO_ADDITIONAL_COST,
                termsState = TermsState.ALLOWED,
                dataDestination = "On-device only (no network egress)",
                dataRetentionSummary = "Local session only",
                capabilitiesTested = false,
                quotaHealth = QuotaHealth.UNKNOWN,
                verifiedAtEpochMs = now,
                expiresAtEpochMs = now + oneDayMs,
                enabled = false
            )
        )
        upsertProviderRoute(
            ProviderRouteRecord(
                id = "route-cloud-unverified",
                providerName = "External Cloud Provider (Unconfigured)",
                modelId = "none-selected",
                routeClass = RouteClass.CONVERSATION,
                accessMethod = AccessMethod.UNKNOWN,
                billingState = BillingState.UNKNOWN,
                termsState = TermsState.UNKNOWN,
                dataDestination = "Unknown until user configures & verifies provider",
                dataRetentionSummary = "Unknown — fail-closed",
                capabilitiesTested = false,
                quotaHealth = QuotaHealth.UNKNOWN,
                verifiedAtEpochMs = now,
                expiresAtEpochMs = now,
                enabled = false
            )
        )
    }

    private fun upsertMeta(db: SQLiteDatabase, key: String, value: String) {
        val values = ContentValues().apply {
            put("meta_key", key)
            put("meta_value", value)
        }
        db.insertWithOnConflict("kai_meta", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        private const val DB_VERSION = 1
        const val KAI_SCHEMA_VERSION = 1
    }
}
