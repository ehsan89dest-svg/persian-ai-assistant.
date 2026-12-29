package ir.persianai.assistant

import android.app.Activity
import android.app.AlarmClock
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.PowerManager
import android.provider.Settings
import java.util.Calendar

class AssistantEngine(
    private val context: Context
) {
    private val audioManager =
        context.getSystemService(AudioManager::class.java)

    fun execute(command: String): String {
        val text = command
            .trim()
            .replace("ي", "ی")
            .replace("ك", "ک")

        return try {
            when {
                "چراغ" in text &&
                    ("روشن" in text || "خاموش" in text) ->
                    "کنترل چراغ‌قوه به مجوز و کد دوربین نیاز دارد."

                "صدا" in text && "زیاد" in text -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    "صدای رسانه بیشتر شد."
                }

                "صدا" in text && "کم" in text -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    "صدای رسانه کمتر شد."
                }

                "تنظیمات" in text -> {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    "تنظیمات باز شد."
                }

                else ->
                    "این فرمان هنوز پشتیبانی نمی‌شود."
            }
        } catch (_: Exception) {
            "اجرای فرمان ممکن نشد."
        }
    }
}
