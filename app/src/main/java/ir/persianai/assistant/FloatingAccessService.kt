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

class FloatingAccessService : AccessibilityService() {
    private var button: Button? = null
    private var wm: WindowManager? = null
    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val b = Button(this).apply {
            text = "🎙"
            contentDescription = "دستیار فارسی"
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF245A78.toInt())
            setOnClickListener {
                try { startActivity(Intent(this@FloatingAccessService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("floatingVoice", true)) } catch (_: Exception) { }
            }
        }
        val params = WindowManager.LayoutParams(100,100,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.END or Gravity.CENTER_VERTICAL }
        try { wm?.addView(b,params); button=b } catch (_: Exception) { }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }
    override fun onDestroy() { button?.let { try { wm?.removeView(it) } catch (_: Exception) { } }; button=null; super.onDestroy() }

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
