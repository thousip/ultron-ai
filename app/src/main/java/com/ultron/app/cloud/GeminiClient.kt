package com.ultron.app.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Calls Google's Gemini API with YOUR key (free tier works). Sends only the current text. The key is never logged. */
class GeminiClient {
    sealed interface Result {
        data class Ok(val text: String) : Result
        data class Err(val message: String) : Result
    }

    suspend fun ask(text: String, key: String, model: String): Result = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(GeminiRequest.endpoint(model)).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 25_000
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", key)
            }
            conn.outputStream.use { it.write(GeminiRequest.body(text).toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val why = when (code) {
                    400 -> "the request was refused (${GeminiRequest.errorText(body)?.take(120) ?: "bad request"})"
                    401, 403 -> "the API key was rejected. Check it in Settings"
                    404 -> "model \"$model\" was not found. Check the model name in Settings"
                    429 -> "the free quota is used up for now. Try later"
                    else -> "Google answered with error $code"
                }
                return@withContext Result.Err(why)
            }
            val reply = GeminiRequest.replyText(body)?.let { GeminiRequest.clean(it) }
            if (reply.isNullOrBlank()) Result.Err("Gemini gave no answer (it may have been blocked by its safety filter)") else Result.Ok(reply)
        } catch (e: java.net.UnknownHostException) {
            Result.Err("no internet connection")
        } catch (e: java.net.SocketTimeoutException) {
            Result.Err("it took too long to answer")
        } catch (e: Exception) {
            Result.Err("connection failed (${e.javaClass.simpleName})")
        } finally {
            conn?.disconnect()
        }
    }
}
