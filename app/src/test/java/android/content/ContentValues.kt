package android.content

/**
 * Minimal [ContentValues] substitute for pure-JVM unit tests.
 *
 * The Android framework's [ContentValues] is a stub on the JVM (all accessor methods return
 * defaults when `unitTests.isReturnDefaultValues = true`), making it impossible to extract
 * data after `put()`. This substitute actually stores key/value pairs so that
 * [FakeT1Db] can read them back.
 *
 * All `put` overloads use nullable boxed types (`Int?`, `Long?`, etc.) to match the
 * framework's Java signatures (`put(String, Integer)`, etc.) at both compile time and runtime.
 */
class ContentValues {

    private val map = HashMap<String, Any?>()

    fun put(key: String, value: String?) {
        map[key] = value
    }

    fun put(key: String, value: Int?) {
        map[key] = value
    }

    fun put(key: String, value: Long?) {
        map[key] = value
    }

    fun put(key: String, value: Boolean?) {
        map[key] = value
    }

    fun put(key: String, value: Float?) {
        map[key] = value
    }

    fun put(key: String, value: Double?) {
        map[key] = value
    }

    fun putNull(key: String) {
        map[key] = null
    }

    fun get(key: String): Any? = map[key]

    fun keySet(): Set<String> = map.keys

    fun valueSet(): Set<Map.Entry<String, Any?>> = map.entries
}
