package ir.persianai.assistant

import android.content.Context
import android.app.ActivityManager
import com.tensai.llamakt.ChatMessage as LlamaChatMessage
import com.tensai.llamakt.LlamaEngine
import com.tensai.llamakt.SamplingParams
import com.tensai.llamakt.TokenCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Ehsan's offline conversation core.
 * The Gemma 3 1B GGUF model is bundled in the APK; inference runs on-device.
 * No cloud AI endpoint or API key is used for chat.
 */
class LocalAiEngine(context: Context) {
    private val appContext = context.applicationContext
    private val modelDirectory = File(appContext.filesDir, "models")
    private val modelFile = File(modelDirectory, "gemma3-1b-it-q3_k_m.gguf")
    private val partialFile = File(modelDirectory, "gemma3-1b-it-q3_k_m.gguf.part")
    private val gate = Mutex()

    @Volatile
    private var runtime: LlamaEngine? = null

    companion object {
        const val MODEL_SIZE_HINT = 722_416_256L
        private const val MIN_MODEL_BYTES = 700_000_000L
        private const val MIN_FREE_SPACE_BYTES = 120_000_000L
        private const val ASSET_NAME = "models/Gemma3-1B-IT-Q3_K_M.gguf"
        private const val MODEL_SHA256 =
            "8cfe662a8298508401e0f43ce573db3c31c2b5358bee07536bd0654034e0ebde"

        private const val SYSTEM_PROMPT =
            "نام تو احسان است؛ مغز گفت‌وگوی آفلاین یک دستیار فارسی روی گوشی. همیشه به زبان کاربر، روان و دقیق پاسخ بده. " +
            "پیش از پاسخ، درخواست را تحلیل کن؛ نکات مهم را مرتب کن و نتیجه را روشن بیان کن، اما زنجیرهٔ تفکر خصوصی را نمایش نده. " +
            "برای سؤال ساده کوتاه و برای آموزش، ریاضی و حل مسئله مرحله‌به‌مرحله با فرمول و مثال مناسب توضیح بده. " +
            "در درخواست مبهم فقط یک سؤال روشن‌کننده بپرس. واقعیت، حدس و پیشنهاد را از هم جدا کن و در نبود اطمینان صادقانه بگو نمی‌دانی. " +
            "منبع، عدد، رویداد، قابلیت گوشی یا نتیجه‌ای را جعل نکن. اطلاعات زندهٔ وب در این موتور آفلاین در دسترس نیست؛ برای جست‌وجوی وب از فرمان جست‌وجوی دستگاه استفاده کن. " +
            "فرمان سخت‌افزاری را فقط از مسیر ابزارهای مجاز برنامه اجرا کن؛ هرگز ادعا نکن فرمان گوشی اجرا شده مگر نتیجهٔ واقعی تأیید شده باشد. " +
            "برای ارسال پیام، تماس، ثبت رویداد یا هر اقدام بیرونی، متن و گیرنده را پیش‌نمایش بده و تأیید روشن کاربر را لازم بدان. " +
            "توضیح بده که Android ممکن است برای دسترسی به بخش‌هایی از گوشی مجوز یا تأیید خود کاربر را لازم بداند. " +
            "پاسخ را منظم، کاربردی و بدون تکرار بنویس؛ از عنوان و فهرست فقط وقتی استفاده کن که فهم را بهتر کند."
    }

    fun hasModelCopy(): Boolean =
        modelFile.isFile && modelFile.length() >= MIN_MODEL_BYTES

    suspend fun loadIfPresent(): Boolean = gate.withLock {
        withContext(Dispatchers.IO) {
            if (!hasModelCopy()) return@withContext false
            if (!isValidModel(modelFile)) {
                modelFile.delete()
                return@withContext false
            }
            loadRuntime()
            true
        }
    }

    suspend fun prepareAndLoad(onProgress: (Long, Long) -> Unit) = gate.withLock {
        withContext(Dispatchers.IO) {
            if (!isValidModel(modelFile)) {
                if (modelFile.exists()) modelFile.delete()
                copyBundledModel(onProgress)
            } else {
                onProgress(modelFile.length(), MODEL_SIZE_HINT)
            }
            loadRuntime()
        }
    }

