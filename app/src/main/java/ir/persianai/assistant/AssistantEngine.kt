package ir.persianai.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings

class AssistantEngine(
    private val context: Context
) {
    private val audioManager =
        context.getSystemService(AudioManager::class.java)

    private val cameraManager =
        context.getSystemService(CameraManager::class.java)

    private fun setFlash(enabled: Boolean): String {
        if (context.checkSelfPermission(
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            (context as? Activity)?.requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                101
            )
            return "لطفاً اجازه دوربین را بده و دوباره فرمان چراغ‌قوه را بگو."
        }

        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            val info = cameraManager.getCameraCharacteristics(id)
            info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                info.get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: return "چراغ‌قوه در این دستگاه پیدا نشد."

        cameraManager.setTorchMode(cameraId, enabled)

        return if (enabled)
            "چراغ‌قوه روشن شد."
        else
            "چراغ‌قوه خاموش شد."
    }

    fun execute(command: String): String {
        val text = command
            .trim()
            .replace("ي", "ی")
            .replace("ك", "ک")

        return try {
            when {
                "چراغ" in text && "روشن" in text ->
                    setFlash(true)

                "چراغ" in text && "خاموش" in text ->
                    setFlash(false)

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

                else -> "این فرمان هنوز پشتیبانی نمی‌شود."
            }
        } catch (_: Exception) {
            "اجرای فرمان ممکن نشد. مجوزها و وضعیت دستگاه را بررسی کن."
        }
    }
}
