package ir.persianai.assistant

import android.content.Context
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
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fully on-device Persian chat. The only network operation is the one-time
 * download of public model weights; prompts and answers never leave the phone.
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
        const val MODEL_SIZE_HINT = 429_000_000L
        private const val MIN_MODEL_BYTES = 350_000_000L
        private const val MIN_FREE_SPACE_BYTES = 120_000_000L
        private const val MODEL_URL =
            "https://huggingface.co/ggml-org/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q4_0.gguf?download=true"

        private const val SYSTEM_PROMPT =
            "تو یک دستیار هوشمند و دقیق فارسی هستی. پاسخ را به فارسی روان و روشن بده. " +
            "تا جای ممکن مستقیم و مفید جواب بده. اگر از چیزی مطمئن نیستی، صادقانه بگو. " +
            "اطلاعات ساختگی نساز و ادعا نکن کاری روی گوشی انجام شده مگر برنامه نتیجه را تأیید کرده باشد. " +
            "برای پرسش‌های ساده کوتاه و برای آموزش مرحله‌به‌مرحله توضیح کافی ارائه کن."
    }

    fun hasDownloadedModel(): Boolean =
        modelFile.isFile && modelFile.length() >= MIN_MODEL_BYTES

    suspend fun loadIfPresent(): Boolean = gate.withLock {
        withContext(Dispatchers.IO) {
            if (!hasDownloadedModel()) return@withContext false
            if (!isValidModel(modelFile)) {
                modelFile.delete()
                return@withContext false
            }
            loadRuntime()
            true
        }
    }

    suspend fun downloadAndLoad(onProgress: (Long, Long) -> Unit) = gate.withLock {
        withContext(Dispatchers.IO) {
            if (!isValidModel(modelFile)) {
                if (modelFile.exists()) modelFile.delete()
                downloadModel(onProgress)
            } else {
                onProgress(modelFile.length(), modelFile.length())
            }
            loadRuntime()
        }
    }

    suspend fun reply(history: List<Pair<String, String>>): String = gate.withLock {
        withContext(Dispatchers.IO) {
            val engine = runtime ?: throw IOException("موتور آفلاین هنوز آماده نیست؛ ابتدا مدل را دریافت کن.")
            val messages = ArrayList<LlamaChatMessage>()
            messages.add(LlamaChatMessage("system", SYSTEM_PROMPT))
            history.takeLast(10).forEach { (role, content) ->
                if ((role == "user" || role == "assistant") && content.isNotBlank()) {
                    messages.add(LlamaChatMessage(role, content.take(3500)))
                }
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
        val metadata = runCatching { LlamaEngine.readMetadata(file.absolutePath) }.getOrNull()
        return metadata?.architecture?.equals("qwen3", ignoreCase = true) == true
    }

    private fun loadRuntime() {
        if (runtime != null) return
        val candidate = LlamaEngine()
        try {
            candidate.load(
                path = modelFile.absolutePath,
                nGpuLayers = 0,
                nCtx = 2048,
                nThreads = 0,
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

    private fun downloadModel(onProgress: (Long, Long) -> Unit) {
        if (!modelDirectory.exists() && !modelDirectory.mkdirs()) {
            throw IOException("ساخت پوشهٔ ذخیرهٔ مدل ممکن نشد.")
        }
        val existing = if (partialFile.isFile) partialFile.length() else 0L
        val requiredSpace = (MODEL_SIZE_HINT - existing).coerceAtLeast(0L) + MIN_FREE_SPACE_BYTES
        if (modelDirectory.usableSpace < requiredSpace) {
            throw IOException("فضای خالی کافی نیست. برای دریافت مدل حدود ۴۳۰ مگابایت به‌علاوهٔ فضای موقت آزاد کن.")
        }

        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 120_000
            useCaches = false
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "PersianAssistant-Offline/5.7")
            if (existing > 0L) setRequestProperty("Range", "bytes=" + existing + "-")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }?.take(180).orEmpty()
                throw IOException("دریافت مدل از منبع عمومی ناموفق بود (HTTP " + code + "). " + detail)
            }

            val append = existing > 0L && code == HttpURLConnection.HTTP_PARTIAL
            val contentRangeTotal = connection.getHeaderField("Content-Range")
                ?.substringAfterLast('/')?.toLongOrNull()
            val contentLength = connection.contentLengthLong
            val total = contentRangeTotal ?: if (contentLength > 0L) {
                contentLength + if (append) existing else 0L
            } else {
                MODEL_SIZE_HINT
            }

            var downloaded = if (append) existing else 0L
            FileOutputStream(partialFile, append).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(128 * 1024)
                    var lastReport = downloaded
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (downloaded - lastReport >= 3_000_000L) {
                            onProgress(downloaded, total)
                            lastReport = downloaded
                        }
                    }
                    output.fd.sync()
                }
            }
            onProgress(partialFile.length(), total)

            if (partialFile.length() < MIN_MODEL_BYTES || !isValidModel(partialFile)) {
                throw IOException("فایل مدل ناقص یا نامعتبر است؛ اتصال را بررسی کن و دوباره تلاش کن. فایل ناقص برای ادامهٔ دریافت نگه داشته شده است.")
            }
            if (modelFile.exists()) modelFile.delete()
            if (!partialFile.renameTo(modelFile)) {
                throw IOException("ذخیرهٔ فایل مدل در حافظهٔ داخلی ممکن نشد.")
            }
        } finally {
            connection.disconnect()
        }
    }
}
