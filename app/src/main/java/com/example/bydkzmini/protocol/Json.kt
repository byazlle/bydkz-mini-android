package com.example.bydkzmini.protocol

import org.json.JSONArray
import org.json.JSONObject

typealias JsonObject = LinkedHashMap<String, Any?>

/** 保序 JSON 序列化：字段顺序与 JS 的 Object.assign / 字面量顺序一致，checkcode 才对得上。 */
object Json {
    fun stringify(value: Any?): String = when (value) {
        null -> "null"
        is String -> quote(value)
        is Number, is Boolean -> value.toString()
        is Map<*, *> -> {
            val parts = value.entries.map { (k, v) -> quote(k.toString()) + ":" + stringify(v) }
            "{" + parts.joinToString(",") + "}"
        }
        is Iterable<*> -> "[" + value.joinToString(",") { stringify(it) } + "]"
        is Array<*> -> "[" + value.joinToString(",") { stringify(it) } + "]"
        else -> quote(value.toString())
    }

    private fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun parseObject(text: String): JsonObject {
        val obj = JSONObject(text)
        val out = JsonObject()
        obj.keys().forEach { key -> out[key] = fromJson(obj.get(key)) }
        return out
    }

    fun parseArray(text: String): List<JsonObject> {
        val arr = JSONArray(text)
        return (0 until arr.length()).map { parseObject(arr.getJSONObject(it).toString()) }
    }

    private fun fromJson(v: Any?): Any? = when (v) {
        is JSONObject -> {
            val out = JsonObject()
            v.keys().forEach { key -> out[key] = fromJson(v.get(key)) }
            out
        }
        is JSONArray -> (0 until v.length()).map { fromJson(v.get(it)) }
        JSONObject.NULL -> null
        else -> v
    }

    fun str(v: Any?): String = v?.toString() ?: ""
    fun num(v: Any?): Double = when (v) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: 0.0
        else -> 0.0
    }
}
