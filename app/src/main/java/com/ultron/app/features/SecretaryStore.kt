package com.ultron.app.features

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Reminders and lists (Feature 05), in ULTRON's private storage on this phone only. */
class SecretaryStore(ctx: Context) {
    private val file = File(ctx.filesDir, "secretary.json")

    @Synchronized private fun read(): JSONObject = try { JSONObject(file.readText()) } catch (_: Exception) { JSONObject() }
    @Synchronized private fun write(o: JSONObject): Boolean = try {
        val tmp = File(file.parentFile, "secretary.tmp"); tmp.writeText(o.toString()); tmp.renameTo(file)
    } catch (_: Exception) { false }

    @Synchronized fun reminders(): List<SecretaryRules.Reminder> {
        val a = read().optJSONArray("reminders") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { SecretaryRules.Reminder(it.getLong("id"), it.getString("text"), it.getLong("at"), it.optBoolean("done")) }
    }

    @Synchronized fun saveReminders(list: List<SecretaryRules.Reminder>): Boolean {
        val o = read()
        o.put("reminders", JSONArray(list.takeLast(200).map { JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("done", it.done) }))
        return write(o)
    }

    @Synchronized fun addReminder(r: SecretaryRules.Reminder): Boolean = saveReminders(reminders() + r) && reminders().any { it.id == r.id }

    @Synchronized fun markDone(id: Long) { saveReminders(reminders().map { if (it.id == id) it.copy(done = true) else it }) }

    @Synchronized fun list(name: String): List<String> {
        val a = read().optJSONObject("lists")?.optJSONArray(name) ?: return emptyList()
        return (0 until a.length()).map { a.getString(it) }
    }

    @Synchronized fun lists(): List<String> = read().optJSONObject("lists")?.keys()?.asSequence()?.toList().orEmpty()

    @Synchronized fun setList(name: String, items: List<String>): Boolean {
        val o = read()
        val lists = o.optJSONObject("lists") ?: JSONObject()
        if (items.isEmpty()) lists.remove(name) else lists.put(name, JSONArray(items.take(200)))
        o.put("lists", lists)
        return write(o) && list(name) == items.take(200)
    }
}
