package ru.mesh.minimal.data

import java.time.LocalDate
import java.time.LocalTime

internal object JsonParse {

    fun string(obj: org.json.JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.opt(key)
            val text = when (value) {
                is String -> value
                is Double -> if (value == Math.floor(value)) value.toLong().toString() else value.toString()
                is Number -> value.toString()
                else -> value.toString()
            }.trim()
            if (text.isNotEmpty() && text != "null") return text
        }
        return ""
    }

    fun double(obj: org.json.JSONObject, vararg keys: String): Double? {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.opt(key)
            val result = when (value) {
                is Number -> value.toDouble()
                is String -> value.replace(',', '.').trim().toDoubleOrNull()
                else -> null
            }
            if (result != null && !result.isNaN() && !result.isInfinite()) return result
        }
        return null
    }

    fun bool(obj: org.json.JSONObject, vararg keys: String): Boolean {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.opt(key)
            return when (value) {
                is Boolean -> value
                is Number -> value.toDouble() != 0.0
                is String -> value.trim().lowercase() in setOf("true", "1", "yes", "да")
                else -> false
            }
        }
        return false
    }

    fun array(obj: org.json.JSONObject, vararg keys: String): org.json.JSONArray {
        for (key in keys) {
            obj.optJSONArray(key)?.let { return it }
        }
        return org.json.JSONArray()
    }

    fun time(raw: String?): LocalTime? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val clean = text.take(8)
        val parts = clean.split(':')
        if (parts.size < 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    fun date(raw: String?): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (text.length < 10) return null
        return runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
    }

    fun personName(obj: org.json.JSONObject?, vararg prefixes: String): String {
        if (obj == null) return ""
        val prefix = prefixes.firstOrNull() ?: ""
        val last = obj.optString("${prefix}last_name").ifBlank { obj.optString("lastName") }
        val first = obj.optString("${prefix}first_name").ifBlank { obj.optString("firstName") }
        val middle = obj.optString("${prefix}middle_name").ifBlank { obj.optString("middleName") }
        return listOf(last, first, middle)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    fun teacher(obj: org.json.JSONObject?): String? {
        if (obj == null) return null
        val name = personName(obj)
        return name.ifBlank { null }
    }

    fun markValue(obj: org.json.JSONObject?): String? {
        if (obj == null) return null
        val value = string(obj, "value", "mark", "mark_value")
        return value.ifBlank { null }
    }
}
