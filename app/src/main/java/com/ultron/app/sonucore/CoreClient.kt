package com.ultron.app.sonucore

import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** One subtask of a Core task, as GET /v1/tasks/<id> reports it. */
data class CoreStep(val seq: Int, val kind: String, val agent: String, val title: String, val status: String, val attempts: Int, val error: String?)

/** A Core task with its progress and (when finished) its verified result. */
data class CoreTask(
    val id: String,
    val objective: String,
    val status: String,
    val error: String?,
    val steps: List<CoreStep>,
    val resultTitles: List<String> = emptyList(),
    val checksPassed: Int = 0,
    val checksTotal: Int = 0,
    val verifyLevel: String? = null,
) {
    val terminal get() = status in CoreRules.TERMINAL
}

enum class CoreErr {
    NOT_CONFIGURED, NOT_LOCAL, NOT_RUNNING, TIMEOUT, UNAUTHORIZED, NOT_FOUND, REJECTED, SERVER, BAD_RESPONSE
}

sealed interface CoreResult<out T> {
    data class Ok<T>(val value: T) : CoreResult<T>
    data class Err(val kind: CoreErr, val detail: String = "") : CoreResult<Nothing>
}

/** HTTP seam: the app uses [UrlCoreHttp]; tests can pass a fake. code < 0 = no HTTP answer (see the constants). */
fun interface CoreHttp {
    data class Resp(val code: Int, val body: String)
    fun request(method: String, url: String, headers: Map<String, String>, body: String?): Resp

    companion object {
        const val REFUSED = -1
        const val TIMEOUT = -2
        const val OTHER = -3
    }
}

class UrlCoreHttp(private val connectMs: Int = 3000, private val readMs: Int = 10000) : CoreHttp {
    override fun request(method: String, url: String, headers: Map<String, String>, body: String?): CoreHttp.Resp {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method; connectTimeout = connectMs; readTimeout = readMs; useCaches = false
                instanceFollowRedirects = false   // never follow a redirect away from localhost with the token
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (body != null) doOutput = true
            }
            if (body != null) conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            CoreHttp.Resp(code, text)
        } catch (e: ConnectException) {
            CoreHttp.Resp(CoreHttp.REFUSED, "")
        } catch (e: SocketTimeoutException) {
            CoreHttp.Resp(CoreHttp.TIMEOUT, "")
        } catch (e: Exception) {
            CoreHttp.Resp(CoreHttp.OTHER, e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }
}

/**
 * Talks to the SONU Core HTTP API (core/sonu/api.py). Blocking: call from a background thread.
 * Security: refuses any base URL that is not this phone (127.0.0.1 / localhost / ::1), so the bearer token can never be sent
 * to another machine; the token is read on each call from the encrypted store and is never logged or shown.
 */
