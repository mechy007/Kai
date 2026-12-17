package org.json

/**
 * Minimal clean-room `org.json` implementation for pure-JVM unit tests.
 *
 * On Android unit tests with `unitTests.isReturnDefaultValues = true`, the framework
 * `org.json.*` classes in `android.jar` are no-op stubs whose methods return `null` or `0`.
 * Putting this pure-Kotlin implementation in the `test` source set keeps production
 * Android builds using the platform `org.json` while allowing JVM unit tests to parse
 * and serialize JSON without Robolectric or extra Gradle dependencies.
 */
open class JSONException(message: String) : Exception(message)

open class JSONObject {

    companion object {
        @JvmField
        val NULL: Any = Any()
    }

    private val map = LinkedHashMap<String, Any?>()

    constructor()

    constructor(json: String) {
        val parsed = JsonParser(json).parseValue()
        if (parsed !is JSONObject) {
            throw JSONException("Value $parsed cannot be converted to JSONObject")
        }
        map.putAll(parsed.map)
    }

    constructor(source: Map<*, *>) {
        for ((k, v) in source) {
            if (k != null) {
                map[k.toString()] = wrap(v)
            }
        }
    }

    fun put(name: String, value: Any?): JSONObject {
        map[name] = wrap(value)
        return this
    }

    fun put(name: String, value: Int): JSONObject = put(name, value as Any?)
    fun put(name: String, value: Long): JSONObject = put(name, value as Any?)
    fun put(name: String, value: Double): JSONObject = put(name, value as Any?)
    fun put(name: String, value: Boolean): JSONObject = put(name, value as Any?)

    fun has(name: String): Boolean = map.containsKey(name)

    fun isNull(name: String): Boolean {
        val v = map[name]
        return v == null || v === NULL
    }

    fun keys(): Iterator<String> = map.keys.iterator()

    fun opt(name: String): Any? = map[name]

    fun optString(name: String): String = optString(name, "") ?: ""

    fun optString(name: String, fallback: String?): String? {
        val v = map[name]
        return if (v == null || v === NULL) fallback else v.toString()
    }

    fun optInt(name: String, fallback: Int = 0): Int {
        val v = map[name]
        return when (v) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull() ?: fallback
            else -> fallback
        }
    }

    fun optLong(name: String, fallback: Long = 0L): Long {
        val v = map[name]
        return when (v) {
            is Number -> v.toLong()
            is String -> v.toLongOrNull() ?: fallback
            else -> fallback
        }
    }

    fun optDouble(name: String, fallback: Double = Double.NaN): Double {
        val v = map[name]
        return when (v) {
            is Number -> v.toDouble()
            is String -> v.toDoubleOrNull() ?: fallback
            else -> fallback
        }
    }

    fun optBoolean(name: String, fallback: Boolean = false): Boolean {
        val v = map[name]
        return when (v) {
            is Boolean -> v
            is String -> when {
                v.equals("true", ignoreCase = true) -> true
                v.equals("false", ignoreCase = true) -> false
                else -> fallback
            }
            else -> fallback
        }
    }

    fun getBoolean(name: String): Boolean {
        val v = map[name]
        if (v is Boolean) return v
        if (v is String) {
            if (v.equals("true", ignoreCase = true)) return true
            if (v.equals("false", ignoreCase = true)) return false
        }
        throw JSONException("No boolean value for $name")
    }

    fun optJSONObject(name: String): JSONObject? = map[name] as? JSONObject

    fun optJSONArray(name: String): JSONArray? = map[name] as? JSONArray

    fun getJSONObject(name: String): JSONObject =
        optJSONObject(name) ?: throw JSONException("No JSONObject for $name")

    fun getJSONArray(name: String): JSONArray =
        optJSONArray(name) ?: throw JSONException("No JSONArray for $name")

    override fun toString(): String {
        val sb = StringBuilder("{")
        var first = true
        for ((k, v) in map) {
            if (!first) sb.append(',')
            first = false
            appendJsonString(sb, k)
            sb.append(':')
            appendJsonValue(sb, v)
        }
        sb.append('}')
        return sb.toString()
    }
}

open class JSONArray {

    private val list = ArrayList<Any?>()

    constructor()

    constructor(json: String) {
        val parsed = JsonParser(json).parseValue()
        if (parsed !is JSONArray) {
            throw JSONException("Value $parsed cannot be converted to JSONArray")
        }
        list.addAll(parsed.list)
    }

