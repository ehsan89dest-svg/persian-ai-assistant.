package ir.persianai.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.ArrayDeque
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.oncillaai.tinyava.data.SettingsState
import com.oncillaai.tinyava.engine.PersianTextNormalizer
import com.oncillaai.tinyava.engine.SimpleAudioPlayer
import com.oncillaai.tinyava.engine.TinyAvaEngine

class FloatingAccessService : AccessibilityService() {
    companion object {
        @Volatile private var activeService: FloatingAccessService? = null
        fun performAssistantGlobalAction(action: Int): Boolean? =
            activeService?.performGlobalAction(action)
    }

    private var button: Button? = null
    private var panel: LinearLayout? = null
    private var recognizer: android.speech.SpeechRecognizer? = null
    private var wm: WindowManager? = null
    private val speechScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioPlayer = SimpleAudioPlayer()
    private lateinit var speechEngine: TinyAvaEngine
    @Volatile private var speechReady = false

    private val balePackages = setOf("ir.nasim", "ir.bale", "ir.bale.app")

    override fun onServiceConnected() {
        activeService = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        speechEngine = TinyAvaEngine.getInstance(this)
        speechScope.launch {
            speechReady = try {
                speechEngine.ensureLoaded()
                speechEngine.isLoaded
            } catch (_: Exception) { false }
        }
        val bubble = Button(this).apply {
            text = "AI"
            contentDescription = "دستیار فارسی؛ برای فرمان صوتی باز کن"
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF252A30.toInt())
            setOnClickListener { showPanel() }
        }
        val params = WindowManager.LayoutParams(
            100, 100,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        try {
            wm?.addView(bubble, params)
            button = bubble
        } catch (_: Exception) { }
    }

