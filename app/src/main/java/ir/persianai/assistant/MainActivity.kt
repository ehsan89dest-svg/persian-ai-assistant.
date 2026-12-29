package ir.persianai.assistant

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(val text: String, val isUser: Boolean)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private val ttsReadyState = mutableStateOf(false)
    private val ttsStatusState = mutableStateOf("در حال آماده‌سازی صدای فارسی…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = AssistantEngine(this)
        val apertus = ApertusClient(this)

        tts = TextToSpeech(this) { status ->
            runOnUiThread {
                val speech = tts
                if (status == TextToSpeech.SUCCESS && speech != null) {
                    var result = speech.setLanguage(Locale.forLanguageTag("fa-IR"))
                    if (result < TextToSpeech.LANG_AVAILABLE) {
                        result = speech.setLanguage(Locale("fa"))
                    }
                    ttsReadyState.value = result >= TextToSpeech.LANG_AVAILABLE
                    ttsStatusState.value = if (ttsReadyState.value) {
                        "صدای فارسی آماده است"
                    } else {
                        "بستهٔ صدای فارسی روی موتور گفتار نصب نیست"
                    }
                } else {
                    ttsReadyState.value = false
                    ttsStatusState.value = "موتور گفتار در دسترس نیست"
                }
            }
        }

        setContent {
            MaterialTheme {
                PersianAssistantScreen(
                    engine = engine,
                    apertus = apertus,
                    ttsReady = ttsReadyState.value,
                    ttsStatus = ttsStatusState.value,
                    speak = { message ->
                        val speech = tts
                        if (ttsReadyState.value && speech != null) {
                            val result = speech.speak(
                                message,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "assistant_reply"
                            )
                            if (result == TextToSpeech.ERROR) {
                                android.widget.Toast.makeText(
                                    this,
                                    "پخش صدای فارسی انجام نشد. تنظیمات گفتار گوشی را بررسی کن.",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        } else {
                            android.widget.Toast.makeText(
                                this,
                                "برای شنیدن پاسخ‌ها، صدای فارسی را از دکمهٔ «نصب صدای فارسی» فعال کن.",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun PersianAssistantScreen(
    engine: AssistantEngine,
    apertus: ApertusClient,
    ttsReady: Boolean,
    ttsStatus: String,
    speak: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var voiceEnabled by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf("") }
    var hasApiKey by remember { mutableStateOf(apertus.hasApiKey()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "سلام! من دستیار هوشمند فارسی هستم. می‌توانم فرمان‌های گوشی را اجرا کنم و با هوش مصنوعی Apertus به پرسش‌هایت پاسخ بدهم.",
                false
            )
        )
    }

    fun launchVoiceRecognition(launcher: androidx.activity.compose.ManagedActivityResultLauncher<Intent, androidx.activity.result.ActivityResult>) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "فرمان یا پرسش فارسی را بگو")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            launcher.launch(intent)
        } catch (_: Exception) {
            val error = "تشخیص گفتار در دسترس نیست. سرویس تشخیص گفتار فارسی گوشی را بررسی کن."
            messages.add(ChatMessage(error, false))
            if (voiceEnabled) speak(error)
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                sendAssistantCommand(
                    command = spokenText,
                    engine = engine,
                    apertus = apertus,
                    messages = messages,
                    scope = scope,
                    voiceEnabled = voiceEnabled,
                    speak = speak,
                    setBusy = { busy = it },
                    openKeyDialog = { showKeyDialog = true }
                )
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchVoiceRecognition(voiceLauncher)
        } else {
            val error = "برای دریافت فرمان صوتی، اجازهٔ میکروفون لازم است."
            messages.add(ChatMessage(error, false))
            if (voiceEnabled) speak(error)
        }
    }

    val assistantRoleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val message = if (result.resultCode == Activity.RESULT_OK) {
            "دستیار به‌عنوان دستیار پیش‌فرض انتخاب شد."
        } else {
            "انتخاب دستیار پیش‌فرض انجام نشد. می‌توانی بعداً از تنظیمات اندروید آن را تغییر بدهی."
        }
        messages.add(ChatMessage(message, false))
        if (voiceEnabled) speak(message)
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "دستیار هوشمند فارسی",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasApiKey) "هوش مصنوعی: Apertus متصل" else "هوش مصنوعی: نیازمند کلید شخصی",
                    color = if (hasApiKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            TextButton(onClick = { showKeyDialog = true }) {
                Text(if (hasApiKey) "تنظیم اتصال" else "اتصال هوش مصنوعی")
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("پاسخ صوتی", fontSize = 14.sp)
            Spacer(Modifier.width(6.dp))
            Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
            Spacer(Modifier.weight(1f))
            Text("نسخه ۱٫۲", style = MaterialTheme.typography.labelMedium)
        }

        if (!ttsReady) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ttsStatus,
                    modifier = Modifier.weight(1f),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    } catch (_: Exception) {
                        context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                    }
                }) {
                    Text("نصب صدای فارسی")
                }
            }
        } else {
            Text(
                text = ttsStatus,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (message.isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = message.text,
                            modifier = Modifier.widthIn(max = 300.dp).padding(14.dp),
                            style = TextStyle(
                                textDirection = TextDirection.Rtl,
                                textAlign = TextAlign.Right,
                                fontSize = 16.sp
                            )
                        )
                    }
                }
            }
            if (busy) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("در حال دریافت پاسخ از Apertus…", fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("فرمان یا سؤال خود را بنویس") },
            enabled = !busy,
            singleLine = true,
            textStyle = TextStyle(textDirection = TextDirection.Rtl, textAlign = TextAlign.Right)
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = {
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        launchVoiceRecognition(voiceLauncher)
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            ) { Text("🎙 میکروفون") }

            Button(
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = {
                    val command = input.trim()
                    if (command.isNotBlank()) {
                        sendAssistantCommand(
                            command = command,
                            engine = engine,
                            apertus = apertus,
                            messages = messages,
                            scope = scope,
                            voiceEnabled = voiceEnabled,
                            speak = speak,
                            setBusy = { busy = it },
                            openKeyDialog = { showKeyDialog = true }
                        )
                        input = ""
                    }
                }
            ) { Text(if (busy) "در حال پاسخ…" else "ارسال") }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val roleManager = context.getSystemService(RoleManager::class.java)
                    if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                        assistantRoleLauncher.launch(
                            roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                        )
                    } else {
                        val message = "این نسخه اندروید انتخاب دستیار پیش‌فرض را پشتیبانی نمی‌کند."
                        messages.add(ChatMessage(message, false))
                        if (voiceEnabled) speak(message)
                    }
                } else {
                    val message = "انتخاب دستیار پیش‌فرض به اندروید ۱۰ یا جدیدتر نیاز دارد."
                    messages.add(ChatMessage(message, false))
                    if (voiceEnabled) speak(message)
                }
            }
        ) { Text("انتخاب به‌عنوان دستیار پیش‌فرض گوشی") }
    }

    if (showKeyDialog) {
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text("اتصال هوش مصنوعی Apertus") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "درگاه رسمی Public AI برای مدل Apertus تنظیم شده است. کلید API شخصی را اینجا وارد کن؛ کلید در فضای خصوصی برنامه با Android Keystore رمزگذاری می‌شود و داخل گیت‌هاب یا فایل APK نوشته نشده است.",
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("کلید API") },
                        placeholder = { Text("کلید شخصی سرویس") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    TextButton(onClick = {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.publicai.co/"))
                            )
                        } catch (_: Exception) {
                            messages.add(ChatMessage("صفحهٔ سرویس باز نشد؛ نشانی آن: https://platform.publicai.co/", false))
                        }
                    }) {
                        Text("رفتن به درگاه سرویس برای ساخت کلید")
                    }
                    Text(
                        "هر حساب جدید طبق راهنمای سرویس اعتبار آزمایشی محدود دارد؛ مصرف را در حساب سرویس کنترل کن و کلید را با دیگران به اشتراک نگذار.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hasApiKey) {
                        TextButton(onClick = {
                            apertus.clearApiKey()
                            hasApiKey = false
                            keyInput = ""
                            showKeyDialog = false
                        }) {
                            Text("حذف کلید ذخیره‌شده")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (apertus.saveApiKey(keyInput)) {
                        hasApiKey = true
                        keyInput = ""
                        showKeyDialog = false
                        val message = "کلید ذخیره شد. اتصال Apertus هنگام ارسال نخستین پرسش آزمایش می‌شود."
                        messages.add(ChatMessage(message, false))
                        if (voiceEnabled) speak(message)
                    } else {
                        messages.add(ChatMessage("کلید ذخیره نشد. متن کلید را بررسی کن و دوباره تلاش کن.", false))
                    }
                }) {
                    Text("ذخیرهٔ امن کلید")
                }
            },
            dismissButton = {
                TextButton(onClick = { showKeyDialog = false }) {
                    Text("بستن")
                }
            }
        )
    }
}

