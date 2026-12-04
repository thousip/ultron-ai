package com.ultron.app.panels

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Tasks ULTRON started (alarms, timers, calendar events), in a small private JSON file. Last 30 kept. */
class TaskStore(context: Context) {
    private val file = File(context.filesDir, "tasks.json")

    @Synchronized fun all(): List<TaskItem> = try {
        if (!file.exists()) emptyList() else JSONArray(file.readText()).let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                TaskItem(it.getLong("id"), it.getString("kind"), it.getString("text"), it.getLong("created"), it.optLong("endsAt"), it.optBoolean("verified"))
            }
        }
    } catch (e: Exception) { emptyList() }

    @Synchronized fun add(t: TaskItem) {
        val a = JSONArray()
        (all() + t).takeLast(30).forEach {
            a.put(JSONObject().put("id", it.id).put("kind", it.kind).put("text", it.text).put("created", it.created).put("endsAt", it.endsAt).put("verified", it.verified))
        }
        try { file.writeText(a.toString()) } catch (_: Exception) {}
    }

    @Synchronized fun clear() { file.delete() }
}
