package dev.kai.app.data

import android.content.ContentValues
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-memory fake [T1Db] for unit testing [T1SqliteStore] on the JVM without Robolectric or
 * a real SQLite database. Stores rows as column-name -> value maps per table.
 *
 * Note: `ContentValues.keySet()`/`valueSet()` return null on pure-JVM unit-test stubs
 * (`unitTests.isReturnDefaultValues = true`), so we read ContentValues' internal `mValues`
 * map via reflection instead of relying on the stubbed accessor methods.
 */
class FakeT1Db : T1Db {

    private val tables = mapOf(
        "kai_task" to ConcurrentHashMap<String, MutableMap<String, Any?>>(),
        "kai_plan" to ConcurrentHashMap<String, MutableMap<String, Any?>>(),
        "kai_step" to ConcurrentHashMap<String, MutableMap<String, Any?>>(),
        "kai_action" to ConcurrentHashMap<String, MutableMap<String, Any?>>(),
        "kai_budget_ledger" to ConcurrentHashMap<String, MutableMap<String, Any?>>(),
        "kai_evidence" to ConcurrentHashMap<String, MutableMap<String, Any?>>()
    )

    private val auditEvents = CopyOnWriteArrayList<KaiAuditEvent>()

    override fun <R> inTransaction(block: () -> R): R = block()

    override fun queryForList(sql: String, args: Array<String?>): List<Map<String, Any?>> {
        val table = extractTable(sql)
        val map = tables[table] ?: return emptyList()
        val matched = map.values.filter { row -> matchesWhere(row, sql, args) }

        val countAliasMatch = Regex("(?i)SELECT\\s+COUNT\\(\\*\\)\\s+AS\\s+(\\w+)\\s+FROM").find(sql)
        if (countAliasMatch != null) {
            val alias = countAliasMatch.groupValues[1]
            return listOf(mapOf(alias to matched.size))
        }

        val orderMatch = Regex("(?i)ORDER\\s+BY\\s+(\\w+)(?:\\s+(ASC|DESC))?").find(sql)
        if (orderMatch != null) {
            val col = orderMatch.groupValues[1]
            val desc = orderMatch.groupValues[2].equals("DESC", ignoreCase = true)
            return matched.sortedWith { a, b ->
                val cmp = compareValues(a[col], b[col])
                if (desc) -cmp else cmp
            }
        }
        return matched
    }

    private fun compareValues(a: Any?, b: Any?): Int {
        if (a == null && b == null) return 0
        if (a == null) return -1
        if (b == null) return 1
        if (a is Number && b is Number) {
            return a.toLong().compareTo(b.toLong())
        }
        return a.toString().compareTo(b.toString())
    }

    override fun update(
        table: String,
        values: ContentValues,
        whereClause: String?,
        whereArgs: Array<String?>
    ): Int {
        val map = tables[table] ?: return 0
        val updates = contentValuesToMap(values)
        var affected = 0
        for (entry in map.entries) {
            val row = entry.value
            if (matchesWhereClause(row, whereClause ?: "", whereArgs)) {
                for ((key, value) in updates) {
                    row[key] = value
                }
                affected++
            }
        }
        return affected
    }

    override fun insert(table: String, values: ContentValues): Long {
        val map = tables[table] ?: return -1L
        val idKey = when (table) {
            "kai_task" -> "task_id"
            "kai_plan" -> "plan_id"
            "kai_step" -> "step_id"
            "kai_action" -> "operation_id"
            "kai_budget_ledger" -> "entry_id"
            "kai_evidence" -> "evidence_id"
            else -> return -1L
        }
        val row = contentValuesToMap(values)
        val idValue = row[idKey]
        val id = idValue?.toString() ?: UUID.randomUUID().toString()
        map[id] = row.toMutableMap()
        return 1L
    }

    override fun execSQL(sql: String, bindArgs: Array<Any?>?) {
        // No-op for DDL/DML that doesn't return rows
    }