    constructor(collection: Collection<*>) {
        for (item in collection) {
            list.add(wrap(item))
        }
    }

    fun length(): Int = list.size

    fun put(value: Any?): JSONArray {
        list.add(wrap(value))
        return this
    }

    fun get(index: Int): Any {
        val v = list.getOrNull(index) ?: throw JSONException("Index $index out of bounds")
        return v
    }

    fun getJSONObject(index: Int): JSONObject =
        list.getOrNull(index) as? JSONObject
            ?: throw JSONException("Value at $index is not a JSONObject")

    fun getString(index: Int): String {
        val v = list.getOrNull(index)
        if (v == null || v === JSONObject.NULL) throw JSONException("No string at $index")
        return v.toString()
    }

    override fun toString(): String {
        val sb = StringBuilder("[")
        for (i in list.indices) {
            if (i > 0) sb.append(',')
            appendJsonValue(sb, list[i])
        }
        sb.append(']')
        return sb.toString()
    }
}

private fun wrap(value: Any?): Any? = when (value) {
    null -> JSONObject.NULL
    is JSONObject, is JSONArray, is String, is Boolean, is Int, is Long, is Double, is Float -> value
    is Number -> value
    is Map<*, *> -> JSONObject(value)
    is Collection<*> -> JSONArray(value)
    else -> value.toString()
}

private fun appendJsonValue(sb: StringBuilder, value: Any?) {
    when {
        value == null || value === JSONObject.NULL -> sb.append("null")
        value is JSONObject -> sb.append(value.toString())
        value is JSONArray -> sb.append(value.toString())
        value is Boolean || value is Number -> sb.append(value.toString())
        else -> appendJsonString(sb, value.toString())
    }
}

private fun appendJsonString(sb: StringBuilder, s: String) {
    sb.append('"')
    for (ch in s) {
        when (ch) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (ch.code < 0x20) {
                sb.append("\\u%04x".format(ch.code))
            } else {
                sb.append(ch)
            }
        }
    }
    sb.append('"')
}

private class JsonParser(private val input: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw JSONException("Unexpected end of JSON input")
        return when (val ch = input[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't', 'f' -> parseBoolean()
            'n' -> parseNull()
            '-', in '0'..'9' -> parseNumber()
            else -> throw JSONException("Unexpected character '$ch' at position $pos")
        }
    }

    private fun parseObject(): JSONObject {
        expect('{')
        val obj = JSONObject()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return obj
        }
        while (true) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            expect(':')
            val value = parseValue()
            obj.put(key, value)
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return obj
                }
                else -> throw JSONException("Expected ',' or '}' at position $pos")
            }
        }
    }

    private fun parseArray(): JSONArray {
        expect('[')
        val arr = JSONArray()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return arr
        }
        while (true) {
            arr.put(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return arr
                }
                else -> throw JSONException("Expected ',' or ']' at position $pos")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < input.length) {
            val ch = input[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= input.length) throw JSONException("Unterminated escape at $pos")
                    when (val esc = input[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > input.length) throw JSONException("Invalid unicode escape at $pos")
                            val code = input.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> throw JSONException("Invalid escape '\\$esc' at $pos")
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw JSONException("Unterminated string literal")
    }

    private fun parseBoolean(): Boolean {
        return if (input.startsWith("true", pos)) {
            pos += 4
            true
        } else if (input.startsWith("false", pos)) {
            pos += 5
            false
        } else {
            throw JSONException("Invalid boolean at $pos")
        }
    }

    private fun parseNull(): Any {
        if (input.startsWith("null", pos)) {
            pos += 4
            return JSONObject.NULL
        }
        throw JSONException("Invalid null literal at $pos")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (input[pos] == '-') pos++
        while (pos < input.length && input[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < input.length && input[pos] == '.') {
            isFloat = true
            pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        val raw = input.substring(start, pos)
        return if (isFloat) {
            raw.toDoubleOrNull() ?: throw JSONException("Invalid number '$raw'")
        } else {
            raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: throw JSONException("Invalid number '$raw'")
        }
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) pos++
    }

    private fun peek(): Char {
        if (pos >= input.length) throw JSONException("Unexpected end of JSON input")
        return input[pos]
    }

    private fun expect(expected: Char) {
        if (pos >= input.length || input[pos] != expected) {
            throw JSONException("Expected '$expected' at position $pos")
        }
        pos++
    }
}
