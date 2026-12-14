package com.ultron.app.sonucore

import android.content.Context
import com.ultron.app.cloud.SecretStore
import com.ultron.app.security.PrivateFile

/**
 * Android storage for the bridge: the task history (encrypted file in ULTRON's private storage, so tasks survive app
 * restarts and phone reboots) and the SONU_API_TOKEN (AES-GCM with an Android Keystore key, via [SecretStore]).
 */
class CoreStore(ctx: Context) {
    private val file = PrivateFile(ctx.filesDir, "sonu_core_tasks.json")
    private val secrets = SecretStore(ctx)

    @Synchronized fun load(): List<CoreRules.Entry> = CoreRules.decode(file.read())
    @Synchronized fun save(list: List<CoreRules.Entry>): Boolean = file.write(CoreRules.encode(list))

    fun hasToken() = secrets.hasKey(TOKEN)
    fun token(): String? = secrets.load(TOKEN)
    fun saveToken(t: String) = secrets.save(t.trim(), TOKEN)
    fun deleteToken() = secrets.delete(TOKEN)

    companion object { private const val TOKEN = "sonu_core_token" }
}