    override fun appendAuditEventInTx(eventType: String, rawPayloadJson: String): KaiAuditEvent {
        val event = KaiAuditEvent(
            seq = (auditEvents.size + 1).toLong(),
            eventId = "evt-${UUID.randomUUID()}",
            eventType = eventType,
            schemaVersion = 1,
            redactedPayloadJson = rawPayloadJson,
            payloadHash = dev.kai.app.t1.sha256Hex(rawPayloadJson),
            prevHash = auditEvents.lastOrNull()?.eventHash ?: "GENESIS",
            eventHash = dev.kai.app.t1.sha256Hex("${auditEvents.size + 1}$eventType"),
            utcTimeMs = System.currentTimeMillis()
        )
        auditEvents.add(event)
        return event
    }

    /** Expose stored rows for test assertions. */
    fun taskRows(): List<Map<String, Any?>> = tables["kai_task"]!!.values.toList()
    fun planRows(): List<Map<String, Any?>> = tables["kai_plan"]!!.values.toList()
    fun stepRows(): List<Map<String, Any?>> = tables["kai_step"]!!.values.toList()
    fun actionRows(): List<Map<String, Any?>> = tables["kai_action"]!!.values.toList()
    fun budgetRows(): List<Map<String, Any?>> = tables["kai_budget_ledger"]!!.values.toList()
    fun evidenceRows(): List<Map<String, Any?>> = tables["kai_evidence"]!!.values.toList()
    fun auditEventsList(): List<KaiAuditEvent> = auditEvents.toList()

    // ------------------------------------------------------------------
    // Internal: minimal SQL parsing
    // ------------------------------------------------------------------

    private fun extractTable(sql: String): String {
        val fromMatch = Regex("(?i)FROM\\s+(\\w+)").find(sql)
        return fromMatch?.groupValues?.get(1) ?: ""
    }

    private fun matchesWhere(
        row: Map<String, Any?>,
        sql: String,
        args: Array<String?>
    ): Boolean {
        val whereMatch = Regex("(?i)WHERE\\s+(.+?)(?:\\s+ORDER\\s+BY|\\s+LIMIT|$)").find(sql)
        if (whereMatch == null) return true
        val whereClause = whereMatch.groupValues[1]
        return matchesWhereClause(row, whereClause, args)
    }

    private fun matchesWhereClause(
        row: Map<String, Any?>,
        whereClause: String,
        args: Array<String?>
    ): Boolean {
        if (whereClause.isBlank()) return true
        val conditions = whereClause.split(" AND ").map { it.trim() }
        var argIndex = 0
        return conditions.all { cond ->
            val lower = cond.lowercase()
            when {
                lower.contains(" = ?") -> {
                    val col = cond.substringBefore(" = ?").trim()
                    val expected = args.getOrNull(argIndex).also { argIndex++ }
                    row[col]?.toString() == expected?.toString()
                }
                lower.contains(" != ?") -> {
                    val col = cond.substringBefore(" != ?").trim()
                    val expected = args.getOrNull(argIndex).also { argIndex++ }
                    row[col]?.toString() != expected?.toString()
                }
                lower.contains(" not in (") -> {
                    val col = cond.substringBefore(" NOT IN (").trim()
                    val values = cond.substringAfter(" NOT IN (").substringBefore(")").split(",").map { it.trim().removeSurrounding("'") }
                    val v = row[col]?.toString() ?: ""
                    v !in values
                }
                lower.contains(" in (") -> {
                    val col = cond.substringBefore(" IN (").trim()
                    val values = cond.substringAfter(" IN (").substringBefore(")").split(",").map { it.trim().removeSurrounding("'") }
                    val v = row[col]?.toString() ?: ""
                    v in values
                }
                else -> true
            }
        }
    }

    /**
     * Extracts key/value pairs from a [ContentValues]. On pure-JVM unit tests, the test source set
     * provides a working [ContentValues] substitute (see android/content/ContentValues.kt), so
     * `keySet()`/`get()` work correctly here.
     */
    private fun contentValuesToMap(values: ContentValues): Map<String, Any?> {
        val result = HashMap<String, Any?>()
        for (key in values.keySet()) {
            result[key] = values.get(key)
        }
        return result
    }
}
