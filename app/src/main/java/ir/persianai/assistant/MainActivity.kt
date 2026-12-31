package ir.persianai.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

data class ChatMessage(val text: String, val isUser: Boolean)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private val ttsReadyState = mutableStateOf(false)
    private val speakingState = mutableStateOf(false)
    private val ttsStatusState = mutableStateOf("در حال آماده‌سازی صدای فارسی…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this) { status ->
            runOnUiThread {
                val speech = tts
                if (status == TextToSpeech.SUCCESS && speech != null) {
                    val languageResult = speech.setLanguage(Locale.forLanguageTag("fa-IR"))
                    ttsReadyState.value = languageResult >= TextToSpeech.LANG_AVAILABLE
                    ttsStatusState.value = if (ttsReadyState.value) {
                        speech.setSpeechRate(0.96f)
                        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) { runOnUiThread { speakingState.value = true } }
                            override fun onDone(utteranceId: String?) { runOnUiThread { speakingState.value = false } }
                            override fun onError(utteranceId: String?) { runOnUiThread { speakingState.value = false } }
                        })
                        "موتور گفتار فارسی آماده است"
                    } else {
                        "صدای فارسی روی موتور گفتار گوشی نصب نیست"
                    }
                } else {
                    ttsReadyState.value = false
                    ttsStatusState.value = "موتور گفتار گوشی در دسترس نیست"
                }
            }
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF79D7F2),
                    secondary = Color(0xFFB8C6D1),
                    background = Color(0xFF0A0D12),
                    surface = Color(0xFF151B23),
                    surfaceVariant = Color(0xFF202833)
                )
            ) {
                AliAssistantScreen(
                    ttsReady = ttsReadyState.value,
                    ttsStatus = ttsStatusState.value,
                    speaking = speakingState.value,
                    speak = { speakPersian(it) },
                    stopSpeaking = { tts?.stop(); speakingState.value = false }
                )
            }
        }
    }

    private fun speakPersian(text: String) {
        val speech = tts
        if (ttsReadyState.value && speech != null) {
            speech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ali_reply")
        } else {
            Toast.makeText(
                this,
                "برای پاسخ صوتی، صدای فارسی را در تنظیمات گفتار گوشی نصب کن.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun AliAssistantScreen(
    ttsReady: Boolean,
    ttsStatus: String,
    speaking: Boolean,
    speak: (String) -> Unit,
    stopSpeaking: () -> Unit
) {
    val context = LocalContext.current
    val deviceEngine = remember(context) { AssistantEngine(context) }
    val brain = remember { AliBrain() }
    val executor = remember { AhmedRunner(deviceEngine) }

    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "سلام! من علی هستم. روی گوی بزن و فارسی صحبت کن، یا فرمانت را بنویس. احمد مراحل اجرای کار را در پنجرهٔ زنده نشان می‌دهد.",
                false
            )
        )
    }
    val liveSteps = remember {
        mutableStateListOf(
            "علی آمادهٔ دریافت درخواست است.",
            "حسین: کتابخانهٔ پاسخ‌های کوتاه و راهنما فعال است.",
            "احمد: منتظر فرمان اجرایی."
        )
    }

    val chatScroll = rememberScrollState()
    val stepScroll = rememberScrollState()
    LaunchedEffect(messages.size) { chatScroll.animateScrollTo(chatScroll.maxValue) }
    LaunchedEffect(liveSteps.size, liveSteps.lastOrNull()) { stepScroll.animateScrollTo(stepScroll.maxValue) }
    var input by rememberSaveable { mutableStateOf("") }
    var currentTask by remember { mutableStateOf("در انتظار فرمان") }
    var liveStatus by remember { mutableStateOf("آماده") }
    var voiceEnabled by remember { mutableStateOf(true) }
    var isListening by remember { mutableStateOf(false) }
    var micActive by remember { mutableStateOf(false) }
    var continuous by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }
    var rmsLevel by remember { mutableFloatStateOf(0f) }
    var speechStatus by remember { mutableStateOf("برای شروع گفتار، گوی را لمس کن.") }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            try {
                SpeechRecognizer.createSpeechRecognizer(context)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    fun addStep(step: String) {
        liveSteps.add(step)
        while (liveSteps.size > 9) liveSteps.removeAt(0)
    }

    fun addAssistantReply(reply: String) {
        messages.add(ChatMessage(reply, false))
        while (messages.size > 60) messages.removeAt(0)
        if (voiceEnabled) speak(reply)
    }

    fun sendToChatGPT(prompt: String): Boolean {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, prompt)
        }
        val targeted = Intent(share).setPackage("com.openai.chatgpt")
        return try {
            context.startActivity(targeted)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(Intent.createChooser(share, "ارسال پرسش به ChatGPT"))
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            try {
                context.startActivity(Intent.createChooser(share, "ارسال پرسش به ChatGPT"))
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun handleCommand(raw: String) {
        val command = raw.trim()
        if (command.isBlank()) return

        messages.add(ChatMessage(command, true))
        currentTask = command
        liveSteps.clear()
        liveStatus = "در حال تحلیل"
        addStep("۱. درخواست به علی رسید.")
        addStep("۲. علی متن و هدف درخواست را تحلیل می‌کند.")

        val decision = brain.analyze(command, deviceEngine)
        addStep("۳. " + decision.explanation)

        when (decision.route) {
            AliRoute.QUICK_ANSWER -> {
                addStep("۴. پاسخ از کتابخانهٔ حسین پیدا شد.")
                liveStatus = "پاسخ آماده شد"
                addAssistantReply(decision.answer ?: "پاسخی در کتابخانه پیدا نشد.")
            }

            AliRoute.PHONE_ACTION -> {
                addStep("۴. فرمان به احمد سپرده شد.")
                liveStatus = "احمد در حال اجرا"
                val reply = executor.execute(command) { step ->
                    addStep(step)
                }
                liveStatus = "فرمان پردازش شد"
                addAssistantReply(reply)
            }

            AliRoute.CHATGPT -> {
                addStep("۴. پاسخ آمادهٔ محلی پیدا نشد؛ حسین درخواست را به ChatGPT واگذار کرد.")
                val opened = sendToChatGPT(command)
                val reply = if (opened) {
                    "متن پرسش به ChatGPT فرستاده شد. در برنامهٔ ChatGPT دکمهٔ ارسال را بزن؛ پاسخ آنجا نمایش داده می‌شود. این نسخه پاسخ ChatGPT را به‌طور خودکار به صفحهٔ علی برنمی‌گرداند."
                } else {
                    "برنامهٔ ChatGPT در دسترس نیست. ChatGPT را نصب یا به‌روزرسانی کن و دوباره تلاش کن."
                }
                addStep(if (opened) "۵. صفحهٔ اشتراک‌گذاری ChatGPT باز شد." else "۵. برنامهٔ ChatGPT پیدا نشد.")
                liveStatus = if (opened) "منتقل شد به ChatGPT" else "ChatGPT در دسترس نیست"
                addAssistantReply(reply)
            }
        }

        speechStatus = "آمادهٔ فرمان بعدی"
    }

    DisposableEffect(context, speechRecognizer) {
        val owner = context as? ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                continuous = false
                micActive = false
                isListening = false
                rmsLevel = 0f
                speechRecognizer?.cancel()
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    val latestHandleCommand by rememberUpdatedState(newValue = { command: String -> handleCommand(command) })

    DisposableEffect(speechRecognizer) {
        if (speechRecognizer != null) {
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    speechStatus = "دارم گوش می‌دهم…"
                    liveStatus = "در حال شنیدن"
                }

                override fun onBeginningOfSpeech() {
                    speechStatus = "صدایت دریافت شد…"
                }

                override fun onRmsChanged(rmsdB: Float) { rmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    micActive = false
                    rmsLevel = 0f
                    isListening = false
                    speechStatus = "در حال تبدیل گفتار به متن…"
                    liveStatus = "در حال پردازش گفتار"
                }

                override fun onError(error: Int) {
                    micActive = false
                    rmsLevel = 0f
                    isListening = false
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || error == SpeechRecognizer.ERROR_CLIENT) continuous = false
                    retryKey++
                    speechStatus = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "گفتار تشخیص داده نشد؛ دوباره امتحان کن."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "سرویس تشخیص گفتار به اینترنت یا سرویس صوتی نیاز دارد."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "اجازهٔ میکروفون داده نشده است."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "میکروفون مشغول است؛ لحظه‌ای دیگر تلاش کن."
                        else -> "تشخیص گفتار انجام نشد. دوباره تلاش کن."
                    }
                    liveStatus = "آماده"
                }

                override fun onResults(results: Bundle?) {
                    micActive = false
                    rmsLevel = 0f
                    isListening = false
                    retryKey++
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    if (!spoken.isNullOrBlank()) {
                        speechStatus = "فرمان دریافت شد."
                        latestHandleCommand(spoken)
                    } else {
                        speechStatus = "متن گفتار خالی بود؛ دوباره بگو."
                        liveStatus = "آماده"
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }

        onDispose {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
        }
    }

    fun startListening() {
        if (speechRecognizer == null) {
            speechStatus = "سرویس تشخیص گفتار روی این گوشی پیدا نشد."
            liveStatus = "گفتار در دسترس نیست"
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        if (micActive || speaking) return
        try {
            micActive = true
            speechRecognizer.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            micActive = false
            continuous = false
            speechStatus = "شروع تشخیص گفتار ممکن نشد."
            liveStatus = "آماده"
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening() else {
            speechStatus = "برای فرمان صوتی باید اجازهٔ میکروفون را بدهی."
        }
    }

    LaunchedEffect(continuous, retryKey, speaking, micActive) {
        if (continuous && !speaking && !micActive) {
            delay(1200)
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
            else continuous = false
        }
    }

    fun requestListening() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF090C11), Color(0xFF111923), Color(0xFF080B10))
                )
            )
            .safeDrawingPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("دستیار علی", color = Color(0xFFE8F1F7), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("حسین • کتابخانه دانش     احمد • اجرای فرمان", color = Color(0xFF9AAAB8), fontSize = 11.sp)
            }
            Text(
                text = liveStatus,
                color = Color(0xFF85DDF7),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(5.dp))
        VoiceOrb(
            listening = isListening,
            speaking = speaking,
            level = rmsLevel,
            onClick = { requestListening() }
        )
        Text(
            text = speechStatus,
            color = Color(0xFFB9C7D2),
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("پاسخ صوتی", color = Color(0xFFD5E0E8), fontSize = 12.sp)
            Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
            TextButton(onClick = stopSpeaking) { Text("توقف صدا") }
            if (!ttsReady) {
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    } catch (_: Exception) {
                        Toast.makeText(context, "تنظیمات گفتار گوشی را باز کن و صدای فارسی را بررسی کن.", Toast.LENGTH_LONG).show()
                    }
                }) { Text("نصب صدای فارسی") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = continuous, onCheckedChange = { enabled ->
                continuous = enabled
                if (enabled) requestListening()
                else { speechRecognizer?.cancel(); micActive = false; isListening = false; rmsLevel = 0f }
            })
            Text("شنیدن پیوسته در همین صفحه", color = Color(0xFFD5E0E8), fontSize = 12.sp)
        }
        Text(
            text = ttsStatus,
            color = if (ttsReady) Color(0xFF8FDDBB) else Color(0xFFF3C37B),
            fontSize = 10.sp
        )

        Spacer(Modifier.height(7.dp))
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF171F29)),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF344553))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("احمد | اجرای زنده", color = Color(0xFFE8F1F7), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(currentTask, color = Color(0xFF9BAFBD), fontSize = 11.sp, maxLines = 1)
                    }
                    Surface(
                        color = Color(0xFF173B43),
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        Text(
                            liveStatus,
                            color = Color(0xFF8AE2F1),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            fontSize = 10.sp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Divider(color = Color(0xFF33424F))
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(stepScroll),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    liveSteps.forEach { step ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text("›", color = Color(0xFF7ED7F0), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(7.dp))
                            Text(step, color = Color(0xFFD2DEE6), fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            "گفت‌وگو",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Start,
            color = Color(0xFFC8D6E0),
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(chatScroll),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            messages.forEach { message ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = if (message.isUser) Color(0xFF214252) else Color(0xFF1B2530)
                    ) {
                        Text(
                            message.text,
                            modifier = Modifier.widthIn(max = 310.dp).padding(10.dp),
                            style = TextStyle(
                                textDirection = TextDirection.Rtl,
                                textAlign = TextAlign.Right,
                                color = Color(0xFFE3EBF1),
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("سؤال یا فرمانت را بنویس…") },
            minLines = 1,
            maxLines = 3,
            textStyle = TextStyle(
                textDirection = TextDirection.Rtl,
                textAlign = TextAlign.Right,
                color = Color.White,
                fontSize = 14.sp
            ),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF79D7F2),
                unfocusedBorderColor = Color(0xFF465463),
                focusedContainerColor = Color(0xFF121A22),
                unfocusedContainerColor = Color(0xFF121A22)
            )
        )
        Spacer(Modifier.height(7.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), onClick = { messages.clear() }) { Text("پاک‌کردن گفتگو") }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                messages.lastOrNull { !it.isUser }?.let {
                    (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("پاسخ علی", it.text))
                }
            }) { Text("کپی پاسخ") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                onClick = { requestListening() },
                enabled = !isListening
            ) { Text(if (isListening) "در حال شنیدن…" else "🎙 صحبت کن") }

            Button(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                enabled = input.isNotBlank(),
                onClick = {
                    val command = input.trim()
                    input = ""
                    handleCommand(command)
                }
            ) { Text("ارسال به علی") }
        }
    }
}