    private fun showPanel() {
        if (panel != null) return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFF252A30.toInt())
        }
        val status = TextView(this).apply {
            text = "فرمانت را بگو؛ میکروفون فقط با لمس خودت فعال می‌شود."
            setTextColor(Color.WHITE)
        }
        val mic = Button(this).apply { text = "🎙 صحبت کن" }
        val close = Button(this).apply { text = "بستن" }
        layout.addView(status)
        layout.addView(mic)
        layout.addView(close)
        val params = WindowManager.LayoutParams(
            600, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END }

        mic.setOnClickListener {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                status.text = "ابتدا در برنامه دستیار اجازه میکروفون را بده."
                return@setOnClickListener
            }
            try {
                recognizer?.destroy()
                val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
                recognizer = if (onDeviceAvailable) {
                    android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
                } else {
                    android.speech.SpeechRecognizer.createSpeechRecognizer(this)
                }
                if (!onDeviceAvailable) {
                    status.text = "تشخیص آفلاین در سرویس گوشی پیدا نشد؛ ممکن است سرویس گفتار به اینترنت نیاز داشته باشد."
                }
                recognizer?.setRecognitionListener(object : android.speech.RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { status.text = "گوش می‌کنم…" }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) { status.text = "تشخیص گفتار ممکن نشد؛ دوباره امتحان کن." }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                    override fun onResults(results: Bundle?) {
                        val command = results?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        val response = command?.let { handleVisibleCommand(it) } ?: "فرمان دریافت نشد."
                        status.text = response
                        speakFeedback(response)
                    }
                })
                val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                status.text = "سرویس گفتار در دسترس نیست."
            }
        }

        close.setOnClickListener {
            recognizer?.cancel()
            try { wm?.removeView(layout) } catch (_: Exception) { }
            panel = null
        }
        try {
            wm?.addView(layout, params)
            panel = layout
        } catch (_: Exception) { }
    }

    private fun handleVisibleCommand(command: String): String {
        val normalized = command.trim().replace("ي", "ی").replace("ك", "ک")
        val prefs = getSharedPreferences("bale_messenger_agent", MODE_PRIVATE)
        val pendingStage = prefs.getString("stage", "").orEmpty()

        if (pendingStage == "confirm_send" && MessageConfirmation.isSendConfirmation(normalized)) {
            return confirmPendingBaleSend()
        }
        if (pendingStage == "confirm_send" && MessageConfirmation.isCancellation(normalized)) {
            prefs.edit().clear().apply()
            return "ارسال لغو شد؛ متن پیش‌نویس در بله باقی می‌ماند."
        }

        when {
            listOf("برگرد عقب", "بازگشت", "صفحه قبل").any { normalized.contains(it) } ->
                return globalAction(GLOBAL_ACTION_BACK, "بازگشت انجام شد.")
            listOf("صفحه اصلی", "برو خانه", "برو به خانه").any { normalized.contains(it) } ->
                return globalAction(GLOBAL_ACTION_HOME, "صفحه اصلی باز شد.")
            listOf("برنامه های اخیر", "برنامه‌های اخیر", "برنامه های باز", "نمایش برنامه ها").any { normalized.contains(it) } ->
                return globalAction(GLOBAL_ACTION_RECENTS, "برنامه‌های اخیر نمایش داده شدند.")
            listOf("اعلان ها", "اعلان‌ها", "نوار اعلان").any { normalized.contains(it) } ->
                return globalAction(GLOBAL_ACTION_NOTIFICATIONS, "پنل اعلان‌ها باز شد.")
            listOf("تنظیمات سریع", "پنل سریع", "وای فای و بلوتوث").any { normalized.contains(it) } ->
                return globalAction(GLOBAL_ACTION_QUICK_SETTINGS, "تنظیمات سریع باز شد.")
            listOf("منوی پاور", "منوی خاموش کردن", "صفحه خاموش کردن", "خاموش یا راه اندازی مجدد").any { normalized.contains(it) } ->
                return globalAction(GLOBAL_ACTION_POWER_DIALOG, "منوی پاور باز شد؛ خاموش‌کردن یا راه‌اندازی مجدد را خودت در منوی سیستم تأیید کن.")
            normalized.contains("اسکرین شات") || normalized.contains("اسکرین‌شات") || normalized.contains("عکس از صفحه") ->
                return globalAction(GLOBAL_ACTION_TAKE_SCREENSHOT, "درخواست عکس از صفحه به اندروید داده شد.")
        }

        val activePackage = rootInActiveWindow?.packageName?.toString()
        val isBaleConversationRequest =
            activePackage in balePackages &&
                (normalized.contains("گفتگوی") || normalized.contains("گفت و گوی"))
        if (isBaleConversationRequest) {
            val match = Regex("""(?:گفتگوی|گفت و گوی)\s+([^،]+)""").find(normalized)
            if (match != null) {
                val name = match.groupValues[1].substringBefore(" و ").trim()
                return if (openVisibleConversation(name)) {
                    "گفت‌وگو باز شد؛ پیش از ارسال پیام، متن و مخاطب را بررسی کن."
                } else {
                    "گفت‌وگو در صفحه فعلی پیدا نشد یا نام مخاطب دقیق نبود."
                }
            }
        }
        return try {
            AssistantEngine(this).execute(normalized)
        } catch (_: Exception) {
            "فرمان پشتیبانی نشد."
        }
    }

    private fun speakFeedback(text: String) {
        if (!speechReady || text.isBlank()) return
        speechScope.launch {
            try {
                val settings = SettingsState()
                val sentences = PersianTextNormalizer.splitSentences(text).ifEmpty { listOf(text) }
                for (sentence in sentences) {
                    val samples = speechEngine.synthesizeSentence(
                        rawSentence = sentence,
                        settings = settings,
                        isCancelled = { false }
                    )
                    if (samples.isNotEmpty()) {
                        audioPlayer.playBlocking(speechEngine.floatToPcm16Bytes(samples)) { false }
                    }
                }
            } catch (_: Exception) {
                // Voice feedback is optional; the written result remains visible.
            }
        }
    }

    private fun globalAction(action: Int, success: String): String =
        if (performGlobalAction(action)) success else "این فرمان در صفحه فعلی توسط اندروید پشتیبانی نشد."

    private fun confirmPendingBaleSend(): String {
        val prefs = getSharedPreferences("bale_messenger_agent", MODE_PRIVATE)
        val root = rootInActiveWindow ?: return "صفحه بله در دسترس نیست؛ گفت‌وگو را باز نگه دار و دوباره تأیید کن."
        if (root.packageName?.toString() !in balePackages) {
            return "برای جلوگیری از ارسال اشتباه، ابتدا گفت‌وگوی بله را روی صفحه باز کن."
        }
        val recipient = prefs.getString("recipient", "").orEmpty()
        val message = prefs.getString("message", "").orEmpty()
        if (recipient.isBlank() || message.isBlank()) {
            prefs.edit().clear().apply()
            return "اطلاعات پیش‌نویس ناقص بود و برای امنیت پاک شد."
        }
        if (findExactLabel(root, recipient) == null) {
            return "نام مخاطب روی نوار گفت‌وگوی فعلی تأیید نشد؛ ارسال انجام نشد."
        }
        val composer = findComposer(root) ?: return "کادر پیام پیدا نشد؛ ارسال انجام نشد."
        if (normalizeVisible(composer.text) != normalizeVisible(message)) {
            return "متن داخل کادر با پیش‌نویس یکی نیست؛ ارسال انجام نشد."
        }
        val sendLabels = setOf("ارسال", "فرستادن", "send", "send message")
        val sendNode = findLabelInTree(root, sendLabels) ?: return "دکمه ارسال قابل شناسایی نبود؛ خودت پیام را بررسی کن."
        val clickable = clickableAncestor(sendNode) ?: return "دکمه ارسال قابل کلیک نبود."
        return if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            prefs.edit().clear().apply()
            "درخواست ارسال به بله داده شد. نتیجه نهایی را در گفت‌وگو بررسی کن."
        } else {
            "اندروید کلیک روی ارسال را نپذیرفت؛ پیام ارسال نشد."
        }
    }

    private fun findLabelInTree(root: AccessibilityNodeInfo, labels: Set<String>): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = normalizeVisible(node.text).lowercase()
            val description = normalizeVisible(node.contentDescription).lowercase()
            if (text in labels || description in labels) return node
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { queue.add(it) }
            }
        }
        return null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (packageName !in balePackages) return
        processPendingBaleDraft(event.eventType)
    }

    private fun processPendingBaleDraft(eventType: Int) {
        val prefs = getSharedPreferences("bale_messenger_agent", MODE_PRIVATE)
        val createdAt = prefs.getLong("created_at", 0L)
        if (createdAt == 0L) return
        if (System.currentTimeMillis() - createdAt > 180_000L) {
            prefs.edit().clear().apply()
            return
        }

        val root = rootInActiveWindow ?: return
        when (prefs.getString("stage", "")) {
            "find_target" -> {
                val recipient = prefs.getString("recipient", "").orEmpty()
                if (recipient.isBlank()) {
                    prefs.edit().clear().apply()
                    return
                }
                val label = findExactLabel(root, recipient) ?: return
                val clickable = clickableAncestor(label) ?: return
                if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    prefs.edit()
                        .putString("stage", "fill_message")
                        .putLong("clicked_at", System.currentTimeMillis())
                        .apply()
                }
            }
            "fill_message" -> {
                if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                    eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
                val clickedAt = prefs.getLong("clicked_at", 0L)
                if (System.currentTimeMillis() - clickedAt < 650L) return

                val message = prefs.getString("message", "").orEmpty()
                if (message.isBlank()) {
                    prefs.edit().clear().apply()
                    return
                }
                val composer = findComposer(root) ?: return
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
                }
                if (composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    prefs.edit().putString("stage", "confirm_send").apply()
                    Toast.makeText(
                        this,
                        "پیش‌نویس آماده شد. مخاطب و متن را بررسی کن؛ برای ارسال صوتی بگو: تأیید ارسال. برای لغو بگو: لغو پیام.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun normalizeVisible(value: CharSequence?): String =
        value?.toString().orEmpty().trim()
            .replace("ي", "ی")
            .replace("ك", "ک")
            .replace("‌", " ")
            .replace(Regex("\\s+"), " ")

    private fun findExactLabel(root: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        val wanted = normalizeVisible(target)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (normalizeVisible(node.text) == wanted ||
                normalizeVisible(node.contentDescription) == wanted) return node
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(6) {
            if (current?.isClickable == true) return current
            current = current?.parent
        }
        return null
    }

    private fun findComposer(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val editable = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isEditable && node.isEnabled) editable.add(node)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { queue.add(it) }
            }
        }
        val labelled = editable.firstOrNull { node ->
            val hint = normalizeVisible(node.hintText)
            val description = normalizeVisible(node.contentDescription)
            hint.contains("پیام") || hint.contains("message") ||
                description.contains("پیام") || description.contains("message")
        }
        return labelled ?: editable.singleOrNull()
    }

    override fun onInterrupt() {}

    fun openVisibleConversation(name: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val currentPackage = root.packageName?.toString() ?: return false
        if (currentPackage !in balePackages) return false
        val node = findExactLabel(root, name) ?: return false
        val clickable = clickableAncestor(node) ?: return false
        return clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    override fun onDestroy() {
        button?.let { try { wm?.removeView(it) } catch (_: Exception) { } }
        button = null
        panel?.let { try { wm?.removeView(it) } catch (_: Exception) { } }
        panel = null
        recognizer?.destroy()
        audioPlayer.stop()
        speechScope.cancel()
        if (activeService === this) activeService = null
        super.onDestroy()
    }
}
