package ir.persianai.assistant

import android.content.Context
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Local-only conversational inference. No token, account, or Termux required. */
class BaleAiClient(context: Context) {
    private val appContext = context.applicationContext
    private val model = File(appContext.filesDir, "qwen3-0.6b-v1.litertlm")
    private val lock = Mutex()
    private var engine: Engine? = null

    companion object {
        const val DEFAULT_BASE_URL = "آفلاین روی گوشی"
        private const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/e6687177e00897731e7716267eebd4eba0dde7c2/Qwen3-0.6B.litertlm"
        private const val MODEL_SHA256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
        private const val MODEL_BYTES = 613722264L
    }

    fun address(): String = DEFAULT_BASE_URL
    fun saveAddress(raw: String): Boolean = false
    fun resetAddress() {}

    suspend fun healthCheck(): String = withContext(Dispatchers.IO) {
        if (engine != null) "هوش مصنوعی آفلاین آماده است"
        else if (model.isFile && model.length() == MODEL_BYTES) "مدل روی گوشی موجود است؛ با اولین پیام راه‌اندازی می‌شود"
        else "مدل آفلاین: با اولین پرسش، فایل ۶۱۴ مگابایتی دریافت می‌شود"
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun verify(file: File): Boolean {
        if (!file.isFile || file.length() != MODEL_BYTES) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return hex(digest.digest()) == MODEL_SHA256
    }

    private fun ensureModel() {
        if (verify(model)) return
        model.delete()
        val tmp = File(appContext.filesDir, "qwen3-0.6b-v1.part")
        tmp.delete()
        var conn: HttpURLConnection? = null
        try {
            conn = URL(MODEL_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 30_000
            conn.readTimeout = 90_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept-Encoding", "identity")
            if (conn.responseCode !in 200..299) error("دریافت مدل ناموفق بود: HTTP ${conn.responseCode}")
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.buffered().use { input ->
                tmp.outputStream().buffered().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MODEL_BYTES) error("اندازه فایل مدل نامعتبر است")
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            }
            if (tmp.length() != MODEL_BYTES || hex(digest.digest()) != MODEL_SHA256) {
                error("سلامت فایل مدل تأیید نشد؛ دوباره تلاش کن.")
            }
            if (!tmp.renameTo(model)) error("ذخیره مدل ممکن نشد؛ فضای خالی گوشی را بررسی کن.")
        } finally {
            conn?.disconnect()
            tmp.delete()
        }
    }

    suspend fun reply(history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        lock.withLock {
            ensureModel()
            val active = engine ?: Engine(EngineConfig(modelPath = model.absolutePath)).also {
                try { it.initialize() } catch (e: Exception) { it.close(); throw e }
                engine = it
            }
            val prompt = buildString {
                appendLine("به فارسی روان، کوتاه و دوستانه پاسخ بده. اگر چیزی را نمی‌دانی صادقانه بگو. ادعای اجرای فرمان گوشی نکن.")
                history.takeLast(8).forEach { (role, text) ->
                    append(if (role == "user") "کاربر: " else "دستیار: ")
                    appendLine(text.take(1200))
                }
                append("پاسخ به آخرین پیام کاربر:")
            }
            try {
                active.createConversation().use { conversation ->
                    val answer = conversation.sendMessage(prompt).toString().trim()
                    answer.takeIf { it.isNotBlank() } ?: "پاسخی دریافت نشد؛ دوباره تلاش کن."
                }
            } catch (e: Exception) {
                engine?.close()
                engine = null
                throw IllegalStateException("مدل محلی روی این گوشی پاسخ نداد؛ حافظه و سازگاری دستگاه را بررسی کن.", e)
            }
        }
    }
}
