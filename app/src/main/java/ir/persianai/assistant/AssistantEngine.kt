package ir.persianai.assistant

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.Settings

class AssistantEngine(
    private val context: Context
) {

    private val audioManager =
        context.getSystemService(AudioManager::class.java)

    private val cameraManager =
        context.getSystemService(CameraManager::class.java)

    private fun normalize(text: String): String {
        return text.trim()
            .replace("ي", "ی")
            .replace("ك", "ک")
            .replace("‌", " ")
            .replace(Regex("\\s+"), " ")
    }

    private fun flash(enabled: Boolean): String {

        if (context.checkSelfPermission(
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            (context as? Activity)?.requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                101
            )
            return "لطفاً اجازه دوربین را بده و دوباره فرمان را بگو."
        }

        val id = cameraManager.cameraIdList.firstOrNull {
            val info = cameraManager.getCameraCharacteristics(it)

            info.get(
                CameraCharacteristics.FLASH_INFO_AVAILABLE
            ) == true &&
                info.get(
                    CameraCharacteristics.LENS_FACING
                ) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return "چراغ‌قوه پیدا نشد."

        cameraManager.setTorchMode(id, enabled)

        return if (enabled)
            "چراغ‌قوه روشن شد."
        else
            "چراغ‌قوه خاموش شد."
    }

    private fun changeVolume(direction: Int): String {

        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )

        return if (
            direction == AudioManager.ADJUST_RAISE
        ) {
            "صدای رسانه بیشتر شد."
        } else {
            "صدای رسانه کمتر شد."
        }
    }

    private fun openApp(command: String): String {

        val aliases = mapOf(
            "بله" to "بله",
            "گوشی بله" to "بله",
            "تلگرام" to "Telegram",
            "واتساپ" to "WhatsApp",
            "اینستاگرام" to "Instagram",
            "کروم" to "Chrome",
            "یوتیوب" to "YouTube",
            "دوربین" to "Camera",
            "ماشین حساب" to "Calculator",
            "نقشه" to "Maps"
        )

        val target = aliases.entries.firstOrNull {
            it.key in command
        }?.value ?: command
            .replace("باز کن", "")
            .replace("را", "")
            .trim()

        val pm = context.packageManager

        val query = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val knownPackages = mapOf("بله" to listOf("ir.nasim", "ir.bale", "ir.bale.app"), "واتساپ" to listOf("com.whatsapp"), "تلگرام" to listOf("org.telegram.messenger"), "اینستاگرام" to listOf("com.instagram.android"))
        val direct = knownPackages.entries.firstOrNull { it.key in command }?.value?.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) }
        if (direct != null) {
            context.startActivity(direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "برنامه $target باز شد."
        }
        val apps = pm.queryIntentActivities(query, 0)

        val app = apps.firstOrNull {
            it.loadLabel(pm)
                .toString()
                .equals(target, ignoreCase = true)
        } ?: return "برنامه $target پیدا نشد."

        val launchIntent =
            pm.getLaunchIntentForPackage(
                app.activityInfo.packageName
            ) ?: return "این برنامه قابل اجرا نیست."

        context.startActivity(
            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
            )
        )

        return "برنامه ${app.loadLabel(pm)} باز شد."
    }

    private fun alarm(command: String): String {

        val normalized = command
            .replace("۰", "0")
            .replace("۱", "1")
            .replace("۲", "2")
            .replace("۳", "3")
            .replace("۴", "4")
            .replace("۵", "5")
            .replace("۶", "6")
            .replace("۷", "7")
            .replace("۸", "8")
            .replace("۹", "9")

        val match = Regex(
            """(\d{1,2})[:：](\d{1,2})"""
        ).find(normalized)

        val intent = Intent(
            AlarmClock.ACTION_SET_ALARM
        ).apply {
            if (match != null) {
                val hour =
                    match.groupValues[1].toInt()

                val minute =
                    match.groupValues[2].toInt()

                if (hour !in 0..23 ||
                    minute !in 0..59
                ) {
                    return "زمان واردشده معتبر نیست."
                }

                putExtra(
                    AlarmClock.EXTRA_HOUR,
                    hour
                )

                putExtra(
                    AlarmClock.EXTRA_MINUTES,
                    minute
                )
            }

            putExtra(
                AlarmClock.EXTRA_MESSAGE,
                "دستیار هوشمند فارسی"
            )

            putExtra(
                AlarmClock.EXTRA_SKIP_UI,
                false
            )
        }

        context.startActivity(intent)

        return "صفحه تنظیم زنگ هشدار باز شد."
    }

    private fun openSettings(
        action: String,
        message: String
    ): String {

        context.startActivity(Intent(action))

        return message
    }

    fun execute(command: String): String {

        val text = normalize(command)

        if (text.isEmpty()) {
            return "لطفاً فرمانت را وارد کن."
        }

        return try {

            when {

                ("چراغ" in text || "فلش" in text) &&
                    "روشن" in text ->
                    flash(true)

                "چراغ" in text &&
                    "خاموش" in text ->
                    flash(false)

                "صدا" in text &&
                    ("زیاد" in text || "افزایش" in text ||
                     "بلند" in text) ->
                    changeVolume(
                        AudioManager.ADJUST_RAISE
                    )

                "صدا" in text &&
                    ("کم" in text || "کاهش" in text ||
                     "پایین" in text) ->
                    changeVolume(
                        AudioManager.ADJUST_LOWER
                    )

                "زنگ" in text ||
                    "هشدار" in text ||
                    "آلارم" in text ->
                    alarm(text)

                "مزاحم نشو" in text ||
                    "حالت مطالعه" in text ||
                    "حالت خواب" in text ->
                    openSettings(
                        Settings
                            .ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
                        "صفحه مجوز مزاحم نشوید باز شد."
                    )

                "تنظیمات" in text ->
                    openSettings(
                        Settings.ACTION_SETTINGS,
                        "تنظیمات باز شد."
                    )

                "باز کن" in text || "بازش کن" in text ||
                    "وارد" in text || "اجرا کن" in text || "برو تو" in text ||
                    ("برنامه" in text && listOf("بله", "تلگرام", "واتساپ", "اینستاگرام", "کروم", "یوتیوب").any { it in text }) ->
                    openApp(text)

                ("خاموش کن" in text || "ریستارت" in text || "راه اندازی مجدد" in text) && ("گوشی" in text || "تلفن" in text) ->
                    "خاموش یا راه اندازی مجدد گوشی نیاز به تأیید و دسترسی ویژه دستگاه دارد؛ از منوی پاور گوشی استفاده کن."

                "سلام" in text ->
                    "سلام! آماده دریافت فرمان هستم."

                "چه کارهایی" in text ->
                    "می‌توانم چراغ‌قوه، صدای رسانه، باز کردن برنامه‌ها و تنظیم زنگ هشدار را مدیریت کنم."

                else ->
                    "این فرمان هنوز پشتیبانی نمی‌شود."
            }

        } catch (_: SecurityException) {
            "مجوز لازم برای اجرای فرمان داده نشده است."

        } catch (_: Exception) {
            "اجرای فرمان ممکن نشد یا دستگاه از آن پشتیبانی نمی‌کند."
        }
    }
}
