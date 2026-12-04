package com.ultron.app.features

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Local project memory (Feature 08), in ULTRON's private storage only. */
class ProjectStore(ctx: Context) {
    private val file = File(ctx.filesDir, "projects.json")

    private fun items(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it) }
        .map { ProjectRules.Item(it.getString("text"), it.optBoolean("done"), it.optLong("time")) }
    private fun arr(l: List<ProjectRules.Item>) = JSONArray(l.takeLast(300).map { JSONObject().put("text", it.text).put("done", it.done).put("time", it.time) })

    @Synchronized fun all(): List<ProjectRules.Project> {
        val list = try {
            val a = JSONArray(file.readText())
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                ProjectRules.Project(it.getString("name"), items(it.optJSONArray("notes")), items(it.optJSONArray("tasks")),
                    items(it.optJSONArray("milestones")), it.optString("deadline").ifEmpty { null })
            }
        } catch (_: Exception) { emptyList() }
        val missing = ProjectRules.DEFAULTS.filter { d -> list.none { it.name.equals(d, true) } }.map { ProjectRules.Project(it) }
        return list + missing
    }

    @Synchronized fun save(all: List<ProjectRules.Project>): Boolean = try {
        val a = JSONArray(all.map { p ->
            JSONObject().put("name", p.name).put("notes", arr(p.notes)).put("tasks", arr(p.tasks)).put("milestones", arr(p.milestones))
                .put("deadline", p.deadline ?: "")
        })
        val tmp = File(file.parentFile, "projects.tmp"); tmp.writeText(a.toString()); tmp.renameTo(file)
    } catch (_: Exception) { false }

    /** Replaces one project (by name) and checks it was written. */
    @Synchronized fun put(p: ProjectRules.Project): Boolean {
        val rest = all().filterNot { it.name.equals(p.name, true) }
        return save(rest + p) && all().any { it == p }
    }
}