@Composable
private fun VoiceOrb(
    listening: Boolean,
    speaking: Boolean,
    level: Float,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "ali-orb")
    val pulse by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = if (listening || speaking) 1.07f + level * 0.12f else 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (listening || speaking) 650 else 1500,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val rotation by transition.animateFloat(initialValue = 0f, targetValue = 360f, animationSpec = infiniteRepeatable(tween(8000, easing = androidx.compose.animation.core.LinearEasing)), label = "rotation")
    Box(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .size(116.dp)
            .graphicsLayer { scaleX = pulse; scaleY = pulse }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF8BEAFF), Color(0xFF327E9B), Color(0xFF172D43))
                )
            )
            .border(2.dp, Color(0xFF9CEBFA), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation }) {
            drawCircle(
                color = Color(0x668CEBFF),
                radius = size.minDimension * 0.42f,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = Color(0x55FFFFFF),
                radius = size.minDimension * 0.32f,
                style = Stroke(width = 1.dp.toPx())
            )
            drawArc(
                color = Color(0xFFD7FAFF),
                startAngle = -60f,
                sweepAngle = 100f,
                useCenter = false,
                style = Stroke(width = 2.5.dp.toPx())
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("علی", color = Color(0xFF06151E), fontSize = 29.sp, fontWeight = FontWeight.ExtraBold)
            Text(if (speaking) "در حال صحبت" else if (listening) "در حال شنیدن" else "لمس برای گفتگو", color = Color(0xFF09202B), fontSize = 9.sp)
        }
    }
}
