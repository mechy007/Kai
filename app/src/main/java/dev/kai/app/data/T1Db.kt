package dev.kai.app.data

import android.content.ContentValues

/**
 * Injectable database seam for [T1SqliteStore] (§2.6, §9.1–9.8).
 *
 * The real Android implementation backs this with `KaiSqliteOpenHelper` (`KaiSqliteT1Db`);
 * unit tests use an in-memory fake (`FakeT1Db`) so CRUD, optimistic `version` checks, and
 * startup crash recovery can be exercised on the JVM without Robolectric or a real SQLite.
 *
 * All mutating operations run inside a short transaction and append an audit event via
 * [appendAuditEventInTx] in the same transaction.
 */
interface T1Db {

    /** Runs [block] inside one short SQLite transaction; commits on success, rolls back on exception. */
    fun <R> inTransaction(block: () -> R): R

    /** Executes a SELECT and returns rows as column-name -> value maps. */
    fun queryForList(sql: String, args: Array<String?>): List<Map<String, Any?>>

    /** Updates rows, returning the number of affected rows. */
    fun update(table: String, values: ContentValues, whereClause: String?, whereArgs: Array<String?>): Int

    /** Inserts a row, returning the new rowId. */
    fun insert(table: String, values: ContentValues): Long

    /** Executes a non-SELECT statement. */
    fun execSQL(sql: String, bindArgs: Array<Any?>?)

    /** Appends an audit event inside the current transaction (hash-chained via KaiIntegrity). */
    fun appendAuditEventInTx(eventType: String, rawPayloadJson: String): KaiAuditEvent
}
