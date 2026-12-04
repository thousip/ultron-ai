package com.ultron.app.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local memory as a small JSON file in ULTRON's private storage (not backed up: allowBackup=false).
 * Deviation from the plan (Room): a JSON file is enough for a few hundred notes and adds no dependency.
 */
class MemoryStore(context: Context) {
    private val file = com.ultron.app.security.PrivateFile(context.filesDir, "memory.json")   // Feature 18: encrypted

    @Synchronized fun all(): List<MemoryItem> = try {
        val text = file.read()
        if (text == null) emptyList() else {
            val arr = JSONArray(text)
            (0 until arr.length()).map { arr.getJSONObject(it) }.map { MemoryItem(it.getLong("id"), it.getString("text"), it.getLong("created")) }
        }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized private fun write(items: List<MemoryItem>): Boolean = try {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("id", it.id).put("text", it.text).put("created", it.created)) }
        file.write(arr.toString())
    } catch (e: Exception) {
        false
    }

    /** Adds and reads back. Returns the saved item only if it is really in the file. */
    @Synchronized fun add(text: String): MemoryItem? {
        val t = MemoryRules.clean(text)
        if (t.isBlank()) return null
        val now = System.currentTimeMillis()
        val items = all().filterNot { it.text.equals(t, ignoreCase = true) }.takeLast(MemoryRules.MAX_ITEMS - 1)
        val item = MemoryItem(now, t, now)
        return if (write(items + item) && all().any { it.id == item.id }) item else null
    }

    /** Deletes and verifies they are gone. Returns how many were removed. */
    @Synchronized fun delete(ids: Set<Long>): Int {
        val before = all()
        if (!write(before.filterNot { it.id in ids })) return 0
        val after = all()
        return before.size - after.size
    }

    @Synchronized fun clear(): Boolean { file.delete(); return all().isEmpty() }

    /** Feature 18: replaces one memory's text (keeps its id) and checks it was saved. */
    @Synchronized fun update(id: Long, text: String): MemoryItem? {
        val t = MemoryRules.clean(text)
        if (t.isBlank()) return null
        val items = all()
        val old = items.firstOrNull { it.id == id } ?: return null
        val item = old.copy(text = t)
        return if (write(items.map { if (it.id == id) item else it }) && all().any { it == item }) item else null
    }
}