    suspend fun reply(history: List<Pair<String, String>>): String = gate.withLock {
        withContext(Dispatchers.IO) {
            val engine = runtime ?: throw IOException("مغز آفلاین هنوز آماده نیست؛ ابتدا آماده‌سازی را انجام بده.")
            val messages = ArrayList<LlamaChatMessage>()
            messages.add(LlamaChatMessage("system", SYSTEM_PROMPT))
            var remainingCharacters = 3600
            val selectedHistory = mutableListOf<Pair<String, String>>()
            for ((role, content) in history.asReversed()) {
                if (role != "user" && role != "assistant") continue
                val cleanContent = content.trim()
                if (cleanContent.isEmpty() || remainingCharacters <= 0) continue
                val clippedContent = cleanContent.take(remainingCharacters)
                selectedHistory.add(role to clippedContent)
                remainingCharacters -= clippedContent.length
            }
            selectedHistory.asReversed().forEach { (role, content) ->
                messages.add(LlamaChatMessage(role, content))
            }

            val prompt = engine.formatChat(messages, enableThinking = false)
            engine.resetInterrupt()
            val output = StringBuilder()
            val generated = engine.completion(
                prompt,
                SamplingParams(
                    nPredict = 260,
                    temperature = 0.62f,
                    topK = 40,
                    topP = 0.92f,
                    minP = 0f,
                    repeatPenalty = 1.08f,
                    repeatLastN = 64
                ),
                TokenCallback { token -> output.append(token) }
            )
            val answer = output.toString().trim()
            if (answer.isBlank() || generated <= 0) {
                throw IOException("مدل پاسخ متنی تولید نکرد؛ پرسش را کوتاه‌تر و دوباره ارسال کن.")
            }
            answer
        }
    }

    private fun isValidModel(file: File): Boolean {
        if (!file.isFile || file.length() != MODEL_SIZE_HINT) return false
        if (!sha256(file).equals(MODEL_SHA256, ignoreCase = true)) return false
        val metadata = runCatching { LlamaEngine.readMetadata(file.absolutePath) }.getOrNull()
        return metadata?.architecture?.equals("gemma3", ignoreCase = true) == true
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(128 * 1024).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }

    private fun loadRuntime() {
        if (runtime != null) return
        val memory = ActivityManager.MemoryInfo()
        (appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        if (memory.lowMemory || memory.availMem < 800_000_000L) {
            throw IOException("برای اجرای پایدار Gemma 3 حداقل حدود ۸۰۰ مگابایت RAM آزاد لازم است. برنامه‌های دیگر را ببند و دوباره تلاش کن.")
        }
        val candidate = LlamaEngine()
        try {
            candidate.load(
                path = modelFile.absolutePath,
                nGpuLayers = 0,
                nCtx = 1024,
                nThreads = minOf(Runtime.getRuntime().availableProcessors(), 4).coerceAtLeast(2),
                kvCacheType = "q8_0",
                nBatch = 256,
                nUbatch = 64
            )
            runtime = candidate
        } catch (error: Exception) {
            runCatching { candidate.free() }
            throw IOException("بارگذاری Gemma 3 روی این گوشی ممکن نشد: " + (error.message ?: "خطای حافظه یا سازگاری"), error)
        }
    }

    private fun copyBundledModel(onProgress: (Long, Long) -> Unit) {
        if (!modelDirectory.exists() && !modelDirectory.mkdirs()) {
            throw IOException("ساخت پوشهٔ ذخیرهٔ مدل ممکن نشد.")
        }
        val requiredSpace = MODEL_SIZE_HINT + MIN_FREE_SPACE_BYTES
        if (modelDirectory.usableSpace < requiredSpace) {
            throw IOException("برای آماده‌سازی مغز داخلی حدود ۸۴۵ مگابایت فضای خالی لازم است.")
        }

        try {
            appContext.assets.open(ASSET_NAME).use { input ->
                FileOutputStream(partialFile, false).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var copied = 0L
                    var lastReport = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        if (copied - lastReport >= 3_000_000L) {
                            onProgress(copied, MODEL_SIZE_HINT)
                            lastReport = copied
                        }
                    }
                    output.fd.sync()
                    onProgress(copied, MODEL_SIZE_HINT)
                }
            }
        } catch (error: Exception) {
            partialFile.delete()
            throw IOException("فایل Gemma 3 در بستهٔ نصب پیدا نشد یا کپی آن ناموفق بود.", error)
        }

        if (!isValidModel(partialFile)) {
            partialFile.delete()
            throw IOException("صحت فایل Gemma 3 تأیید نشد؛ نصب برنامه را دوباره بررسی کن.")
        }
        if (modelFile.exists()) modelFile.delete()
        if (!partialFile.renameTo(modelFile)) {
            throw IOException("ذخیرهٔ مدل در حافظهٔ داخلی ممکن نشد.")
        }
    }
}
