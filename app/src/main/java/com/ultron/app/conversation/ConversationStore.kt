package com.ultron.app.conversation

import android.content.Context
import com.ultron.app.core.ChatMessage
import com.ultron.app.core.Role
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Conversation history, stored ONLY on the phone (app-private JSON file). Keeps the last 200 messages. */
class ConversationStore(context: Context) {
    private val file = File(context.filesDir, "conversation.json")

    fun load(): List<ChatMessage> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                ChatMessage(Role.valueOf(o.getString("r")), o.getString("t"), o.getLong("at"), o.optBoolean("te"), o.optBoolean("c"))
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun save(messages: List<ChatMessage>) {
        val arr = JSONArray()
        messages.takeLast(MAX).forEach {
            arr.put(JSONObject().put("r", it.role.name).put("t", it.text).put("at", it.time).put("te", it.telugu).put("c", it.cloud))
        }
        val tmp = File(file.path + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    /** Deletes the history file. Returns true only if it's really gone. */
    fun clear(): Boolean {
        file.delete()
        return !file.exists()
    }

    companion object { const val MAX = 200 }
}
