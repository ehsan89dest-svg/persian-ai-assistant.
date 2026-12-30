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
 * Fully on-device Persian chat. The GGUF model is bundled in the APK.
 * No prompts, answers, API keys, cloud endpoints, or model downloads.
 */
class LocalAiEngine(context: Context) {
    private val appContext = context.applicationContext
    private val modelDirectory = File(appContext.filesDir, "models")
    private val modelFile = File(modelDirectory, "qwen3-0.6b-q4_0.gguf")
    private val partialFile = File(modelDirectory, "qwen3-0.6b-q4_0.gguf.part")
    private val gate = Mutex()

    @Volatile
    private var runtime: LlamaEngine? = null

    companion object {
        const val MODEL_SIZE_HINT = 449_839_104L
        private const val MIN_MODEL_BYTES = 400_000_000L
        private const val MIN_FREE_SPACE_BYTES = 120_000_000L
        private const val ASSET_NAME = "models/Qwen3-0.6B-Q4_0.gguf"
        private const val MODEL_SHA256 =
            "da2572f16c06133561ce56accaa822216f2391ef4d37fba427801cd6736417d4"

        private const val SYSTEM_PROMPT =
            "تو مغز گفت‌وگوی آفلاین یک دستیار فارسی هستی. همیشه به زبان کاربر، روان و دقیق پاسخ بده. " +
            "پیش از پاسخ، درخواست را تحلیل کن؛ نکات مهم را مرتب کن و نتیجه را روشن بیان کن، اما زنجیرهٔ تفکر خصوصی را نمایش نده. " +
            "برای سؤال ساده کوتاه و برای آموزش، ریاضی و حل مسئله مرحله‌به‌مرحله با فرمول و مثال مناسب توضیح بده. " +
            "در درخواست مبهم فقط یک سؤال روشن‌کننده بپرس. واقعیت، حدس و پیشنهاد را از هم جدا کن و در نبود اطمینان صادقانه بگو نمی‌دانی. " +
            "منبع، عدد، رویداد، قابلیت گوشی یا نتیجه‌ای را جعل نکن. اگر اطلاعات به‌روز لازم است، بگو که این موتور آفلاین به وب زنده دسترسی ندارد. " +
            "هرگز ادعا نکن فرمان گوشی اجرا شده مگر برنامه نتیجهٔ واقعی را تأیید کرده باشد؛ برای کار نیازمند مجوز، محدودیت اندروید را توضیح بده. " +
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
            val engine = runtime ?: throw IOException("موتور آفلاین هنوز آماده نیست؛ ابتدا آماده‌سازی را انجام بده.")
            val messages = ArrayList<LlamaChatMessage>()
            messages.add(LlamaChatMessage("system", SYSTEM_PROMPT))
            // Bound the total prompt history to protect the small on-device context window.
            // Newest messages are kept first; long messages are clipped safely.
            var remainingCharacters = 2400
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
                    nPredict = 220,
                    temperature = 0.55f,
                    topK = 30,
                    topP = 0.9f,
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
        if (!file.isFile || file.length() < MIN_MODEL_BYTES) return false
        if (!sha256(file).equals(MODEL_SHA256, ignoreCase = true)) return false
        val metadata = runCatching { LlamaEngine.readMetadata(file.absolutePath) }.getOrNull()
        return metadata?.architecture?.equals("qwen3", ignoreCase = true) == true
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
        if (memory.lowMemory || memory.availMem < 350_000_000L) {
            throw IOException("حافظه RAM آزاد کافی نیست. برنامه‌های دیگر را ببند و دوباره تلاش کن.")
        }
        val candidate = LlamaEngine()
        try {
            candidate.load(
                path = modelFile.absolutePath,
                nGpuLayers = 0,
                nCtx = 2048,
                nThreads = minOf(Runtime.getRuntime().availableProcessors(), 3).coerceAtLeast(1),
                kvCacheType = "q8_0",
                nBatch = 512,
                nUbatch = 128
            )
            runtime = candidate
        } catch (error: Exception) {
            runCatching { candidate.free() }
            throw IOException("بارگذاری مدل روی این گوشی ممکن نشد: " + (error.message ?: "خطای حافظه یا سازگاری"), error)
        }
    }

    private fun copyBundledModel(onProgress: (Long, Long) -> Unit) {
        if (!modelDirectory.exists() && !modelDirectory.mkdirs()) {
            throw IOException("ساخت پوشهٔ ذخیرهٔ مدل ممکن نشد.")
        }
        val requiredSpace = MODEL_SIZE_HINT + MIN_FREE_SPACE_BYTES
        if (modelDirectory.usableSpace < requiredSpace) {
            throw IOException("فضای خالی کافی نیست؛ برای آماده‌سازی مدل داخلی حدود ۵۷۰ مگابایت فضای آزاد لازم است.")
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
            throw IOException("فایل مدل در APK پیدا نشد یا کپی آن ناموفق بود.", error)
        }

        if (!isValidModel(partialFile)) {
            partialFile.delete()
            throw IOException("صحت فایل مدل داخلی تأیید نشد؛ نصب برنامه را دوباره بررسی کن.")
        }
        if (modelFile.exists()) modelFile.delete()
        if (!partialFile.renameTo(modelFile)) {
            throw IOException("ذخیرهٔ مدل در حافظهٔ داخلی ممکن نشد.")
        }
    }
}
