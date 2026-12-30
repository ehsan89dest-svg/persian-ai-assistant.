package ir.persianai.assistant

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import com.oncillaai.tinyava.data.SettingsState
import com.oncillaai.tinyava.engine.PersianTextNormalizer
import com.oncillaai.tinyava.engine.SimpleAudioPlayer
import com.oncillaai.tinyava.engine.TinyAvaEngine

data class ChatMessage(val text: String, val isUser: Boolean)

class MainActivity : ComponentActivity() {
    private val speechReadyState = mutableStateOf(false)
    private val speechStatusState = mutableStateOf("موتور گفتار فارسی داخلی در حال آماده‌سازی…")
    private val speechActiveState = mutableStateOf(false)
    private lateinit var speechEngine: TinyAvaEngine
    private val audioPlayer = SimpleAudioPlayer()
    private val cancelSpeech = AtomicBoolean(false)
    private var speechJob: Job? = null
    private var speechGeneration = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = AssistantEngine(this)
        val localAi = LocalAiEngine(this)
        val aiReadyState = mutableStateOf(false)
        val aiStatusState = mutableStateOf("Gemma 3 1B داخل بستهٔ نزدیک ۱ گیگابایتی است؛ پس از نصب برای کپی مدل حدود ۸۵۰ مگابایت فضای خالی لازم است.")
        val aiProgressState = mutableStateOf(0f)
        val aiPreparingState = mutableStateOf(false)
        speechEngine = TinyAvaEngine.getInstance(this)
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { speechEngine.ensureLoaded() }
                speechReadyState.value = speechEngine.isLoaded
                speechStatusState.value = "موتور صدای فارسی داخلی آماده است؛ پخش کاملاً آفلاین"
            } catch (_: Exception) {
                speechReadyState.value = false
                speechStatusState.value = "بارگذاری موتور صدای فارسی داخلی ناموفق بود."
            }
        }
        if (localAi.hasModelCopy()) {
            aiPreparingState.value = true
            aiStatusState.value = "مدل Gemma 3 روی گوشی موجود است؛ در حال بارگذاری مغز احسان…"
            lifecycleScope.launch {
                try {
                    aiReadyState.value = localAi.loadIfPresent()
                    aiStatusState.value = if (aiReadyState.value) {
                        "هوش مصنوعی آفلاین آماده است؛ پاسخ‌ها روی همین گوشی ساخته می‌شوند."
                    } else {
                        "مدل داخل فایل نصب موجود است؛ دکمهٔ آماده‌سازی را بزن."
                    }
                } catch (error: Exception) {
                    aiStatusState.value = error.message ?: "بارگذاری مدل آفلاین ناموفق بود."
                } finally {
                    aiPreparingState.value = false
                }
            }
        }

        fun prepareOfflineAi() {
            if (aiPreparingState.value || aiReadyState.value) return
            aiPreparingState.value = true
            aiProgressState.value = 0f
            aiStatusState.value = "در حال آماده‌سازی مغز آفلاین Gemma 3 داخل برنامه…"
            lifecycleScope.launch {
                try {
                    localAi.prepareAndLoad { downloaded, total ->
                        val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        runOnUiThread {
                            aiProgressState.value = fraction
                            val percent = (fraction * 100f).toInt()
                            aiStatusState.value = "آماده‌سازی مدل: " + percent + "٪"
                        }
                    }
                    aiReadyState.value = true
                    aiProgressState.value = 1f
                    aiStatusState.value = "مغز احسان آماده است؛ گفت‌وگو به‌صورت محلی و بدون اینترنت یا API پردازش می‌شود."
                } catch (error: Exception) {
                    aiStatusState.value = error.message ?: "دریافت یا بارگذاری مدل انجام نشد."
                } finally {
                    aiPreparingState.value = false
                }
            }
        }

        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme(
                    primary = Color(0xFFDCE3EA), onPrimary = Color(0xFF15191D),
                    secondary = Color(0xFFA8B2BC), onSecondary = Color(0xFF15191D),
                    background = Color(0xFF0D1014), onBackground = Color(0xFFF0F2F4),
                    surface = Color(0xFF151A20), onSurface = Color(0xFFF0F2F4),
                    surfaceVariant = Color(0xFF242B33), onSurfaceVariant = Color(0xFFBBC5CF),
                    primaryContainer = Color(0xFF303A44), onPrimaryContainer = Color(0xFFF0F2F4)
                ) else lightColorScheme(
                    primary = Color(0xFF262C32),
                    onPrimary = Color.White,
                    secondary = Color(0xFF7C8791),
                    onSecondary = Color.White,
                    background = Color(0xFFF4F5F6),
                    onBackground = Color(0xFF20252A),
                    surface = Color.White,
                    onSurface = Color(0xFF20252A),
                    surfaceVariant = Color(0xFFE7EAED),
                    onSurfaceVariant = Color(0xFF59636D),
                    primaryContainer = Color(0xFFE2E6E9),
                    onPrimaryContainer = Color(0xFF20252A)
                )
            ) {
                PersianAssistantScreen(
                    engine = engine,
                    localAi = localAi,
                    aiReady = aiReadyState.value,
                    aiStatus = aiStatusState.value,
                    aiProgress = aiProgressState.value,
                    aiPreparing = aiPreparingState.value,
                    prepareOfflineAi = { prepareOfflineAi() },
                    speechReady = speechReadyState.value,
                    speechStatus = speechStatusState.value,
                    speaking = speechActiveState.value,
                    speak = { message -> speakPersian(message) },
                    stopSpeaking = { stopPersianSpeech() }
                )
            }
        }
        requestPermissionFromIntent(intent)
    }

    companion object {
        const val EXTRA_RUNTIME_PERMISSION = "ir.persianai.assistant.extra.RUNTIME_PERMISSION"
        private const val REQUEST_RUNTIME_PERMISSION = 7401
    }

    private fun requestPermissionFromIntent(source: Intent?) {
        val permission = source?.getStringExtra(EXTRA_RUNTIME_PERMISSION) ?: return
        source.removeExtra(EXTRA_RUNTIME_PERMISSION)
        val allowed = setOf(
            Manifest.permission.CAMERA,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.RECORD_AUDIO
        )
        if (permission !in allowed) return
        window.decorView.post {
            if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                android.widget.Toast.makeText(this, "مجوز لازم از قبل فعال است؛ فرمان را دوباره بگو.", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions(arrayOf(permission), REQUEST_RUNTIME_PERMISSION)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestPermissionFromIntent(intent)
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_RUNTIME_PERMISSION) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            val message = if (granted) "مجوز فعال شد؛ فرمان قبلی را دوباره بگو." else "مجوز داده نشد؛ این فرمان بدون آن اجرا نمی‌شود."
            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun speakPersian(text: String) {
        if (!speechReadyState.value || !speechEngine.isLoaded) {
            android.widget.Toast.makeText(this, "موتور صدای فارسی داخلی هنوز آماده نشده است.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        stopPersianSpeech()
        cancelSpeech.set(false)
        val generation = ++speechGeneration
        speechActiveState.value = true
        speechJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val sentences = PersianTextNormalizer.splitSentences(text).ifEmpty { listOf(text) }
                val settings = SettingsState()
                for (sentence in sentences) {
                    if (cancelSpeech.get()) break
                    val samples = speechEngine.synthesizeSentence(
                        rawSentence = sentence,
                        settings = settings,
                        isCancelled = { cancelSpeech.get() }
                    )
                    if (cancelSpeech.get()) break
                    if (samples.isNotEmpty()) {
                        audioPlayer.playBlocking(speechEngine.floatToPcm16Bytes(samples)) { cancelSpeech.get() }
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(this@MainActivity, "تولید یا پخش صدای فارسی انجام نشد.", android.widget.Toast.LENGTH_LONG).show()
                }
            } finally {
                withContext(Dispatchers.Main) { if (speechGeneration == generation) speechActiveState.value = false }
            }
        }
    }

    private fun stopPersianSpeech() {
        speechGeneration++
        cancelSpeech.set(true)
        speechActiveState.value = false
        speechJob?.cancel()
        speechJob = null
        audioPlayer.stop()
    }

    override fun onDestroy() {
        stopPersianSpeech()
        super.onDestroy()
    }
}

@Composable
private fun PersianAssistantScreen(
    engine: AssistantEngine,
    localAi: LocalAiEngine,
    aiReady: Boolean,
    aiStatus: String,
    aiProgress: Float,
    aiPreparing: Boolean,
    prepareOfflineAi: () -> Unit,
    speechReady: Boolean,
    speechStatus: String,
    speaking: Boolean,
    speak: (String) -> Unit,
    stopSpeaking: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var showSetup by remember { mutableStateOf(!context.getSharedPreferences("assistant_setup", android.content.Context.MODE_PRIVATE).getBoolean("seen", false)) }
    val chatPrefs = remember {
        context.getSharedPreferences("assistant_chat", android.content.Context.MODE_PRIVATE)
    }
    val welcomeMessage = ChatMessage(
        "سلام! من احسان هستم؛ دستیار فارسی آفلاین تو. گفت‌وگو روی همین گوشی انجام می‌شود و برای فرمان‌های حساس، اجازه و تأیید تو لازم است.",
        false
    )
    val messages = remember {
        val restored = runCatching {
            val array = JSONArray(chatPrefs.getString("messages", "[]"))
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val value = item.optString("text")
                if (value.isBlank()) null else ChatMessage(value, item.optBoolean("isUser"))
            }
        }.getOrDefault(emptyList())
        mutableStateListOf<ChatMessage>().apply {
            if (restored.isEmpty()) add(welcomeMessage) else addAll(restored.takeLast(100))
        }
    }
    LaunchedEffect(messages.size) {
        val array = JSONArray()
        messages.takeLast(100).forEach { item ->
            array.put(JSONObject().put("text", item.text).put("isUser", item.isUser))
        }
        chatPrefs.edit().putString("messages", array.toString()).apply()
    }

    var input by remember { mutableStateOf("") }
    var showControls by remember { mutableStateOf(false) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(messages.size, busy) {
        val count = messages.size + if (busy) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    fun handleCommand(command: String) {
        sendAssistantCommand(
            command = command,
            engine = engine,
            localAi = localAi,
            aiReady = aiReady,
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
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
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

    if (showSetup) {
        AlertDialog(
            onDismissRequest = { showSetup = false },
            title = { Text("راه‌اندازی دستیار فارسی") },
            text = { Text("بستهٔ نصب نزدیک ۱ گیگابایت است و پس از نصب برای کپی مدل داخلی حدود ۸۵۰ مگابایت فضای خالی دیگر لازم می‌شود. برای فرمان صوتی اجازهٔ میکروفون لازم است. با فعال‌کردن دسترس‌پذیری، کنترل بین‌برنامه‌ای اختیاری می‌شود. پردازش چت روی گوشی انجام می‌شود و برنامه مجوز اینترنت ندارد. پیام‌ها ابتدا پیش‌نویس می‌شوند و ارسال فقط با عبارت دقیق «تأیید ارسال» و بررسی گیرنده و متن انجام می‌شود. صدای پاسخ فارسی کاملاً داخلی است؛ تشخیص گفتار ورودی به سرویس گوشی وابسته است و گزینهٔ ترجیح آفلاین، آفلاین‌بودن آن را تضمین نمی‌کند.") },
            confirmButton = {
                TextButton(onClick = {
                    context.getSharedPreferences("assistant_setup", android.content.Context.MODE_PRIVATE).edit().putBoolean("seen", true).apply()
                    showSetup = false
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) { Text("متوجه شدم و ادامه") }
            },
            dismissButton = { TextButton(onClick = { showSetup = false }) { Text("بعداً") } }
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("احسان | دستیار فارسی", fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                Text("Gemma 3 1B · اجرای محلی · بدون API یا مجوز اینترنت", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { showControls = !showControls }) { Text("تنظیمات") }
        }
        Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
            AssistantOrb(isThinking = busy, isSpeaking = speaking)
        }
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (aiReady) "● موتور آفلاین آماده" else "○ موتور آفلاین آماده نیست", modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(when { busy -> "در حال پردازش آفلاین…"; speaking -> "در حال صحبت…"; else -> "آماده برای فرمان یا پرسش فارسی" },
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!aiReady) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    aiStatus,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (aiPreparing) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = aiProgress,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = prepareOfflineAi, modifier = Modifier.fillMaxWidth()) {
                        Text("آماده‌سازی مغز آفلاین احسان")
                    }
                }
            }
        }
        if (showControls) {
            Text(aiStatus, fontSize = 11.sp)
            Text(speechStatus, fontSize = 11.sp)
            Text("مغز گفت‌وگو و صدای خروجی: آفلاین · جست‌وجوی وب: اینترنت‌دار · ورودی گفتار: سرویس گوشی با ترجیح آفلاین · پیام: تأیید کاربر", fontSize = 11.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("پاسخ صوتی", fontSize = 13.sp)
                Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
                TextButton(onClick = stopSpeaking) { Text("توقف") }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            state = listState,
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
                        Text("در حال فکر کردن…", fontSize = 13.sp)
                    }
                }
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("پرسش یا فرمان") },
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

        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: Exception) {
                    messages.add(ChatMessage("تنظیمات دسترس‌پذیری این گوشی باز نشد.", false))
                }
            }
        ) { Text("فعال‌سازی کنترل برنامه‌ها و بله") }
        Text(
            "برای استفاده از کنترل بین‌برنامه‌ای، دسترس‌پذیری را آگاهانه فعال کن. پیام ابتدا پیش‌نویس می‌شود؛ با فرمان صوتی «تأیید ارسال» ارسال را تأیید می‌کنی.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
        )
    }


}

