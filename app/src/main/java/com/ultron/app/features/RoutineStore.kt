package com.ultron.app.features

import android.content.Context
import org.json.JSONObject

/** Saved voice routines (Feature 03): name → the words of the steps. Stored on this phone only. */
class RoutineStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("ultron_routines", Context.MODE_PRIVATE)

    fun all(): Map<String, String> = try {
        val o = JSONObject(p.getString("routines", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) { emptyMap() }

    private fun write(m: Map<String, String>): Boolean = p.edit().putString("routines", JSONObject(m).toString()).commit()

    fun save(name: String, steps: String): Boolean = write(all() + (name to steps)) && all()[name] == steps
    fun get(name: String): String? = all()[name]
    fun delete(name: String): Boolean = write(all() - name) && name !in all()
}
