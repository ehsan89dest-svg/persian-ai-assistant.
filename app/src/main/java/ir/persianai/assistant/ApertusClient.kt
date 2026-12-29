package ir.persianai.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * OpenAI-compatible client for Public AI Gateway, using Apertus only.
 * The API token is encrypted with an Android Keystore AES key and never
 * written into source code, BuildConfig, logs, or GitHub.
 */
class ApertusClient(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("apertus_settings", Context.MODE_PRIVATE)

    companion object {
        const val ENDPOINT = "https://api.publicai.co/v1/chat/completions"
        const val MODEL = "swiss-ai/apertus-v1.5-8b"
        private const val KEY_ALIAS = "PersianAssistantApertusKeyV1"
        private const val PREF_TOKEN = "encrypted_api_token"
        private const val SYSTEM_PROMPT =
            "تو دستیار هوشمند فارسی هستی. همیشه با فارسی روان، محترمانه و روشن پاسخ بده. " +
            "اگر کاربر فارسی می‌نویسد، فقط فارسی جواب بده. پاسخ‌ها را کاربردی و دقیق نگه دار. " +
            "برای اطلاعات نامطمئن قطعیت نساز. تو مستقیماً به تنظیمات یا سخت‌افزار گوشی دسترسی نداری؛ " +
            "برای اجرای فرمان‌های گوشی، برنامهٔ اندروید از مسیرهای امن و مجوزهای خود سیستم استفاده می‌کند."
    }

    fun hasApiKey(): Boolean = !readApiKey().isNullOrBlank()

    fun saveApiKey(rawKey: String): Boolean {
        val token = rawKey.trim()
        if (token.length < 20) return false
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val packed = cipher.iv + encrypted
            prefs.edit().putString(PREF_TOKEN, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearApiKey() {
        prefs.edit().remove(PREF_TOKEN).apply()
    }

    private fun readApiKey(): String? {
        val stored = prefs.getString(PREF_TOKEN, null) ?: return null
        return try {
            val packed = Base64.decode(stored, Base64.NO_WRAP)
            if (packed.size <= 12) return null
            val iv = packed.copyOfRange(0, 12)
            val encrypted = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    suspend fun reply(history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        val token = readApiKey()
            ?: throw IllegalStateException("کلید اتصال Apertus ثبت نشده است. از دکمهٔ اتصال هوش مصنوعی استفاده کن.")

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        history.takeLast(12).forEach { (role, text) ->
            if ((role == "user" || role == "assistant") && text.isNotBlank()) {
                messages.put(JSONObject().put("role", role).put("content", text))
            }
        }

        val body = JSONObject()
            .put("model", MODEL)
            .put("messages", messages)
            .put("temperature", 0.55)
            .put("max_tokens", 900)
            .put("stream", false)

        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 75_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "PersianAssistantAndroid/1.2")

            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(body.toString())
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                val message = when (code) {
                    401, 403 -> "کلید دسترسی Apertus پذیرفته نشد. کلید را در بخش اتصال هوش مصنوعی بررسی کن."
                    402 -> "اعتبار استفاده از سرویس تمام شده است. وضعیت اعتبار را در حساب سرویس بررسی کن."
                    429 -> "درخواست‌ها موقتاً زیاد شده‌اند. کمی بعد دوباره امتحان کن."
                    in 500..599 -> "سرویس هوش مصنوعی موقتاً پاسخ‌گو نیست. بعداً دوباره امتحان کن."
                    else -> "ارتباط با سرویس هوش مصنوعی برقرار نشد (کد $code)."
                }
                throw IOException(message)
            }

            val json = JSONObject(responseText)
            val choices = json.optJSONArray("choices")
                ?: throw IOException("پاسخ سرویس ساختار معتبری نداشت.")
            val answer = choices.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (answer.isBlank() || answer == "null") {
                throw IOException("پاسخ خالی از سرویس دریافت شد. دوباره تلاش کن.")
            }
            answer
        } finally {
            connection.disconnect()
        }
    }
}