@Composable
private fun AssistantOrb(isThinking: Boolean, isSpeaking: Boolean) {
    val transition = rememberInfiniteTransition(label = "assistant-orbit")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    isThinking -> 1700
                    isSpeaking -> 3600
                    else -> 8500
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "assistant-orbit-rotation"
    )
    val counterRotation by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isThinking) 2600 else 11000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "assistant-counter-orbit"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = if (isThinking || isSpeaking) 1.075f else 1.035f,
        animationSpec = infiniteRepeatable(
            tween(
                durationMillis = when {
                    isThinking -> 520
                    isSpeaking -> 900
                    else -> 2600
                }
            ),
            RepeatMode.Reverse
        ),
        label = "orb-pulse"
    )
    Box(modifier = Modifier.size(208.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(198.dp).rotate(rotation)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val ringRadius = size.minDimension * 0.47f
            drawCircle(
                Color(0xFFB8B8B8).copy(alpha = 0.72f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
            drawArc(
                color = Color(0xFF343A40).copy(alpha = 0.82f),
                startAngle = 26f,
                sweepAngle = 112f,
                useCenter = false,
                topLeft = Offset(size.width * 0.08f, size.height * 0.08f),
                size = Size(size.width * 0.84f, size.height * 0.84f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0xFF7E8993).copy(alpha = 0.9f),
                startAngle = 205f,
                sweepAngle = 56f,
                useCenter = false,
                topLeft = Offset(size.width * 0.15f, size.height * 0.15f),
                size = Size(size.width * 0.70f, size.height * 0.70f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
            drawCircle(
                Color(0xFF20252A),
                radius = 4.dp.toPx(),
                center = Offset(size.width * 0.5f, size.height * 0.025f)
            )
        }
        Canvas(modifier = Modifier.size(166.dp).rotate(counterRotation)) {
            val bounds = Size(size.width * 0.92f, size.height * 0.92f)
            drawArc(
                color = Color(0xFF929BA3).copy(alpha = 0.8f),
                startAngle = 72f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(size.width * 0.04f, size.height * 0.04f),
                size = bounds,
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )
            drawCircle(
                Color(0xFF555D65),
                radius = 3.dp.toPx(),
                center = Offset(size.width * 0.91f, size.height * 0.5f)
            )
        }
        Box(
            modifier = Modifier
                .size((126f * pulse).dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            Color.White,
                            Color(0xFFE7E9EB),
                            Color(0xFFB7BEC4),
                            Color(0xFF666F77),
                            Color(0xFF171B20)
                        )
                    ),
                    CircleShape
                )
        )
        Box(
            modifier = Modifier
                .offset(x = (-24).dp, y = (-27).dp)
                .size(22.dp)
                .background(Color.White.copy(alpha = 0.58f), CircleShape)
        )
    }
}

private fun sendAssistantCommand(
    command: String,
    engine: AssistantEngine,
    localAi: LocalAiEngine,
    aiReady: Boolean,
    messages: MutableList<ChatMessage>,
    scope: CoroutineScope,
    voiceEnabled: Boolean,
    speak: (String) -> Unit,
    setBusy: (Boolean) -> Unit
) {
    val clean = command.trim()
    if (clean.isBlank()) return
    messages.add(ChatMessage(clean, true))

    val normalized = clean.lowercase(Locale.forLanguageTag("fa")).trim().trimEnd('!', '！', '؟', '?', '.', ' ')
    val quick = when (normalized) {
        "سلام", "سلام خوبی", "سلام خوبی؟", "درود", "سلام چطوری", "صبح بخیر", "شب بخیر" -> "سلام! 😊 خوبی؟ چطور کمکت کنم؟"
        "خوبی", "چطوری", "حالت چطوره" -> "ممنون، آماده‌ام کمکت کنم!"
        "ممنون", "مرسی", "خیلی ممنون" -> "خواهش می‌کنم!"
        "تو کی هستی", "تو چی هستی", "اسمت چیه" -> "من احسان هستم؛ مغز آفلاین دستیار فارسی. می‌توانم پرسش‌ها را پاسخ بدهم و فرمان‌های مجاز گوشی را اجرا کنم."
        else -> null
    }
    if (quick != null) {
        messages.add(ChatMessage(quick, false))
        if (voiceEnabled) speak(quick)
        return
    }
    val deterministicAnswer = EhsanCore.answer(clean)
    if (deterministicAnswer != null) {
        messages.add(ChatMessage(deterministicAnswer, false))
        if (voiceEnabled) speak(deterministicAnswer)
        return
    }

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

    if (!aiReady) {
        val response = "برای فعال‌شدن چت آفلاین، دکمهٔ آماده‌سازی مدل داخلی را بزن. مدل از بستهٔ برنامه روی گوشی کپی می‌شود و اینترنت لازم ندارد. فرمان‌های پشتیبانی‌شده بدون آماده‌سازی مدل هم کار می‌کنند."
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
            localAi.reply(history)
        } catch (error: Exception) {
            error.message ?: "پاسخ‌گویی آفلاین ناموفق بود. حافظهٔ آزاد گوشی و آماده‌بودن مدل را بررسی کن."
        }
        messages.add(ChatMessage(response, false))
        setBusy(false)
        if (voiceEnabled) speak(response)
    }
}
