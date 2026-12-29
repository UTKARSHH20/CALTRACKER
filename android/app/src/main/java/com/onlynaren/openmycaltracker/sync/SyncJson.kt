package com.onlynaren.openmycaltracker.sync

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Stable JSON, so the engine's state can be written to disk, sent over the wire, and compared by
 * string equality in the tests.
 *
 * This is the Kotlin twin of `src/sync/json.ts`: object keys sorted, numbers printed without a
 * trailing `.0` and with at most six decimals. `shared/sync-merge-cases.json` is read by both
 * test suites, so the two implementations have to agree on what a record looks like.
 */
object SyncJson {

    fun canonical(value: Any?): String {
        if (value == null || value === JSONObject.NULL) return "null"
        return when (value) {
            is String -> quote(value)
            is Boolean -> if (value) "true" else "false"
            is Int -> value.toString()
            is Long -> value.toString()
            is Short -> value.toString()
            is Byte -> value.toString()
            is Double -> number(value)
            is Float -> number(value.toDouble())
            // The reference org.json (used by the JVM unit tests) parses numbers as BigDecimal;
            // Android's own org.json hands back Int/Long/Double. Normalise both to the same text.
            is java.math.BigDecimal -> number(value.toDouble())
            is java.math.BigInteger -> value.toString()
            is Number -> number(value.toDouble())
            is JSONObject -> objectCanonical(value)
            is JSONArray -> arrayCanonical(value)
            is Map<*, *> -> mapCanonical(value)
            is List<*> -> listCanonical(value)
            else -> throw IllegalArgumentException("cannot canonicalise a ${value.javaClass.name}")
        }
    }

    /** A JSON string literal. */
    fun quote(text: String): String {
        val sb = StringBuilder(text.length + 2)
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else ->
                    if (ch.toInt() < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", ch.toInt()))
                    } else {
                        sb.append(ch)
                    }
            }
        }
        return sb.append('"').toString()
    }

    private fun number(d: Double): String {
        if (d.isNaN() || d.isInfinite()) {
            throw IllegalArgumentException("cannot canonicalise a non-finite number")
        }
        if (d == Math.floor(d) && Math.abs(d) < 1e15) return d.toLong().toString()
        val text = String.format(Locale.ROOT, "%.6f", d).trimEnd('0').trimEnd('.')
        return if (text.isEmpty() || text == "-") "0" else text
    }

    private fun objectCanonical(obj: JSONObject): String {
        val keys = obj.keys().asSequence().toList().sorted()
        val sb = StringBuilder("{")
        var first = true
        for (key in keys) {
            val value = obj.opt(key) ?: continue
            if (!first) sb.append(',')
            first = false
            sb.append(quote(key)).append(':').append(canonical(value))
        }
        return sb.append('}').toString()
    }

    private fun arrayCanonical(array: JSONArray): String {
        val sb = StringBuilder("[")
        for (i in 0 until array.length()) {
            if (i > 0) sb.append(',')
            sb.append(canonical(array.opt(i)))
        }
        return sb.append(']').toString()
    }

    private fun mapCanonical(map: Map<*, *>): String {
        val entries = map.entries.map { it.key.toString() to it.value }.sortedBy { it.first }
        val sb = StringBuilder("{")
        var first = true
        for ((key, value) in entries) {
            if (!first) sb.append(',')
            first = false
            sb.append(quote(key)).append(':').append(canonical(value))
        }
        return sb.append('}').toString()
    }

    private fun listCanonical(list: List<*>): String {
        val sb = StringBuilder("[")
        list.forEachIndexed { index, item ->
            if (index > 0) sb.append(',')
            sb.append(canonical(item))
        }
        return sb.append(']').toString()
    }
}
