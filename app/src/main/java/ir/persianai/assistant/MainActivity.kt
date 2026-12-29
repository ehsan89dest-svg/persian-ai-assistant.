package ir.persianai.assistant

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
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
        val baleAi = BaleAiClient(this)

        tts = TextToSpeech(this) { status ->
            runOnUiThread {
                val speech = tts
                if (status == TextToSpeech.SUCCESS && speech != null) {
                    var result = speech.setLanguage(Locale.forLanguageTag("fa-IR"))
                    if (result < TextToSpeech.LANG_AVAILABLE) result = speech.setLanguage(Locale("fa"))
                    ttsReadyState.value = result >= TextToSpeech.LANG_AVAILABLE
                    ttsStatusState.value = if (ttsReadyState.value) {
                        speech.setSpeechRate(0.96f)
                        "صدای فارسی آماده است"
                    } else {
                        "صدای فارسی روی موتور گفتار این گوشی نصب نیست"
                    }
                } else {
                    ttsReadyState.value = false
                    ttsStatusState.value = "موتور گفتار گوشی در دسترس نیست"
                }
            }
        }

        setContent {
            MaterialTheme {
                PersianAssistantScreen(
                    engine = engine,
                    baleAi = baleAi,
                    ttsReady = ttsReadyState.value,
                    ttsStatus = ttsStatusState.value,
                    speak = { message ->
                        val speech = tts
                        if (ttsReadyState.value && speech != null) {
                            if (speech.speak(message, TextToSpeech.QUEUE_FLUSH, null, "persian_assistant_reply") == TextToSpeech.ERROR) {
                                android.widget.Toast.makeText(this, "پخش پاسخ صوتی انجام نشد.", android.widget.Toast.LENGTH_LONG).show()
                            }
                        } else {
                            android.widget.Toast.makeText(this, "برای پاسخ صوتی، صدای فارسی را در تنظیمات گفتار گوشی نصب کن.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    stopSpeaking = { tts?.stop() }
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
private fun PersianAssistantScreen(
    engine: AssistantEngine,
    baleAi: BaleAiClient,
    ttsReady: Boolean,
    ttsStatus: String,
    speak: (String) -> Unit,
    stopSpeaking: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "سلام! من دستیار هوشمند فارسی‌ات هستم. می‌توانی طبیعی صحبت کنی؛ پرسش‌ها از Bale AI و Apertus پاسخ می‌گیرند و فرمان‌های پشتیبانی‌شده را خود گوشی اجرا می‌کند.",
                false
            )
        )
    }

    var input by remember { mutableStateOf("") }
    var voiceEnabled by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var serverAddressInput by remember { mutableStateOf(baleAi.address()) }
    var serverStatus by remember { mutableStateOf("در حال بررسی سرور Bale AI…") }
    var checkingServer by remember { mutableStateOf(false) }

    fun checkServer() {
        checkingServer = true
        scope.launch {
            serverStatus = try {
                baleAi.healthCheck()
            } catch (error: Exception) {
                error.message ?: "سرور در دسترس نیست."
            }
            checkingServer = false
        }
    }

    LaunchedEffect(Unit) { checkServer() }

    fun handleCommand(command: String) {
        sendAssistantCommand(
            command = command,
            engine = engine,
            baleAi = baleAi,
            messages = messages,
            scope = scope,
            voiceEnabled = voiceEnabled,
            speak = speak,
            setBusy = { busy = it }
        )
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spokenText.isNullOrBlank()) handleCommand(spokenText)
        }
    }

    fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "فرمان یا پرسش فارسی را بگو")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            val message = "سرویس تشخیص گفتار روی این گوشی در دسترس نیست."
            messages.add(ChatMessage(message, false))
            if (voiceEnabled) speak(message)
        }
    }

    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecognition() else {
            val message = "برای دریافت فرمان صوتی باید اجازه میکروفون را بدهی."
            messages.add(ChatMessage(message, false))
            if (voiceEnabled) speak(message)
        }
    }

    val assistantRoleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val message = if (result.resultCode == Activity.RESULT_OK) {
            "دستیار فارسی به‌عنوان دستیار پیش‌فرض انتخاب شد."
        } else {
            "انتخاب دستیار پیش‌فرض انجام نشد؛ می‌توانی بعداً از تنظیمات اندروید اقدام کنی."
        }
        messages.add(ChatMessage(message, false))
        if (voiceEnabled) speak(message)
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("دستیار هوشمند فارسی", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = serverStatus,
                    fontSize = 11.sp,
                    color = if (serverStatus.contains("برقرار")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = {
                serverAddressInput = baleAi.address()
                showServerDialog = true
            }) { Text("تنظیم سرور") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("پاسخ صوتی", fontSize = 13.sp)
            Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { checkServer() }, enabled = !checkingServer) {
                Text(if (checkingServer) "بررسی…" else "آزمایش اتصال")
            }
            TextButton(onClick = stopSpeaking) { Text("توقف صدا") }
        }

        if (!ttsReady) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ttsStatus, modifier = Modifier.weight(1f), fontSize = 11.sp)
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    } catch (_: Exception) {
                        try { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (_: Exception) { }
                    }
                }) { Text("نصب صدای فارسی") }
            }
        } else {
            Text(ttsStatus, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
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
                            modifier = Modifier.widthIn(max = 310.dp).padding(13.dp),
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("در حال دریافت پاسخ از Bale AI و Apertus…", fontSize = 13.sp)
                    }
                }
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("هر چیزی می‌خواهی بپرس یا فرمان بده…") },
            enabled = !busy,
            minLines = 1,
            maxLines = 4,
            textStyle = TextStyle(textDirection = TextDirection.Rtl, textAlign = TextAlign.Right)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = {
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        startVoiceRecognition()
                    } else {
                        microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            ) { Text("🎙 صحبت کن") }
            Button(
                modifier = Modifier.weight(1f),
                enabled = !busy && input.isNotBlank(),
                onClick = {
                    val command = input.trim()
                    input = ""
                    handleCommand(command)
                }
            ) { Text("ارسال") }
        }

        Spacer(Modifier.height(5.dp))
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val roleManager = context.getSystemService(RoleManager::class.java)
                    if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                        assistantRoleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                    } else {
                        val message = "این نسخه اندروید نقش دستیار پیش‌فرض را پشتیبانی نمی‌کند."
                        messages.add(ChatMessage(message, false))
                        if (voiceEnabled) speak(message)
                    }
                } else {
                    val message = "انتخاب دستیار پیش‌فرض به اندروید ۱۰ یا جدیدتر نیاز دارد."
                    messages.add(ChatMessage(message, false))
                    if (voiceEnabled) speak(message)
                }
            }
        ) { Text("انتخاب به‌عنوان دستیار پیش‌فرض") }
    }

    if (showServerDialog) {
        AlertDialog(
            onDismissRequest = { showServerDialog = false },
            title = { Text("اتصال به Bale AI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "اگر Termux و برنامه روی همین گوشی هستند، نشانی پیش‌فرض localhost:5000 را نگه دار. برای سرور روی دستگاه دیگر، فقط نشانی HTTPS امن را وارد کن.",
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = serverAddressInput,
                        onValueChange = { serverAddressInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("نشانی سرور") },
                        placeholder = { Text(BaleAiClient.DEFAULT_BASE_URL) }
                    )
                    Text("برای این اتصال هیچ کلید جداگانه‌ای لازم نیست. سرور قبلی Bale AI باید در حال اجرا باشد.", fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (baleAi.saveAddress(serverAddressInput)) {
                        showServerDialog = false
                        serverStatus = "نشانی ذخیره شد؛ در حال بررسی سرور…"
                        checkServer()
                    } else {
                        serverStatus = "نشانی نامعتبر است؛ localhost یا HTTPS وارد کن."
                    }
                }) { Text("ذخیره و آزمایش") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        baleAi.resetAddress()
                        serverAddressInput = BaleAiClient.DEFAULT_BASE_URL
                        showServerDialog = false
                        checkServer()
                    }) { Text("بازگشت به سرور همین گوشی") }
                    TextButton(onClick = { showServerDialog = false }) { Text("بستن") }
                }
            }
        )
    }
}

