package ir.persianai.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Client for the user's existing Bale AI Flask service.
 * Same-phone Termux is the default. Remote servers must use HTTPS.
 * No API key is requested, stored, or embedded in the APK.
 */
class BaleAiClient(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("bale_server", Context.MODE_PRIVATE)

    companion object {
        const val DEFAULT_BASE_URL = "http://localhost:5000"
        private const val PREF_BASE_URL = "base_url"
    }

    fun address(): String = prefs.getString(PREF_BASE_URL, null) ?: DEFAULT_BASE_URL

    fun saveAddress(raw: String): Boolean {
        val value = raw.trim().trimEnd('/')
        val uri = try { URI(value) } catch (_: Exception) { return false }
        val host = uri.host?.lowercase() ?: return false
        val localHttp = uri.scheme.equals("http", true) &&
            (host == "localhost" || host == "127.0.0.1")
        val secureHttps = uri.scheme.equals("https", true)
        if (!localHttp && !secureHttps) return false
        if (uri.userInfo != null || uri.query != null || uri.fragment != null) return false
        if (uri.path.isNotBlank() && uri.path != "/") return false
        prefs.edit().putString(PREF_BASE_URL, value).apply()
        return true
    }

    fun resetAddress() {
        prefs.edit().remove(PREF_BASE_URL).apply()
    }

    suspend fun healthCheck(): String = withContext(Dispatchers.IO) {
        val connection = openConnection("${address()}/api/health")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("سرور Bale AI پاسخ نداد (کد $code).")
            val body = readBody(connection)
            val json = try { JSONObject(body) } catch (_: Exception) { null }
            if (json != null && json.has("ok") && !json.optBoolean("ok", false)) {
                throw IOException("سرور اجرا شده، اما وضعیت سلامت آن ناموفق است.")
            }
            "اتصال به سرور Bale AI برقرار است."
        } catch (error: Exception) {
            throw IOException(userFriendlyError(error), error)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun reply(history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        val userText = history.lastOrNull { it.first == "user" }?.second?.trim().orEmpty()
        if (userText.isBlank()) throw IOException("متن پرسش خالی است.")

        val messages = JSONArray()
        history.takeLast(12).forEach { (role, text) ->
            if ((role == "user" || role == "assistant") && text.isNotBlank()) {
                messages.put(JSONObject().put("role", role).put("content", text))
            }
        }

        // Include common Flask field names so both existing endpoints can accept the request.
        val payload = JSONObject()
            .put("message", userText)
            .put("text", userText)
            .put("prompt", userText)
            .put("history", messages)
            .put("messages", messages)
            .put("system_prompt", "تو دستیار گفت‌وگویی فارسی هستی. با لحنی طبیعی، گرم و محترمانه پاسخ بده؛ زمینه گفت‌وگو را حفظ کن، در صورت ابهام سؤال کوتاه بپرس و هرگز ادعا نکن عملی را روی گوشی انجام داده‌ای مگر برنامه نتیجه آن را تأیید کرده باشد.")
            .put("instructions", "پاسخ‌ها را به فارسی روان و متناسب با زمینه مکالمه ارائه کن.")

        val endpoints = listOf("/api/assistant", "/api/chat")
        var lastFailure: Exception? = null

        for (path in endpoints) {
            val connection = openConnection(address() + path)
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 75000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Accept", "application/json, text/plain")
                connection.setRequestProperty("User-Agent", "PersianAI-Android/2.0")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString()) }

                val code = connection.responseCode
                val response = readBody(connection)
                if (code in 200..299) {
                    val answer = extractAnswer(response)
                    if (!answer.isNullOrBlank()) return@withContext answer
                    lastFailure = IOException("سرور پاسخ داد، اما متن پاسخ در قالب شناخته‌شده نبود.")
                } else {
                    lastFailure = IOException("درخواست به $path ناموفق بود (کد $code).")
                    // Try the alternate existing route only when this route is absent or rejects the schema.
                    if (code !in listOf(400, 404, 405, 422)) break
                }
            } catch (error: Exception) {
                lastFailure = error
                if (error !is IOException || !error.message.orEmpty().contains("کد")) break
            } finally {
                connection.disconnect()
            }
        }

        throw IOException(userFriendlyError(lastFailure ?: IOException("پاسخی دریافت نشد.")), lastFailure)
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
        }

    private fun readBody(connection: HttpURLConnection): String {
        val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    private fun extractAnswer(body: String): String? {
        val trimmed = body.trim()
        if (trimmed.isBlank()) return null
        val json = try { JSONObject(trimmed) } catch (_: Exception) { null }
        if (json == null) return trimmed

        fun fromObject(obj: JSONObject, depth: Int = 0): String? {
            if (depth > 4) return null
            val keys = listOf("reply", "response", "answer", "text", "output", "content", "result", "data")
            for (key in keys) {
                val value = obj.opt(key) ?: continue
                when (value) {
                    is String -> if (value.isNotBlank() && value != "null") return value.trim()
                    is JSONObject -> fromObject(value, depth + 1)?.let { return it }
                    is JSONArray -> {
                        for (index in 0 until value.length()) {
                            val item = value.optJSONObject(index)
                            if (item != null) fromObject(item, depth + 1)?.let { return it }
                        }
                    }
                }
            }
            val choices = obj.optJSONArray("choices")
            val first = choices?.optJSONObject(0)
            val message = first?.optJSONObject("message")
            val content = message?.optString("content").orEmpty()
            if (content.isNotBlank() && content != "null") return content.trim()
            return null
        }

        return fromObject(json)
    }

    private fun userFriendlyError(error: Exception): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("Unable to resolve host", true) ||
                message.contains("Failed to connect", true) ||
                message.contains("Connection refused", true) ||
                message.contains("failed to connect", true) ->
                "به سرور Bale AI وصل نشدم. بررسی کن Flask در Termux اجرا باشد و روی پورت ۵۰۰۰ گوش کند."
            message.contains("timeout", true) ->
                "پاسخ سرور دیر رسید. اینترنت یا وضعیت مدل Apertus را بررسی کن و دوباره تلاش کن."
            message.contains("cleartext", true) ->
                "اتصال محلی مجاز نیست. برای سرور همین گوشی از localhost استفاده کن؛ سرور راه دور باید HTTPS داشته باشد."
            message.contains("کد ") -> message
            else -> message.ifBlank { "ارتباط با Bale AI ناموفق بود. وضعیت سرور را بررسی کن." }
        }
    }
}
