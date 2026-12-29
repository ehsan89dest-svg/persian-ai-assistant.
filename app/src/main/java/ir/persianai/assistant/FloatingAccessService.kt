package ir.persianai.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.speech.SpeechRecognizer
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

class FloatingAccessService : AccessibilityService() {
    private var button: Button? = null
    private var panel: LinearLayout? = null
    private var recognizer: SpeechRecognizer? = null
    private var wm: WindowManager? = null
    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val b = Button(this).apply {
            text = "🎙"
            contentDescription = "دستیار فارسی"
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF245A78.toInt())
            setOnClickListener {
                showPanel()
            }
        }
        val params = WindowManager.LayoutParams(100,100,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.END or Gravity.CENTER_VERTICAL }
        try { wm?.addView(b,params); button=b } catch (_: Exception) { }
    }
    private fun showPanel() {
        if (panel != null) return
        val layout = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(12,12,12,12); setBackgroundColor(0xFF245A78.toInt()) }
        val status = TextView(this).apply { text="برای گفتن فرمان روی میکروفون بزنید"; setTextColor(Color.WHITE) }
        val mic = Button(this).apply { text="🎙 صحبت کن" }
        val close = Button(this).apply { text="بستن" }
        layout.addView(status); layout.addView(mic); layout.addView(close)
        val params=WindowManager.LayoutParams(600,WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.END }
        mic.setOnClickListener {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED) { status.text="ابتدا در برنامه دستیار اجازه میکروفون را بدهید"; return@setOnClickListener }
            try {
                recognizer?.destroy()
                recognizer=SpeechRecognizer.createSpeechRecognizer(this)
                recognizer?.setRecognitionListener(object: RecognitionListener {
                    override fun onReadyForSpeech(params:Bundle?) { status.text="گوش می‌کنم…" }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB:Float) {}
                    override fun onBufferReceived(buffer:ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error:Int) { status.text="تشخیص گفتار ممکن نشد؛ دوباره امتحان کنید" }
                    override fun onPartialResults(partialResults:Bundle?) {}
                    override fun onEvent(eventType:Int,params:Bundle?) {}
                    override fun onResults(results:Bundle?) { val command=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(); status.text=command?.let { handleVisibleCommand(it) } ?: "فرمان دریافت نشد" }
                })
                recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"fa-IR").putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
            } catch (_:Exception) { status.text="سرویس گفتار در دسترس نیست" }
        }
        close.setOnClickListener { recognizer?.cancel(); wm?.removeView(layout); panel=null }
        try { wm?.addView(layout,params); panel=layout } catch (_:Exception) { }
    }
    private fun handleVisibleCommand(command:String):String {
        val match=Regex("""(?:برو به|گفتگوی|گفت و گوی)\s+([^،]+)""").find(command)
        if(match!=null) {
            val name=match.groupValues[1].substringBefore(" و ").trim()
            return if(openVisibleConversation(name)) "گفت‌وگو باز شد؛ ارسال پیام خودکار انجام نمی‌شود" else "گفت‌وگو در صفحه فعلی پیدا نشد"
        }
        return try { AssistantEngine(this).execute(command) } catch (_:Exception) { "فرمان پشتیبانی نشد" }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }
    override fun onDestroy() { button?.let { try { wm?.removeView(it) } catch (_: Exception) { } }; button=null; panel?.let { try { wm?.removeView(it) } catch (_:Exception) { } }; recognizer?.destroy(); super.onDestroy() }

    // Only explicit user navigation; no automatic sending or reading unrelated content.
    fun openVisibleConversation(name: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString()?.contains("bale", ignoreCase=true) != true) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node=queue.removeFirst()
            if (node.text?.toString()?.trim()==name && node.isClickable) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            for(i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return false
    }
}
