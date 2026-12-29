package ir.persianai.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Bale AI Flask client. Address is configured on the device, never hardcoded as a secret. */
class BaleAiClient(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("bale_server", Context.MODE_PRIVATE)

    fun address(): String = prefs.getString("base_url", "").orEmpty()
    fun hasAddress(): Boolean = address().isNotBlank()

    fun saveAddress(raw: String): Boolean {
        val value = raw.trim().trimEnd('/')
        if (!value.startsWith("https://")) return false
        val uri = try { java.net.URI(value) } catch (_: Exception) { return false }
        if (uri.host.isNullOrBlank() || uri.userInfo != null || uri.query != null || uri.fragment != null) return false
        prefs.edit().putString("base_url", value).apply()
        return true
    }

    suspend fun reply(history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        val base = address()
        require(base.isNotBlank()) { "نشانی امن سرور Bale AI هنوز تنظیم نشده است." }
        val messages = JSONArray()
        history.takeLast(12).forEach { (role, text) ->
            if ((role == "user" || role == "assistant") && text.isNotBlank()) {
                messages.put(JSONObject().put("role", role).put("content", text))
            }
        }
        val last = history.lastOrNull { it.first == "user" }?.second.orEmpty()
        val payload = JSONObject().put("message", last).put("history", messages)
        val conn = URL("$base/api/assistant").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 75000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString()) }
            val code = conn.responseCode
            if (code !in 200..299) error("سرور Bale AI پاسخ نداد (کد $code).")
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val answer = listOf("reply", "response", "answer", "text")
                .map { json.optString(it, "") }.firstOrNull { it.isNotBlank() && it != "null" }
            answer ?: error("پاسخ سرور Bale AI قابل خواندن نبود.")
        } finally { conn.disconnect() }
    }
}
