package dev.kai.app.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/**
 * Real Android-backed [T1Db] implementation over [KaiSqliteOpenHelper].
 *
 * Used by production code (`MainActivity`). Unit tests use [FakeT1Db] instead so the store
 * can be exercised on the pure-JVM unit-test source set.
 */
class KaiSqliteT1Db(private val dbHelper: KaiSqliteOpenHelper) : T1Db {

    override fun <R> inTransaction(block: () -> R): R {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val result = block()
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    override fun queryForList(sql: String, args: Array<String?>): List<Map<String, Any?>> {
        val db = dbHelper.readableDatabase
        return db.rawQuery(sql, args).use { cursor ->
            val columns = cursor.columnNames
            buildList {
                while (cursor.moveToNext()) {
                    val row = mutableMapOf<String, Any?>()
                    for (column in columns) {
                        row[column] = cursorValue(cursor, column)
                    }
                    add(row)
                }
            }
        }
    }

    override fun update(table: String, values: ContentValues, whereClause: String?, whereArgs: Array<String?>): Int {
        return dbHelper.writableDatabase.update(table, values, whereClause, whereArgs)
    }

    override fun insert(table: String, values: ContentValues): Long {
        return dbHelper.writableDatabase.insertOrThrow(table, null, values)
    }

    @Suppress("UNCHECKED_CAST")
    override fun execSQL(sql: String, bindArgs: Array<Any?>?) {
        // SQLiteDatabase.execSQL(String, Object[]) is typed Array<Any!> on the JVM;
        // our seam uses nullable elements, so cast at the boundary.
        if (bindArgs == null) {
            dbHelper.writableDatabase.execSQL(sql)
        } else {
            dbHelper.writableDatabase.execSQL(sql, bindArgs as Array<Any>)
        }
    }

    override fun appendAuditEventInTx(eventType: String, rawPayloadJson: String): KaiAuditEvent {
        return dbHelper.appendAuditEventInTx(dbHelper.writableDatabase, eventType, rawPayloadJson)
    }

    private fun cursorValue(cursor: Cursor, column: String): Any? {
        val index = cursor.getColumnIndex(column)
        if (index == -1 || cursor.isNull(index)) return null
        return when (cursor.getType(index)) {
            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
            Cursor.FIELD_TYPE_STRING -> cursor.getString(index)
            Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(index)
            else -> null
        }
    }
}
