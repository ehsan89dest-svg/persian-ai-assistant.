package ir.persianai.assistant

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.app.SearchManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Calendar
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import java.util.Locale

class AssistantEngine(private val context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val cameraManager = context.getSystemService(CameraManager::class.java)

    private data class PhoneContact(val name: String, val number: String)

    private fun normalize(value: String): String {
        return value.trim()
            .replace("ي", "ی")
            .replace("ك", "ک")
            .replace("‌", " ")
            .replace(Regex("بعد\\s+از\\s+ظهر"), "بعدازظهر")
            .replace(Regex("قبل\\s+از\\s+ظهر"), "صبح")
            .replace("٠", "0").replace("١", "1").replace("٢", "2")
            .replace("٣", "3").replace("٤", "4").replace("٥", "5")
            .replace("٦", "6").replace("٧", "7").replace("٨", "8")
            .replace("٩", "9").replace("۰", "0").replace("۱", "1")
            .replace("۲", "2").replace("۳", "3").replace("۴", "4")
            .replace("۵", "5").replace("۶", "6").replace("۷", "7")
            .replace("۸", "8").replace("۹", "9")
            .replace(Regex("\\s+"), " ")
    }

    private fun requestPermission(permission: String, requestCode: Int, purpose: String): String {
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            return ""
        }
        if (context is Activity) {
            context.requestPermissions(arrayOf(permission), requestCode)
        } else {
            try {
                context.startActivity(
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_RUNTIME_PERMISSION, permission)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
            } catch (_: Exception) {
                return "برای $purpose، برنامه را باز کن و مجوز مربوط را از تنظیمات برنامه فعال کن."
            }
        }
        return "برای $purpose پنجرهٔ مجوز اندروید باز شد؛ پس از اجازه، فرمان را دوباره بگو."
    }

    private fun flash(enabled: Boolean): String {
        val permissionMessage = requestPermission(
            Manifest.permission.CAMERA, 101, "کنترل چراغ‌قوه"
        )
        if (permissionMessage.isNotEmpty()) return permissionMessage

        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            val info = cameraManager.getCameraCharacteristics(id)
            info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return "چراغ‌قوه در این دستگاه پیدا نشد."

        cameraManager.setTorchMode(cameraId, enabled)
        return if (enabled) "چراغ‌قوه روشن شد." else "چراغ‌قوه خاموش شد."
    }

    private fun changeVolume(direction: Int): String {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI
        )
        return if (direction == AudioManager.ADJUST_RAISE) {
            "صدای رسانه بیشتر شد."
        } else {
            "صدای رسانه کمتر شد."
        }
    }

    private fun readContacts(): List<PhoneContact> {
        val result = mutableListOf<PhoneContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection, null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
            cursor?.use {
                val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (it.moveToNext()) {
                    val name = if (nameIndex >= 0) it.getString(nameIndex).orEmpty() else ""
                    val number = if (numberIndex >= 0) it.getString(numberIndex).orEmpty() else ""
                    if (name.isNotBlank() && number.isNotBlank()) {
                        result.add(PhoneContact(name, number))
                    }
                }
            }
        } finally {
            cursor?.close()
        }
        return result.distinctBy { normalize(it.name) + "|" + it.number }
    }

    private fun findContact(recipient: String): List<PhoneContact> {
        val wanted = normalize(recipient).replace(" ", "")
        if (wanted.isBlank()) return emptyList()
        return readContacts().filter { contact ->
            val name = normalize(contact.name).replace(" ", "")
            name.contains(wanted) || wanted.contains(name) ||
                normalize(recipient).split(" ").filter { it.isNotBlank() }.all {
                    normalize(contact.name).contains(it)
                }
        }.distinctBy { it.number }.take(6)
    }

    private fun resolveSingleContact(recipient: String): Pair<PhoneContact?, String?> {
        val permissionMessage = requestPermission(
            Manifest.permission.READ_CONTACTS, 102, "خواندن نام و شماره مخاطب"
        )
        if (permissionMessage.isNotEmpty()) return null to permissionMessage

        val normalizedRecipient = normalize(recipient).replace(" ", "")
        val aliases = when (normalizedRecipient) {
            "مادرم", "مامانم", "مادر", "مامان" -> listOf(recipient, "مامان", "مادر")
            "پدرم", "بابام", "بابا" -> listOf(recipient, "بابا", "پدر")
            else -> listOf(recipient)
        }
        val matches = aliases.flatMap { findContact(it) }.distinctBy { it.number }
        if (matches.isEmpty()) {
            return null to ("مخاطبی با نام «" + recipient + "» در دفترچه تلفن پیدا نشد.")
        }
        if (matches.size > 1) {
            val names = matches.take(5).joinToString("، ") { it.name }
            return null to ("چند مخاطب مشابه پیدا شد: " + names + ". نام کامل مخاطب را بگو.")
        }
        return matches.first() to null
    }

    private fun makeCall(command: String): String {
        val markers = listOf("زنگ بزن", "تماس بگیر", "تماس بده", "باهاش تماس بگیر")
        var recipient = command
        for (marker in markers) {
            val index = recipient.indexOf(marker)
            if (index >= 0) {
                recipient = recipient.substring(0, index)
                break
            }
        }
        recipient = recipient
            .replace("لطفاً", "")
            .replace("لطفا", "")
            .replace("به ", "")
            .replace("با ", "")
            .replace("برای ", "")
            .replace("تماس با ", "")
            .trim()

        if (recipient.isBlank()) return "نام مخاطب را هم بگو؛ مثلاً: به علی زنگ بزن."
        val (contact, error) = resolveSingleContact(recipient)
        if (error != null) return error
        val selected = contact ?: return "مخاطب پیدا نشد."

        val dialIntent = Intent(
            Intent.ACTION_DIAL, Uri.fromParts("tel", selected.number, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(dialIntent)
        return "شماره " + selected.name + " در شماره‌گیر باز شد. برای برقراری تماس، دکمه تماس را خودت بزن."
    }


    private fun isBaleMessageCommand(text: String): Boolean =
        text.contains("بله") &&
            listOf("پیام بده", "پیام بفرست", "پیام ارسال کن", "براش بفرست", "برای او بفرست", "تایپ کن", "بنویس").any { text.contains(it) }

    /**
     * Opens the explicitly requested Bale chat and prepares a draft.
     * Sending is permitted only after a separate exact confirmation phrase,
     * followed by checking the visible recipient and exact message text.
     */
    private fun sendBaleMessage(command: String): String {
        val patterns = listOf(
            Regex("""(?:به|برای)\s+(.+?)\s+(?:در|توی|داخل)\s+بله\s+(?:پیام بده|پیام بفرست|پیام ارسال کن)(?:\s+(.+))?"""),
            Regex("""(?:در|توی|داخل)\s+بله\s+(?:به|برای)\s+(.+?)\s+(?:پیام بده|پیام بفرست|پیام ارسال کن)(?:\s+(.+))?"""),
            Regex("""بله(?:\s+(?:را|رو))?(?:\s+باز کن)?[\s،]+(?:(?:پی\s*وی|پیوی|گفتگوی|گفت و گوی|چت)\s+)?(.+?)\s+(?:را|رو)\s*(?:پیدا کن|باز کن)(?:\s+و)?\s*(?:روش بزن|روی آن بزن)?\s*(?:برای(?:ش)?|براش)?\s*(?:بنویس|تایپ کن|پیام بده|بفرست|ارسال کن)(?:\s+که)?\s+(.+)""")
        )
        val match = patterns.firstNotNullOfOrNull { it.find(command) }
            ?: return "مثلاً بگو: «به علی در بله پیام بده سلام» یا «بله را باز کن، پیوی علی را پیدا کن و بنویس سلام»."
        val recipient = match.groupValues[1].trim()
        val body = match.groupValues.getOrNull(2)?.trim()
            ?.replace(Regex("""\s+و\s+(?:برای(?:ش)?|براش)\s*(?:بفرست|ارسال کن)$"""), "")
            .orEmpty()
        if (recipient.isBlank()) return "نام مخاطب بله را مشخص کن."
        if (body.isBlank()) return "متن پیام را هم بگو؛ مثلاً: «به علی در بله پیام بده سلام»."

        val accessibilityManager = context.getSystemService(AccessibilityManager::class.java)
        val enabled = accessibilityManager
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { service ->
                val info = service.resolveInfo?.serviceInfo
                info?.packageName == context.packageName &&
                    info.name == FloatingAccessService::class.java.name
            } == true

        if (!enabled) {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "برای آماده‌کردن پیش‌نویس در بله، سرویس دستیار را خودت در تنظیمات دسترس‌پذیری فعال کن؛ سپس همین فرمان را دوباره بگو. ارسال نهایی با تأیید خودت است."
        }

        val launchIntent = listOf("ir.nasim", "ir.bale", "ir.bale.app")
            .firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
            ?: return "برنامه بله روی گوشی پیدا نشد یا قابل اجرا نیست."

        context.getSharedPreferences("bale_messenger_agent", Context.MODE_PRIVATE).edit()
            .putString("recipient", recipient)
            .putString("message", body)
            .putString("stage", "find_target")
            .putLong("created_at", System.currentTimeMillis())
            .remove("clicked_at")
            .apply()

        return try {
            context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "بله باز شد. تلاش می‌کنم گفت‌وگوی «" + recipient + "» را پیدا و متن را در کادر پیام آماده کنم؛ مخاطب و متن را بررسی کن و فقط خودت دکمه ارسال را بزن."
        } catch (_: Exception) {
            context.getSharedPreferences("bale_messenger_agent", Context.MODE_PRIVATE).edit().clear().apply()
            "بازکردن بله ممکن نشد. برنامه را بررسی کن و دوباره تلاش کن."
        }
    }

    private fun sendMessage(command: String): String {
        val pattern = Regex(
            "(?:به|برای)\\s+(.+?)\\s+(?:پیام بده|پیامک بده|اس ام اس بده|اسمس بده|پیام بفرست|پیامک بفرست)(?:\\s+(.+))?"
        )
        val match = pattern.find(command)
            ?: return "برای ارسال پیام بگو: «به علی پیام بده متن پیام»."
        val recipient = match.groupValues[1].trim()
        val body = match.groupValues.getOrNull(2)?.trim().orEmpty()
        if (body.isBlank()) return "متن پیام را هم بگو؛ مثلاً: به علی پیام بده سلام، خوبی؟"

        val (contact, error) = resolveSingleContact(recipient)
        if (error != null) return error
        val selected = contact ?: return "مخاطب پیدا نشد."

        val messageIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.fromParts("smsto", selected.number, null)
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(messageIntent)
        return "پیام برای " + selected.name + " آماده شد. متن را بررسی کن و برای ارسال، دکمه ارسال را در برنامه پیامک بزن."
    }

    private fun openApp(command: String): String {
        val aliases = linkedMapOf(
            "ماشین حساب" to "Calculator",
            "اینستاگرام" to "Instagram",
            "واتساپ" to "WhatsApp",
            "تلگرام" to "Telegram",
            "یوتیوب" to "YouTube",
            "کروم" to "Chrome",
            "دوربین" to "Camera",
            "نقشه" to "Maps",
            "بله" to "بله",
            "گوگل پلی" to "Google Play",
            "گوگل" to "Chrome"
        )
        val targetEntry = aliases.entries.firstOrNull { command.contains(it.key) }
        val target = targetEntry?.value ?: command
            .replace("باز کن", "")
            .replace("بازش کن", "")
            .replace("برو توی", "")
            .replace("برو تو", "")
            .replace("برو به", "")
            .replace("وارد شو", "")
            .replace("اجرا کن", "")
            .replace("را", "")
            .replace("برنامه", "")
            .trim()

        val knownPackages = mapOf(
            "بله" to listOf("ir.nasim", "ir.bale", "ir.bale.app"),
            "واتساپ" to listOf("com.whatsapp"),
            "تلگرام" to listOf("org.telegram.messenger"),
            "اینستاگرام" to listOf("com.instagram.android"),
            "کروم" to listOf("com.android.chrome"),
            "یوتیوب" to listOf("com.google.android.youtube"),
            "گوگل پلی" to listOf("com.android.vending"),
            "گوگل" to listOf("com.google.android.googlequicksearchbox", "com.android.chrome")
        )
        val packageKey = knownPackages.keys.firstOrNull { command.contains(it) }
        if (packageKey != null) {
            val direct = knownPackages[packageKey]?.firstNotNullOfOrNull {
                context.packageManager.getLaunchIntentForPackage(it)
            }
            if (direct != null) {
                context.startActivity(direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "برنامه " + target + " باز شد."
            }
        }

        val launcherQuery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = context.packageManager.queryIntentActivities(launcherQuery, 0)
        val app = apps.firstOrNull {
            it.loadLabel(context.packageManager).toString().equals(target, ignoreCase = true)
        } ?: return "برنامه «" + target + "» پیدا نشد یا روی گوشی نصب نیست."
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.activityInfo.packageName)
            ?: return "این برنامه قابل اجرا نیست."
        context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "برنامه " + app.loadLabel(context.packageManager).toString() + " باز شد."
    }

    private fun alarm(command: String): String {
        val time = Regex("(?:ساعت\\s*)?(\\d{1,2})(?:[:：](\\d{1,2}))?\\s*(صبح|بعدازظهر|عصر|شب|بامداد)?")
            .find(command)
        if (time == null) return "زمان زنگ را بگو؛ مثلاً: ساعت ۷:۳۰ صبح بیدارم کن."
        var hour = time.groupValues[1].toIntOrNull() ?: return "ساعت معتبر نیست."
        val minute = time.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val period = time.groupValues.getOrNull(3).orEmpty()
        when (period) {
            "بعدازظهر", "عصر" -> if (hour in 1..11) hour += 12
            "شب" -> hour = if (hour in 1..11) hour + 12 else if (hour == 12) 0 else hour
            "بامداد", "صبح" -> if (hour == 12) hour = 0
        }
        if (hour !in 0..23 || minute !in 0..59) return "زمان واردشده معتبر نیست."

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "دستیار هوشمند فارسی")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        context.startActivity(intent)
        return "صفحه تنظیم زنگ برای ساعت " + hour + ":" + minute.toString().padStart(2, '0') + " باز شد؛ تنظیم را تأیید کن."
    }

    private fun timer(command: String): String {
        val match = Regex("(\\d+)\\s*(ثانیه|دقیقه|ساعت)").find(command)
            ?: return "مدت تایمر را بگو؛ مثلاً: تایمر ۵ دقیقه."
        val amount = match.groupValues[1].toLongOrNull() ?: return "مدت تایمر معتبر نیست."
        val seconds = when (match.groupValues[2]) {
            "ساعت" -> amount * 3600
            "دقیقه" -> amount * 60
            else -> amount
        }
        if (seconds !in 1..86400) return "مدت تایمر باید بین یک ثانیه تا ۲۴ ساعت باشد."
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "تایمر دستیار فارسی")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        context.startActivity(intent)
        return "صفحه تایمر باز شد؛ شروع آن را تأیید کن."
    }

    private fun prayerReminder(command: String): String {
        val prayer = when {
            command.contains("صبح") -> "صبح"
            command.contains("ظهر") -> "ظهر"
            command.contains("مغرب") -> "مغرب"
            command.contains("عشا") || command.contains("عشاء") -> "عشاء"
            command.contains("عصر") -> "عصر"
            else -> return "نام نماز را مشخص کن؛ مثلاً: «یادآور اذان صبح ساعت ۵:۲۰ را هر روز تنظیم کن»."
        }
        val time = Regex("""(?:ساعت\s*)?(\d{1,2})(?:[:：](\d{1,2}))?""").find(command)
            ?: return "برای ساخت یادآور اذان $prayer، ساعت را هم بگو؛ مثلاً ۵:۲۰. زمان شرعی شهر به‌صورت خودکار محاسبه نمی‌شود."
        val hour = time.groupValues[1].toIntOrNull() ?: return "ساعت معتبر نیست."
        val minute = time.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        if (hour !in 0..23 || minute !in 0..59) return "زمان واردشده معتبر نیست."
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "یادآور اذان $prayer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            if (command.contains("هر روز") || command.contains("روزانه")) {
                putIntegerArrayListExtra(
                    AlarmClock.EXTRA_DAYS,
                    arrayListOf(
                        Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
                        Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY,
                        Calendar.SATURDAY
                    )
                )
            }
        }
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val repeat = if (command.contains("هر روز") || command.contains("روزانه")) " تکرار روزانه" else ""
            "یادآور اذان $prayer برای $hour:${minute.toString().padStart(2, '0')} باز شد$repeat؛ ثبت نهایی را در برنامه ساعت تأیید کن."
        } catch (_: Exception) {
            "برنامه ساعت برای ساخت یادآور در دسترس نیست."
        }
    }

    private fun listInstalledApps(): String {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val names = context.packageManager.queryIntentActivities(query, 0)
            .map { it.loadLabel(context.packageManager).toString().trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
            .take(30)
        return if (names.isEmpty()) "فهرست برنامه‌های قابل اجرا در دسترس نیست."
        else "برنامه‌های قابل اجرا روی گوشی (تا ۳۰ مورد):\\n" + names.joinToString("، ")
    }

    private fun deviceStatus(): String {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val stats = StatFs(Environment.getDataDirectory().absolutePath)
        val freeMb = stats.availableBytes / (1024L * 1024L)
        val totalMb = stats.totalBytes / (1024L * 1024L)
        val batteryText = if (percent >= 0) "$percent٪" else "نامشخص"
        return "وضعیت دستگاه: مدل ${android.os.Build.MODEL}، اندروید ${android.os.Build.VERSION.RELEASE}، باتری $batteryText، فضای آزاد حافظه داخلی حدود $freeMb مگابایت از $totalMb مگابایت."
    }

    private fun addCalendarEvent(command: String): String {
        val timeMatch = Regex("(\\d{1,2})[:：](\\d{2})").find(command)
            ?: return "زمان رویداد را هم به شکل ساعت و دقیقه بگو؛ مثلاً ۱۴:۳۰."
        val hour = timeMatch.groupValues[1].toIntOrNull() ?: return "زمان معتبر نیست."
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: return "زمان معتبر نیست."
        if (hour !in 0..23 || minute !in 0..59) return "زمان واردشده معتبر نیست."

        val dayOffset = when {
            command.contains("پس فردا") -> 2L
            command.contains("فردا") -> 1L
            else -> 0L
        }
        val date = LocalDate.now().plusDays(dayOffset)
        val start = date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (start < System.currentTimeMillis()) return "این زمان گذشته است؛ تاریخ یا ساعت آینده را بگو."
        val title = command
            .replace("در تقویم", "")
            .replace("تقویم", "")
            .replace("یادداشت کن", "")
            .replace("ثبت کن", "")
            .replace("اضافه کن", "")
            .replace("فردا", "")
            .replace("پس فردا", "")
            .replace("امروز", "")
            .replace(timeMatch.value, "")
            .trim()
            .ifBlank { "یادآوری جدید" }

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 60 * 60 * 1000)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "فرم رویداد «" + title + "» در تقویم باز شد. پیش از ذخیره، جزئیات را بررسی کن."
    }

    private fun lockScreen(): String {
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, PersianDeviceAdminReceiver::class.java)
        if (manager.isAdminActive(admin)) {
            manager.lockNow()
            return "صفحه قفل شد."
        }
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "این مجوز فقط برای اجرای فرمان «قفل صفحه» استفاده می‌شود."
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "صفحه فعال‌سازی مجوز قفل دستگاه باز شد. فقط در صورت تمایل آن را فعال کن و سپس فرمان قفل صفحه را دوباره بگو."
    }

    private fun openSettings(action: String, message: String): String {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return message
    }

    private fun isPowerMenuCommand(text: String): Boolean {
        return listOf(
            "منوی پاور", "منوی خاموش کردن",
            "خاموش کردن گوشی", "خاموش کردن تلفن",
            "گوشی را خاموش کن", "گوشی رو خاموش کن", "گوشی خاموش کن",
            "تلفن را خاموش کن", "تلفن رو خاموش کن", "تلفن خاموش کن",
            "ریستارت", "راه اندازی مجدد", "راه‌اندازی مجدد", "restart", "power off"
        ).any { text.contains(it) }
    }

    private fun isConnectivitySettingsCommand(text: String): Boolean {
        val asksWifi = listOf("وای فای", "وای‌فای", "wifi", "wi-fi").any { text.contains(it) }
        val asksBluetooth = listOf("بلوتوث", "bluetooth").any { text.contains(it) }
        val asksToggle = listOf("روشن", "خاموش", "فعال", "غیرفعال", "تنظیمات", "وصل", "قطع").any { text.contains(it) }
        return (asksWifi || asksBluetooth) && asksToggle
    }

    private fun openConnectivitySettings(text: String): String {
        val asksWifi = listOf("وای فای", "وای‌فای", "wifi", "wi-fi").any { text.contains(it) }
        return if (asksWifi) {
            openSettings(
                Settings.ACTION_WIFI_SETTINGS,
                "تنظیمات Wi-Fi باز شد؛ به‌دلیل محدودیت اندروید، روشن یا خاموش‌کردن شبکه را خودت انتخاب کن."
            )
        } else {
            openSettings(
                Settings.ACTION_BLUETOOTH_SETTINGS,
                "تنظیمات بلوتوث باز شد؛ به‌دلیل محدودیت اندروید، روشن یا خاموش‌کردن را خودت انتخاب کن."
            )
        }
    }

    private fun setFocusMode(filter: Int, label: String): String {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.isNotificationPolicyAccessGranted) {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "برای فعال‌کردن $label، صفحهٔ مجوز «مزاحم نشوید» باز شد. پس از تأیید مجوز، فرمان را دوباره بگو."
        }
        manager.setInterruptionFilter(filter)
        return "حالت $label فعال شد. برای بازگرداندن وضعیت عادی، بگو «حالت عادی»."
    }

    /**
     * True only for commands that the app can safely perform on-device.
     * All other natural-language questions are routed to the bundled offline Gemma engine.
     */
    private fun isSearchCommand(text: String): Boolean =
        listOf("سرچ کن", "جستجو کن", "جست‌وجو کن", "در گوگل", "توی گوگل", "گوگل سرچ", "در اینترنت بگرد").any { text.contains(it) }

    private fun isPlayStoreCommand(text: String): Boolean =
        text.contains("گوگل پلی") && listOf("پیدا", "جستجو", "سرچ", "باز کن", "دانلود").any { text.contains(it) }

    private fun isOpenAppCommand(text: String): Boolean {
        val verbs = listOf("باز کن", "بازش کن", "اجرا کن", "برو تو", "برو به", "وارد شو")
        val appNames = listOf("دوربین", "بله", "واتساپ", "تلگرام", "کروم", "اینستاگرام", "یوتیوب", "گالری", "ماشین حساب", "گوگل", "شاد", "تنظیمات", "ساعت", "تقویم", "برنامه")
        return verbs.any { text.contains(it) } && appNames.any { text.contains(it) }
    }

    // Compound commands are deliberately restricted to reversible, local actions.
    // Validate the entire plan before performing any step.
    private fun compoundSteps(text: String): List<String> =
        text.split(Regex("\\s+(?:و|بعدش|سپس)\\s+")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun isSafeCompoundStep(step: String): Boolean =
        Regex("(?:چراغ(?: قوه)?|فلش)(?: را| رو)? (?:روشن|خاموش) کن").matches(step) ||
        Regex("صدا(?: را| رو)? (?:زیاد|کم) کن").matches(step)

    private fun executeCompound(text: String): String {
        val steps = compoundSteps(text)
        if (steps.size !in 2..4 || !steps.all(::isSafeCompoundStep)) {
            return "برای اجرای چند فرمان، فقط روشن/خاموش کردن چراغ‌قوه و کم/زیاد کردن صدا پشتیبانی می‌شود. فرمان‌های دیگر را جداگانه بگو."
        }
        val results = mutableListOf<String>()
        for ((index, step) in steps.withIndex()) {
            val result = execute(step)
            results.add("${index + 1}. $result")
            if (!result.endsWith("شد.")) {
                return results.joinToString("\\n") + "\\nفرمان‌های بعدی اجرا نشدند."
            }
        }
        return results.joinToString("\\n")
    }

    private fun accessibilityAction(action: Int, success: String): String {
        return when (FloatingAccessService.performAssistantGlobalAction(action)) {
            true -> success
            false -> "اندروید اجرای این فرمان را در صفحه فعلی نپذیرفت."
            null -> "برای اجرای این فرمان، دکمه شناور دستیار و دسترس‌پذیری باید فعال باشند."
        }
    }

    fun handlesLocally(command: String): Boolean {
        val text = normalize(command)
        if (text.isBlank()) return false
        if (listOf("برگرد عقب", "بازگشت", "صفحه قبل", "صفحه اصلی", "برو خانه",
                "برنامه های اخیر", "برنامه‌های اخیر", "نوار اعلان", "اعلان‌ها",
                "تنظیمات سریع", "پنل سریع", "منوی پاور", "منوی خاموش کردن",
                "اسکرین شات", "اسکرین‌شات", "عکس از صفحه").any { text.contains(it) }) return true
        if (isPowerMenuCommand(text)) return true
        if (compoundSteps(text).size > 1 && compoundSteps(text).any(::isSafeCompoundStep)) return true
        return when {
            isBaleMessageCommand(text) -> true
            Regex("(?:به|برای)\\s+.+?\\s+(?:پیام بده|پیامک بده|اس ام اس بده|اسمس بده|پیام بفرست|پیامک بفرست)").containsMatchIn(text) -> true
            listOf("زنگ بزن", "تماس بگیر", "تماس بده").any { text.contains(it) } -> true
            (text.contains("چراغ") || text.contains("فلش") || text.contains("چراغ قوه")) && (text.contains("روشن") || text.contains("خاموش")) -> true
            text.contains("صدا") && listOf("زیاد", "افزایش", "بلند", "کم", "کاهش", "پایین").any { text.contains(it) } -> true
            text.contains("اذان") || text.contains("اوقات شرعی") -> true
            text.contains("برنامه های نصب شده") || text.contains("برنامه‌های نصب‌شده") || text.contains("چه برنامه هایی دارم") -> true
            text.contains("باتری") || text.contains("حافظه خالی") -> true
            text.contains("تایمر") -> true
            text == "راهنما" || text == "کمک" || text.contains("چه کار") -> true
            text.contains("آلارم") || text.contains("بیدارم کن") || (text.contains("زنگ") && listOf("صبح", "فردا", "ساعت").any { text.contains(it) }) -> true
            text.contains("تقویم") && listOf("ثبت", "اضافه", "یادداشت").any { text.contains(it) } -> true
            listOf("قفل صفحه", "صفحه را قفل", "گوشی را قفل", "قفل کن").any { text.contains(it) } -> true
            text.contains("حالت مطالعه") || text.contains("حالت خواب") || text.contains("حالت سایلنت") || text.contains("بی صدا") || text.contains("مزاحم نشو") || text.contains("حالت عادی") -> true
            isConnectivitySettingsCommand(text) -> true
            text.contains("تنظیمات") && listOf("باز", "برو", "وارد").any { text.contains(it) } -> true
            isPlayStoreCommand(text) || isSearchCommand(text) -> true
            text.contains("دوربین") && listOf("باز", "برو", "اجرا", "وارد").any { text.contains(it) } -> true
            isOpenAppCommand(text) -> true
            text.contains("ساعت چنده") || text.contains("ساعت چند است") -> true
            text.contains("خاموش کن") || text.contains("ریستارت") || text.contains("راه اندازی مجدد") -> true
            else -> false
        }
    }

    private fun searchWeb(command: String): String {
        val query = command
            .replace("این جمله رو", "").replace("این عبارت رو", "")
            .replace("در گوگل", "").replace("توی گوگل", "").replace("گوگل سرچ", "")
            .replace("در اینترنت", "").replace("اینترنت را", "")
            .replace("سرچ کن", "").replace("جستجو کن", "").replace("جست‌وجو کن", "").replace("بگرد", "")
            .trim()
        if (query.isBlank()) return "عبارت مورد جست‌وجو را هم بگو."
        val intent = Intent(Intent.ACTION_WEB_SEARCH).apply { putExtra(SearchManager.QUERY, query); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
            else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "نتایج جست‌وجوی «" + query + "» باز شد."
        } catch (_: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "نتایج جست‌وجوی «" + query + "» باز شد."
        }
    }

    private fun searchPlayStore(command: String): String {
        val query = command.replace("برو توی", "").replace("برو به", "")
            .replace("در گوگل پلی", "").replace("توی گوگل پلی", "").replace("گوگل پلی", "")
            .replace("برنامه", "").replace("اپلیکیشن", "").replace("پیدا کن", "").replace("جستجو کن", "")
            .replace("سرچ کن", "").replace("دانلود کن", "")
            .replace(Regex("\\s+(رو|را)$"), "").trim()
        if (query.isBlank()) return "نام برنامه‌ای را که می‌خواهی در گوگل پلی پیدا کنم بگو."
        val marketUrl = "market://search?q=" + Uri.encode(query) + "&c=apps"
        return try {
            val market = Intent(Intent.ACTION_VIEW, Uri.parse(marketUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (market.resolveActivity(context.packageManager) != null) context.startActivity(market)
            else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(query) + "&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "نتایج برنامه «" + query + "» در گوگل پلی باز شد؛ نصب را خودت بررسی و تأیید کن."
        } catch (_: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(query) + "&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "صفحه جست‌وجوی گوگل پلی باز شد."
        }
    }

    private fun openCamera(): String {
        val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            if (intent.resolveActivity(context.packageManager) == null) "برنامه دوربین روی این گوشی پیدا نشد."
            else { context.startActivity(intent); "برنامه دوربین باز شد." }
        } catch (_: Exception) { "بازکردن دوربین ممکن نشد؛ برنامه دوربین گوشی را بررسی کن." }
    }

    fun execute(command: String): String {
        val text = normalize(command)
        if (text.isBlank()) return "لطفاً فرمانت را وارد کن."
        if (compoundSteps(text).size > 1 && compoundSteps(text).any(::isSafeCompoundStep)) return executeCompound(text)

        return try {
            when {
                listOf("برگرد عقب", "بازگشت", "صفحه قبل").any { text.contains(it) } ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK, "بازگشت انجام شد.")

                listOf("صفحه اصلی", "برو خانه", "برو به خانه").any { text.contains(it) } ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME, "صفحه اصلی باز شد.")

                listOf("برنامه های اخیر", "برنامه‌های اخیر", "برنامه های باز").any { text.contains(it) } ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS, "برنامه‌های اخیر باز شدند.")

                listOf("اعلان ها", "اعلان‌ها", "نوار اعلان").any { text.contains(it) } ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "پنل اعلان‌ها باز شد.")

                listOf("تنظیمات سریع", "پنل سریع", "وای فای و بلوتوث").any { text.contains(it) } ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "تنظیمات سریع باز شد.")

                isPowerMenuCommand(text) ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, "منوی پاور باز شد؛ گزینهٔ موردنظر را خودت تأیید کن.")

                text.contains("اسکرین شات") || text.contains("اسکرین‌شات") || text.contains("عکس از صفحه") ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "درخواست ثبت تصویر صفحه به اندروید داده شد.")

                isBaleMessageCommand(text) ->
                    sendBaleMessage(text)

                Regex("(?:به|برای)\\s+.+?\\s+(?:پیام بده|پیامک بده|اس ام اس بده|اسمس بده|پیام بفرست|پیامک بفرست)").containsMatchIn(text) ->
                    sendMessage(text)

                listOf("زنگ بزن", "تماس بگیر", "تماس بده").any { text.contains(it) } ->
                    makeCall(text)

                (text.contains("چراغ") || text.contains("فلش") || text.contains("چراغ قوه")) && text.contains("روشن") ->
                    flash(true)

                (text.contains("چراغ") || text.contains("فلش") || text.contains("چراغ قوه")) && text.contains("خاموش") ->
                    flash(false)

                text.contains("صدا") && listOf("زیاد", "افزایش", "بلند").any { text.contains(it) } ->
                    changeVolume(AudioManager.ADJUST_RAISE)

                text.contains("صدا") && listOf("کم", "کاهش", "پایین").any { text.contains(it) } ->
                    changeVolume(AudioManager.ADJUST_LOWER)

                text.contains("اذان") -> prayerReminder(text)

                text.contains("اوقات شرعی") ->
                    "برای محاسبهٔ دقیق اوقات شرعی، مختصات یا شهر و روش محاسبه لازم است؛ در این نسخه می‌توانم با ساعت اعلام‌شده یادآور اذان بسازم."

                text.contains("برنامه های نصب شده") || text.contains("برنامه‌های نصب‌شده") || text.contains("چه برنامه هایی دارم") ->
                    listInstalledApps()

                text.contains("باتری") || text.contains("حافظه خالی") ->
                    deviceStatus()

                text.contains("تایمر") ->
                    timer(text)

                text == "راهنما" || text == "کمک" || text.contains("چه کار") ->
                    "می‌توانم برنامه‌ها را باز کنم و فهرستشان را نشان بدهم، چراغ‌قوه و صدای رسانه را کنترل کنم، تماس و پیام را برای بررسی و تأیید آماده کنم، زنگ و تایمر و رویداد تقویم و یادآور اذان با ساعت دلخواه بسازم، وضعیت باتری و حافظه را بگویم، وب را در مرورگر جست‌وجو کنم، حالت مطالعه/خواب/سایلنت را فعال کنم و با مجوز تو صفحه را قفل یا از مسیر دسترس‌پذیری به خانه، عقب، اعلان‌ها و منوی پاور برویم. خاموش‌کردن مستقیم در اختیار برنامه نیست."

                listOf("زنگ", "هشدار", "آلارم", "بیدارم کن").any { text.contains(it) } ->
                    alarm(text)

                text.contains("تقویم") && listOf("ثبت", "اضافه", "یادداشت").any { text.contains(it) } ->
                    addCalendarEvent(text)

                listOf("قفل صفحه", "صفحه را قفل", "گوشی را قفل", "قفل کن").any { text.contains(it) } ->
                    lockScreen()

                text.contains("حالت مطالعه") ->
                    setFocusMode(NotificationManager.INTERRUPTION_FILTER_PRIORITY, "مطالعه")

                text.contains("حالت خواب") ->
                    setFocusMode(NotificationManager.INTERRUPTION_FILTER_ALARMS, "خواب")

                text.contains("حالت سایلنت") || text.contains("بی صدا") ->
                    setFocusMode(NotificationManager.INTERRUPTION_FILTER_NONE, "سایلنت")

                text.contains("حالت عادی") ->
                    setFocusMode(NotificationManager.INTERRUPTION_FILTER_ALL, "عادی")

                text.contains("مزاحم نشو") ->
                    setFocusMode(NotificationManager.INTERRUPTION_FILTER_PRIORITY, "مزاحم نشوید")

                isConnectivitySettingsCommand(text) ->
                    openConnectivitySettings(text)

                isPlayStoreCommand(text) ->
                    searchPlayStore(text)

                text.contains("دوربین") && listOf("باز", "برو", "اجرا", "وارد").any { text.contains(it) } ->
                    openCamera()

                text.contains("تنظیمات") && listOf("باز", "برو", "وارد").any { text.contains(it) } ->
                    openSettings(Settings.ACTION_SETTINGS, "تنظیمات گوشی باز شد.")

                isSearchCommand(text) ->
                    searchWeb(text)

                isOpenAppCommand(text) ->
                    openApp(text)

                text.contains("ساعت چنده") || text.contains("ساعت چند است") ->
                    "زمان فعلی: " + java.text.DateFormat.getTimeInstance(
                        java.text.DateFormat.SHORT, Locale.forLanguageTag("fa-IR")
                    ).format(Date())

                text == "سلام" || text.startsWith("سلام ") ->
                    "سلام! آماده‌ام فرمان‌های گوشی را اجرا کنم یا به پرسش‌هایت پاسخ بدهم."

                text.contains("چه کار") || text.contains("راهنما") || text.contains("کمک") ->
                    "می‌توانم برنامه‌ها را باز کنم و فهرستشان را نشان بدهم، چراغ‌قوه و صدای رسانه را کنترل کنم، تماس و پیام را برای بررسی و تأیید آماده کنم، زنگ و تایمر و رویداد تقویم و یادآور اذان با ساعت دلخواه بسازم، وضعیت باتری و حافظه را بگویم، وب را در مرورگر جست‌وجو کنم، حالت مطالعه/خواب/سایلنت را فعال کنم و با مجوز تو صفحه را قفل یا از مسیر دسترس‌پذیری به خانه، عقب، اعلان‌ها و منوی پاور برویم. خاموش‌کردن مستقیم در اختیار برنامه نیست."

                isPowerMenuCommand(text) ->
                    accessibilityAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, "منوی پاور باز شد؛ خاموش‌کردن یا راه‌اندازی مجدد را خودت تأیید کن.")

                else ->
                    EhsanCore.respond(text)
            }
        } catch (_: SecurityException) {
            "مجوز لازم داده نشده است. از تنظیمات مجوزهای برنامه آن را بررسی کن و دوباره فرمان بده."
        } catch (_: Exception) {
            "اجرای این فرمان ممکن نشد یا برنامه مرتبط روی گوشی نصب نیست."
        }
    }
}