private fun sendAssistantCommand(
    command: String,
    engine: AssistantEngine,
    apertus: ApertusClient,
    messages: MutableList<ChatMessage>,
    scope: kotlinx.coroutines.CoroutineScope,
    voiceEnabled: Boolean,
    speak: (String) -> Unit,
    setBusy: (Boolean) -> Unit,
    openKeyDialog: () -> Unit
) {
    if (command.isBlank()) return
    messages.add(ChatMessage(command, true))
    if (engine.handlesLocally(command)) {
        val response = engine.execute(command)
        messages.add(ChatMessage(response, false))
        if (voiceEnabled) speak(response)
        return
    }

    if (!apertus.hasApiKey()) {
        val response = "برای پاسخ هوشمند به این پرسش، یک کلید شخصی API لازم است. اتصال Apertus را باز کن و کلید را ذخیره کن."
        messages.add(ChatMessage(response, false))
        openKeyDialog()
        if (voiceEnabled) speak(response)
        return
    }

    setBusy(true)
    scope.launch {
        val history = messages.map { message ->
            (if (message.isUser) "user" else "assistant") to message.text
        }
        val response = try {
            apertus.reply(history)
        } catch (error: Exception) {
            error.message ?: "ارتباط با Apertus انجام نشد. اینترنت و کلید سرویس را بررسی کن."
        }
        messages.add(ChatMessage(response, false))
        setBusy(false)
        if (voiceEnabled) speak(response)
    }
}