class CoreClient(
    private val baseUrl: String,
    private val token: () -> String?,
    private val http: CoreHttp = UrlCoreHttp(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private fun call(method: String, path: String, body: String? = null, auth: Boolean = true): CoreResult<Any?> {
        val base = CoreRules.normalizeUrl(baseUrl) ?: return CoreResult.Err(CoreErr.NOT_LOCAL, baseUrl)
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"
        if (body != null) headers["Content-Type"] = "application/json; charset=utf-8"
        if (auth) {
            val t = token()?.takeIf { it.isNotBlank() } ?: return CoreResult.Err(CoreErr.NOT_CONFIGURED)
            headers["Authorization"] = "Bearer $t"
        }
        val r = http.request(method, base + path, headers, body)
        return when {
            r.code == CoreHttp.REFUSED -> CoreResult.Err(CoreErr.NOT_RUNNING)
            r.code == CoreHttp.TIMEOUT -> CoreResult.Err(CoreErr.TIMEOUT)
            r.code < 0 -> CoreResult.Err(CoreErr.NOT_RUNNING, r.body)
            r.code == 401 -> CoreResult.Err(CoreErr.UNAUTHORIZED)
            r.code == 404 -> CoreResult.Err(CoreErr.NOT_FOUND)
            r.code == 400 || r.code == 403 -> CoreResult.Err(CoreErr.REJECTED, errorText(r.body))
            r.code !in 200..299 -> CoreResult.Err(CoreErr.SERVER, "HTTP ${r.code}")
            else -> try { CoreResult.Ok(MiniJson.parse(r.body)) } catch (e: MiniJson.ParseError) { CoreResult.Err(CoreErr.BAD_RESPONSE, e.message ?: "") }
        }
    }

    private fun errorText(body: String) = try { (MiniJson.parse(body) as? Map<*, *>)?.str("error").orEmpty() } catch (_: Exception) { "" }.take(200)

    private inline fun <T> CoreResult<Any?>.map(f: (Any?) -> T?): CoreResult<T> = when (this) {
        is CoreResult.Err -> this
        is CoreResult.Ok -> f(value)?.let { CoreResult.Ok(it) } ?: CoreResult.Err(CoreErr.BAD_RESPONSE, "unexpected reply")
    }

    /** GET /v1/health (no token). Returns the round-trip time in ms. */
    fun health(): CoreResult<Long> {
        val start = clock()
        return call("GET", "/v1/health", auth = false).map { v -> if ((v as? Map<*, *>)?.get("ok") == true) clock() - start else null }
    }

    /** Creates the project if needed (Core treats an existing name as the same project) and returns its id. */
    fun ensureProject(name: String): CoreResult<String> =
        call("POST", "/v1/projects", MiniJson.write(mapOf("name" to name))).map { (it as? Map<*, *>)?.str("project_id") }

    fun projectCount(): CoreResult<Int> = call("GET", "/v1/projects").map { (it as? List<*>)?.size }

    /** POST /v1/objectives. The idempotency key makes a retried submit return the same task instead of a duplicate. */
    fun submit(project: String, objective: String, idempotencyKey: String): CoreResult<String> =
        call("POST", "/v1/objectives", MiniJson.write(mapOf("project" to project, "objective" to objective, "idempotency_key" to idempotencyKey)))
            .map { (it as? Map<*, *>)?.str("task_id")?.takeIf(CoreRules::validTaskId) }

    fun task(id: String): CoreResult<CoreTask> {
        if (!CoreRules.validTaskId(id)) return CoreResult.Err(CoreErr.REJECTED, "bad task id")
        return call("GET", "/v1/tasks/$id").map { (it as? Map<*, *>)?.let(CoreRules::parseTask) }
    }

    fun cancel(id: String): CoreResult<Boolean> {
        if (!CoreRules.validTaskId(id)) return CoreResult.Err(CoreErr.REJECTED, "bad task id")
        return call("POST", "/v1/tasks/$id/cancel", "{}").map { (it as? Map<*, *>)?.get("cancelled") as? Boolean }
    }

    /** Connection diagnostics, step by step: address, server up, token set, token accepted. */
    fun diagnose(): List<CoreRules.Check> {
        val out = ArrayList<CoreRules.Check>()
        val base = CoreRules.normalizeUrl(baseUrl)
        out += CoreRules.Check("Address is this phone only", base != null, base ?: "$baseUrl is not 127.0.0.1/localhost")
        if (base == null) return out
        when (val h = health()) {
            is CoreResult.Ok -> out += CoreRules.Check("Core is running", true, "answered in ${h.value} ms")
            is CoreResult.Err -> { out += CoreRules.Check("Core is running", false, CoreRules.errText(h.kind, false)); return out }
        }
        val hasToken = !token().isNullOrBlank()
        out += CoreRules.Check("Access token saved", hasToken, if (hasToken) "stored encrypted on this phone" else "paste SONU_API_TOKEN in Settings")
        if (!hasToken) return out
        when (val p = projectCount()) {
            is CoreResult.Ok -> out += CoreRules.Check("Token accepted", true, "${p.value} project(s) visible")
            is CoreResult.Err -> out += CoreRules.Check("Token accepted", false, CoreRules.errText(p.kind, false))
        }
        return out
    }
}
