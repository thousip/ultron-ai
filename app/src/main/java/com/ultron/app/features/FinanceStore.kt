package com.ultron.app.features

import android.content.Context
import com.ultron.app.security.PrivateFile
import org.json.JSONArray
import org.json.JSONObject

/** Feature 14: your money notebook, ENCRYPTED in ULTRON's private storage. Never sent anywhere. */
class FinanceStore(ctx: Context) {
    private val file = PrivateFile(ctx.filesDir, "finance.json")

    private fun read(): JSONObject = try { JSONObject(file.read() ?: "{}") } catch (_: Exception) { JSONObject() }

    @Synchronized fun entries(): List<FinanceRules.Entry> {
        val a = read().optJSONArray("entries") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            FinanceRules.Entry(it.getLong("id"), it.getLong("amount"), it.getString("category"), it.optString("note"), it.optBoolean("income"), it.getLong("time"))
        }
    }

    @Synchronized fun budgets(): Map<String, Long> {
        val o = read().optJSONObject("budgets") ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.getLong(it) }
    }

    @Synchronized private fun save(entries: List<FinanceRules.Entry>, budgets: Map<String, Long>): Boolean {
        val o = JSONObject()
        o.put("entries", JSONArray(entries.takeLast(5000).map {
            JSONObject().put("id", it.id).put("amount", it.amount).put("category", it.category).put("note", it.note).put("income", it.income).put("time", it.time)
        }))
        o.put("budgets", JSONObject(budgets))
        return file.write(o.toString())
    }

    /** Adds and reads back. */
    @Synchronized fun add(e: FinanceRules.Entry): Boolean = save(entries() + e, budgets()) && entries().any { it.id == e.id }

    @Synchronized fun setBudget(category: String, amount: Long): Boolean = save(entries(), budgets() + (category to amount)) && budgets()[category] == amount

    /** Removes the newest entry; returns it, or null. */
    @Synchronized fun removeLast(): FinanceRules.Entry? {
        val all = entries(); val last = all.maxByOrNull { it.id } ?: return null
        return if (save(all - last, budgets()) && entries().none { it.id == last.id }) last else null
    }
}
