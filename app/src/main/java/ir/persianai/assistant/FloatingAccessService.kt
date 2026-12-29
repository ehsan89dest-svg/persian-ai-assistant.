package ir.persianai.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.ArrayDeque

class FloatingAccessService : AccessibilityService() {
    private var button: Button? = null
    private var panel: LinearLayout? = null
    private var recognizer: android.speech.SpeechRecognizer? = null
    private var wm: WindowManager? = null

    private val balePackages = setOf("ir.nasim", "ir.bale", "ir.bale.app")

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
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
                recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(this)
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
                        status.text = command?.let { handleVisibleCommand(it) } ?: "فرمان دریافت نشد."
                    }
                })
                val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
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
        val match = Regex("""(?:برو به|گفتگوی|گفت و گوی)\s+([^،]+)""").find(command)
        if (match != null) {
            val name = match.groupValues[1].substringBefore(" و ").trim()
            return if (openVisibleConversation(name)) {
                "گفت‌وگو باز شد؛ ارسال پیام خودکار انجام نمی‌شود."
            } else {
                "گفت‌وگو در صفحه فعلی پیدا نشد."
            }
        }
        return try {
            AssistantEngine(this).execute(command)
        } catch (_: Exception) {
            "فرمان پشتیبانی نشد."
        }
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
                    prefs.edit().clear().apply()
                    Toast.makeText(
                        this,
                        "پیش‌نویس در بله آماده شد؛ مخاطب و متن را بررسی کن و خودت ارسال کن.",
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
        super.onDestroy()
    }
}
