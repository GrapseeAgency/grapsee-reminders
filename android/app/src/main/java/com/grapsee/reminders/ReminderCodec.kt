package com.grapsee.reminders

import org.json.JSONArray
import org.json.JSONObject

object ReminderCodec {
    const val empty = "{\"version\":1,\"reminders\":[]}"
    private const val maxSourceBytes = 1_000_000
    fun decode(raw: String): List<Reminder> {
        require(raw.toByteArray(Charsets.UTF_8).size <= maxSourceBytes)
        val root = JSONObject(raw)
        require(root.get("version") == 1)
        val array = root.getJSONArray("reminders")
        require(array.length() <= ReminderBook.limit)
        val rows = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val due = when (val value = item.get("dueEpochMs")) {
                JSONObject.NULL -> null
                is Int -> value.toLong()
                is Long -> value
                else -> error("Invalid timestamp")
            }
            Reminder(item.get("id") as String, item.get("title") as String, due, item.get("completed") as Boolean)
        }
        ReminderBook.validate(rows)
        return rows
    }
    fun encode(rows: List<Reminder>): String {
        ReminderBook.validate(rows)
        val array = JSONArray()
        rows.forEach { row ->
            array.put(JSONObject().put("id", row.id).put("title", row.title)
                .put("dueEpochMs", row.dueEpochMs ?: JSONObject.NULL).put("completed", row.completed))
        }
        return JSONObject().put("version", 1).put("reminders", array).toString()
    }
}
