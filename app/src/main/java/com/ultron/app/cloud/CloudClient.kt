package com.ultron.app.cloud

import com.ultron.app.diag.DiagLog
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends ONE question (plus bounded conversation context, D18) along a route of providers/models with bounded retries.
 * Plain JVM code (blocking): call it from a background thread. The HTTP layer is swappable so the retry and
 * fallback behaviour is unit-tested with a fake server. Keys go only in request headers; never logged.
 */
class CloudClient(
    private val http: Http = UrlHttp(),
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
    private val now: () -> Long = { System.currentTimeMillis() },
    private val rnd: () -> Double = { Math.random() },
) {
    data class Resp(val code: Int, val body: String)

    interface Http {
        fun request(method: String, url: String, headers: Map<String, String>, body: String?, connectMs: Int, readMs: Int): Resp
    }

    sealed interface Result {
        data class Ok(val text: String, val via: String) : Result
        data class Err(val message: String, val code: Int) : Result
    }

    private fun headers(t: CloudTarget): Map<String, String> =
        if (t.kind.openAi) mapOf("Authorization" to "Bearer ${t.key}", "Content-Type" to "application/json; charset=utf-8")
        else mapOf("x-goog-api-key" to t.key, "Content-Type" to "application/json; charset=utf-8")

    private fun label(t: CloudTarget) = "${t.kind.label} · ${t.model}"

    /** Tries each target in order. Returns the first answer, or the most useful error. */
    fun ask(text: String, route: List<CloudTarget>, deadlineMs: Long = CloudPolicy.DEADLINE_MS, system: String = GeminiRequest.PERSONA, imageJpegB64: String? = null, history: List<ChatTurn> = emptyList()): Result {
        // Photos go only to Gemini (the backup providers' free models are text-only).
        val route = if (imageJpegB64 != null) route.filter { !it.kind.openAi } else route
        if (route.isEmpty()) return Result.Err(if (imageJpegB64 != null) "photos need a Gemini key" else "no cloud provider is set up", 0)
        val start = now()
        var last: Result.Err? = null
        var tried: CloudTarget? = null
        for (t in route) {
            val prev = tried
            if (prev != null) {
                val code = last?.code ?: 0
                val same = prev.kind == t.kind
                val go = if (same) CloudPolicy.tryOtherModel(code) else CloudPolicy.tryOtherProvider(code)
                if (!go) { if (same) continue else break }
                DiagLog.add(DiagLog.Cat.CLOUD, "Falling back to ${label(t)}")
            }
            tried = t
            var attempt = 0
            while (true) {
                val left = deadlineMs - (now() - start)
                if (left < 1500) return last ?: Result.Err(CloudPolicy.describe(CloudPolicy.TIMEOUT, null, t.kind.label, t.model), CloudPolicy.TIMEOUT)
                val r = once(text, t, minOf(CloudPolicy.CONNECT_MS.toLong(), left).toInt(), minOf(CloudPolicy.READ_MS.toLong(), left).toInt(), system, imageJpegB64, history)
                if (r is Result.Ok) return r
                last = r as Result.Err
                if (!CloudPolicy.retryable(r.code) || attempt >= CloudPolicy.MAX_RETRIES) break
                val wait = CloudPolicy.backoffMs(attempt, rnd())
                if (now() - start + wait + 1500 > deadlineMs) break
                DiagLog.add(DiagLog.Cat.CLOUD, "Retry ${attempt + 1} of ${CloudPolicy.MAX_RETRIES} in ${wait / 100 / 10.0} s")
                sleep(wait)
                attempt++
            }
        }
        return last ?: Result.Err("no answer", 0)
    }

    private fun once(text: String, t: CloudTarget, connectMs: Int, readMs: Int, system: String, image: String? = null, history: List<ChatTurn> = emptyList()): Result {
        val t0 = now()
        val url = if (t.kind.openAi) OpenAiRequest.endpoint(t.kind) else GeminiRequest.endpoint(t.model)
        val body = if (t.kind.openAi) OpenAiRequest.body(text, t.model, system, history) else GeminiRequest.body(text, t.model, system, image, history)
        val resp = http.request("POST", url, headers(t), body, connectMs, readMs)
        val ms = now() - t0
        if (resp.code !in 200..299) {
            val detail = if (resp.code > 0) GeminiRequest.errorText(resp.body)?.let { DiagLog.redact(it) } else null
            val status = GeminiRequest.stringValue(resp.body, "status")
            DiagLog.add(DiagLog.Cat.CLOUD, "${label(t)}: ${codeText(resp.code)}${status?.let { " $it" } ?: ""}${detail?.let { " \"${it.take(100)}\"" } ?: ""} (${ms} ms)")
            return Result.Err(CloudPolicy.describe(resp.code, detail, t.kind.label, t.model), resp.code)
        }
        val reply = if (t.kind.openAi) OpenAiRequest.replyText(resp.body) else GeminiRequest.replyText(resp.body)
        val finish = if (t.kind.openAi) OpenAiRequest.finishReason(resp.body) else GeminiRequest.finishReason(resp.body)
        val clean = reply?.let { GeminiRequest.clean(it) }
        if (clean.isNullOrBlank()) {
            val why = CloudPolicy.emptyReason(finish, if (t.kind.openAi) null else GeminiRequest.blockReason(resp.body))
            DiagLog.add(DiagLog.Cat.CLOUD, "${label(t)}: HTTP 200 but empty, finish=${finish ?: "-"} (${ms} ms)")
            // An empty answer from a length cut is worth one try on the fallback model.
            return Result.Err(why, if (finish == "MAX_TOKENS" || finish == "length") 503 else 200)
        }
        DiagLog.add(DiagLog.Cat.CLOUD, "${label(t)}: HTTP 200 OK, finish=${finish ?: "-"} (${ms} ms)")
        return Result.Ok(clean, label(t))
    }

    /** Live list of models your key can use (free-only for OpenRouter). */
    fun listModels(kind: ProviderKind, key: String): Pair<List<String>, String?> {
        val t = CloudTarget(kind, "-", key)
        val url = if (kind.openAi) OpenAiRequest.modelsEndpoint(kind) else kind.base + "/models?pageSize=200"
        val resp = http.request("GET", url, headers(t) - "Content-Type", null, CloudPolicy.CONNECT_MS, CloudPolicy.READ_MS)
        if (resp.code !in 200..299) {
            val detail = if (resp.code > 0) GeminiRequest.errorText(resp.body) else null
            DiagLog.add(DiagLog.Cat.CLOUD, "${kind.label} model list: ${codeText(resp.code)}")
            return emptyList<String>() to CloudPolicy.describe(resp.code, detail, kind.label, "-")
        }
        val all = if (kind.openAi) OpenAiRequest.parseModels(resp.body) else GeminiRequest.parseModels(resp.body)
        DiagLog.add(DiagLog.Cat.CLOUD, "${kind.label} model list: ${all.size} models")
        return Providers.freeOnly(kind, all).sorted() to null
    }

    private fun codeText(code: Int) = when (code) {
        CloudPolicy.NO_INTERNET -> "no internet"; CloudPolicy.TIMEOUT -> "timeout"; CloudPolicy.CONNECTION -> "connection failed"
        else -> "HTTP $code"
    }

    /** Real HTTP with java.net (no extra library). */
    class UrlHttp : Http {
        override fun request(method: String, url: String, headers: Map<String, String>, body: String?, connectMs: Int, readMs: Int): Resp {
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method; connectTimeout = connectMs; readTimeout = readMs; useCaches = false
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (body != null) doOutput = true
                }
                if (body != null) conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                Resp(code, text)
            } catch (e: java.net.UnknownHostException) {
                Resp(CloudPolicy.NO_INTERNET, "")
            } catch (e: java.net.SocketTimeoutException) {
                Resp(CloudPolicy.TIMEOUT, "")
            } catch (e: Exception) {
                Resp(CloudPolicy.CONNECTION, "")
            } finally {
                conn?.disconnect()
            }
        }
    }
}
