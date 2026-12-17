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
            upsertMeta(db, "migration_status", "clean_v2")
            // Fresh install at v2 also creates the G2/T1 v2 tables (§11.1–11.6).
            V2_SCHEMA_STATEMENTS.forEach { db.execSQL(it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Idempotent, crash-safe forward migration. V1 tables are never dropped or altered (§11.1).
        if (oldVersion < 2) {
            migrateToV2(db)
        }
        if (oldVersion < newVersion && oldVersion >= 2) {
            // Future migrations handled here; keep v1 + v2 tables intact.
        }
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

    internal fun appendAuditEventInTx(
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
        internal const val DB_VERSION = 2
        const val KAI_SCHEMA_VERSION = 2

        /**
         * G2/T1 SQLite v2 schema statements (Blueprint §11.1–11.6).
         * All CREATE statements are IF NOT EXISTS and idempotent across crash boundaries.
         * V1 tables (kai_meta, kai_note, kai_model_capability, kai_action_event) are never altered or dropped.
         */
        internal val V2_SCHEMA_STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS kai_task (
            task_id TEXT PRIMARY KEY,
            tier TEXT NOT NULL CHECK (tier IN ('T0','T1','T2')),
            state TEXT NOT NULL CHECK (state IN (
                'DRAFT','PLANNING','RUNNING','VERIFYING','PAUSED',
                'COMPLETED_WITH_EVIDENCE','PARTIALLY_COMPLETED','NOT_COMPLETED',
                'CANCEL_REQUESTED','CANCELLED'
            )),
            pause_reason TEXT,
            original_request_ref TEXT NOT NULL,
            original_request_hash TEXT NOT NULL,
            accepted_contract_version INTEGER NOT NULL,
            accepted_contract_hash TEXT NOT NULL,
            accepted_contract_json TEXT NOT NULL,
            current_plan_revision INTEGER NOT NULL DEFAULT 0,
            replan_count INTEGER NOT NULL DEFAULT 0,
            unresolved_actions INTEGER NOT NULL DEFAULT 0,
            continuation_of TEXT,
            version INTEGER NOT NULL DEFAULT 1,
            created_at_ms INTEGER NOT NULL,
            updated_at_ms INTEGER NOT NULL,
            closed_at_ms INTEGER,
            FOREIGN KEY (continuation_of) REFERENCES kai_task(task_id) ON DELETE RESTRICT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS kai_plan (
            plan_id TEXT PRIMARY KEY,
            task_id TEXT NOT NULL,
            plan_revision INTEGER NOT NULL,
            schema_version INTEGER NOT NULL,
            plan_json TEXT NOT NULL,
            plan_hash TEXT NOT NULL,
            accepted_criteria_json TEXT NOT NULL,
            accepted_criteria_hash TEXT NOT NULL,
            base_revision TEXT,
            superseded_revision INTEGER,
            author_identity TEXT NOT NULL,
            committed_at_ms INTEGER NOT NULL,
            UNIQUE (task_id, plan_revision),
            FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS kai_step (
            step_id TEXT PRIMARY KEY,
            task_id TEXT NOT NULL,
            plan_revision INTEGER NOT NULL,
            order_index INTEGER NOT NULL,
            kind TEXT NOT NULL,
            owner_role TEXT NOT NULL,
            required INTEGER NOT NULL CHECK (required IN (0,1)),
            dependencies_json TEXT NOT NULL,
            scope_json TEXT NOT NULL,
            acceptance_criteria_ids_json TEXT NOT NULL,
            verifier_refs_json TEXT NOT NULL,
            worker_mode TEXT NOT NULL,
            risk_tier TEXT NOT NULL,
            state TEXT NOT NULL CHECK (state IN (
                'PENDING','READY','AWAITING_APPROVAL','RUNNING','VERIFYING',
                'PASSED','FAILED','VERIFY_FAILED','UNKNOWN_EXTERNAL_STATE',
                'SKIPPED_WITH_REASON','CANCELLED'
            )),
            retry_count INTEGER NOT NULL DEFAULT 0,
            approval_expiries INTEGER NOT NULL DEFAULT 0,
            last_failure_signature TEXT,
            version INTEGER NOT NULL DEFAULT 1,
            updated_at_ms INTEGER NOT NULL,
            FOREIGN KEY (task_id, plan_revision) REFERENCES kai_plan(task_id, plan_revision) ON DELETE RESTRICT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS kai_action (
            operation_id TEXT PRIMARY KEY,
            idempotency_key TEXT NOT NULL UNIQUE,
            task_id TEXT NOT NULL,
            plan_revision INTEGER NOT NULL,
            step_id TEXT NOT NULL,
            attempt_id TEXT NOT NULL,
            action_kind TEXT NOT NULL,
            risk_tier TEXT NOT NULL,
            canonical_request_json TEXT NOT NULL,
            request_hash TEXT NOT NULL,
            adapter_name TEXT NOT NULL,
            adapter_version TEXT NOT NULL,
            adapter_fingerprint TEXT NOT NULL,
            approval_token_hash TEXT,
            state TEXT NOT NULL CHECK (state IN (
                'PREPARED','INTENT_RECORDED','DISPATCHED','RUNNING',
                'SUCCEEDED','FAILED','UNKNOWN',
                'RECONCILED_SUCCEEDED','RECONCILED_FAILED','CANCELLED_BEFORE_DISPATCH'
            )),
            lease_owner TEXT,
            lease_expires_at_ms INTEGER,
            attempt_count INTEGER NOT NULL DEFAULT 0,
            result_ref TEXT,
            error_detail TEXT,
            version INTEGER NOT NULL DEFAULT 1,
            created_at_ms INTEGER NOT NULL,
            dispatched_at_ms INTEGER,
            updated_at_ms INTEGER NOT NULL,
            FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT,
            FOREIGN KEY (step_id) REFERENCES kai_step(step_id) ON DELETE RESTRICT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS kai_budget_ledger (
            entry_id TEXT PRIMARY KEY,
            task_id TEXT NOT NULL,
            step_id TEXT,
            agent_id TEXT,
            model_id TEXT,
            provider_name TEXT,
            day_utc TEXT NOT NULL,
            unit TEXT NOT NULL CHECK (unit IN ('TOKENS','WALL_MS','TOOL_CALLS','WORKERS','RETRIES','REPLANS','BYTES','COST_MICROS')),
            reserved_amount INTEGER NOT NULL DEFAULT 0,
            consumed_amount INTEGER NOT NULL DEFAULT 0,
            usage_source TEXT NOT NULL CHECK (usage_source IN ('PROVIDER_REPORTED','LOCALLY_ESTIMATED','UNKNOWN')),
            ledger_state TEXT NOT NULL CHECK (ledger_state IN ('RESERVED','COMMITTED','RELEASED','EXHAUSTED')),
            operation_id TEXT,
            created_at_ms INTEGER NOT NULL,
            updated_at_ms INTEGER NOT NULL,
            FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS kai_evidence (
            evidence_id TEXT PRIMARY KEY,
            task_id TEXT NOT NULL,
            plan_revision INTEGER NOT NULL,
            step_id TEXT,
            criterion_id TEXT,
            evidence_type TEXT NOT NULL CHECK (evidence_type IN ('COMMAND','READBACK','DIFF','SOURCE_CHECK','RECEIPT','USER','NONE')),
            evidence_grade TEXT NOT NULL CHECK (evidence_grade IN ('ISOLATED','CI_RECEIPT','USER','STATIC')),
            passed INTEGER NOT NULL CHECK (passed IN (0,1)),
            source_identity TEXT NOT NULL,
            source_revision TEXT,
            check_id TEXT,
            check_version TEXT,
            check_definition_hash TEXT,
            operation_id TEXT,
            content_hash TEXT NOT NULL,
            bounded_metadata_json TEXT NOT NULL,
            retention_policy TEXT NOT NULL,
            created_at_ms INTEGER NOT NULL,
            FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT,
            FOREIGN KEY (step_id) REFERENCES kai_step(step_id) ON DELETE RESTRICT,
            FOREIGN KEY (operation_id) REFERENCES kai_action(operation_id) ON DELETE RESTRICT
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_kai_task_state ON kai_task(state, updated_at_ms)",
        "CREATE INDEX IF NOT EXISTS idx_kai_step_task_rev ON kai_step(task_id, plan_revision, order_index)",
        "CREATE INDEX IF NOT EXISTS idx_kai_action_task_state ON kai_action(task_id, state)",
        "CREATE INDEX IF NOT EXISTS idx_kai_budget_task_day ON kai_budget_ledger(task_id, day_utc, unit)",
        "CREATE INDEX IF NOT EXISTS idx_kai_evidence_task_crit ON kai_evidence(task_id, criterion_id)"
    )
    }

    /**
     * Runs PRAGMA integrity_check and PRAGMA foreign_key_check; throws if either fails.
     */
    private fun checkIntegrityAndForeignKeys(db: SQLiteDatabase, phase: String) {
        val integrityOk = db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
            cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
        }
        val fkViolationPresent = db.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
            cursor.moveToFirst()
        }
        if (!integrityOk || fkViolationPresent) {
            throw IllegalStateException("SQLite integrity/foreign-key check failed during $phase")
        }
    }

    /**
     * V1 -> V2 migration: adds kai_task, kai_plan, kai_step, kai_action, kai_budget_ledger,
     * kai_evidence plus indexes; upserts kai_meta (kai_schema_version = "2", migration_status = "clean_v2").
     * Never drops or alters existing v1 tables.
     */
    private fun migrateToV2(db: SQLiteDatabase) {
        checkIntegrityAndForeignKeys(db, "pre-migration")
        db.beginTransaction()
        try {
            V2_SCHEMA_STATEMENTS.forEach { db.execSQL(it) }
            upsertMeta(db, "kai_schema_version", KAI_SCHEMA_VERSION.toString())
            upsertMeta(db, "migration_status", "clean_v2")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        checkIntegrityAndForeignKeys(db, "post-migration")
    }
}