private fun sendAssistantCommand(
    command: String,
    engine: AssistantEngine,
    baleAi: BaleAiClient,
    messages: MutableList<ChatMessage>,
    scope: CoroutineScope,
    voiceEnabled: Boolean,
    speak: (String) -> Unit,
    setBusy: (Boolean) -> Unit
) {
    val clean = command.trim()
    if (clean.isBlank()) return
    messages.add(ChatMessage(clean, true))

    if (engine.handlesLocally(clean)) {
        val response = try {
            engine.execute(clean)
        } catch (_: SecurityException) {
            "برای اجرای این فرمان اجازه لازم از اندروید داده نشده است."
        } catch (_: Exception) {
            "اجرای فرمان ممکن نشد. برنامه یا مجوز مربوط را بررسی کن."
        }
        messages.add(ChatMessage(response, false))
        if (voiceEnabled) speak(response)
        return
    }

    setBusy(true)
    scope.launch {
        val history = messages.map { message ->
            (if (message.isUser) "user" else "assistant") to message.text
        }
        val response = try {
            baleAi.reply(history)
        } catch (error: Exception) {
            error.message ?: "ارتباط با Bale AI انجام نشد. وضعیت سرور را بررسی کن."
        }
        messages.add(ChatMessage(response, false))
        setBusy(false)
        if (voiceEnabled) speak(response)
    }
}
