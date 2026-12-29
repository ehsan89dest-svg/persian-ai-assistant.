package ir.persianai.assistant

import android.app.Activity
import android.content.Intent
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

data class ChatMessage(
    val text: String,
    val isUser: Boolean
)

class MainActivity : ComponentActivity() {

    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val engine = AssistantEngine(this)

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.forLanguageTag("fa-IR")
            }
        }

        setContent {
            MaterialTheme {
                PersianAssistantScreen(
                    engine = engine,
                    speak = { message ->
                        tts?.speak(
                            message,
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "assistant_reply"
                        )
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
    speak: (String) -> Unit
) {

    var input by remember {
        mutableStateOf("")
    }

    var voiceEnabled by remember {
        mutableStateOf(true)
    }

    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "سلام! من دستیار هوشمند فارسی هستم.",
                false
            )
        )
    }

    fun sendCommand(command: String) {

        if (command.isBlank()) return

        messages.add(
            ChatMessage(command, true)
        )

        val response = engine.execute(command)

        messages.add(
            ChatMessage(response, false)
        )

        if (voiceEnabled) {
            speak(response)
        }
    }

    val voiceLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts
                .StartActivityForResult()
        ) { result ->

            if (result.resultCode == Activity.RESULT_OK) {

                val spokenText = result.data
                    ?.getStringArrayListExtra(
                        RecognizerIntent.EXTRA_RESULTS
                    )
                    ?.firstOrNull()

                if (!spokenText.isNullOrBlank()) {
                    sendCommand(spokenText)
                }
            }
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp)
    ) {

        Text(
            text = "دستیار هوشمند فارسی",
            fontSize = 25.sp
        )

        Spacer(Modifier.height(8.dp))

        Row(
            verticalAlignment =
                Alignment.CenterVertically
        ) {

            Text("پاسخ صوتی")

            Spacer(Modifier.width(8.dp))

            Switch(
                checked = voiceEnabled,
                onCheckedChange = {
                    voiceEnabled = it
                }
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {

            items(messages) { message ->

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        if (message.isUser)
                            Arrangement.End
                        else
                            Arrangement.Start
                ) {

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (message.isUser)
                            MaterialTheme.colorScheme
                                .primaryContainer
                        else
                            MaterialTheme.colorScheme
                                .surfaceVariant
                    ) {

                        Text(
                            text = message.text,
                            modifier = Modifier
                                .widthIn(max = 300.dp)
                                .padding(14.dp),
                            style = TextStyle(
                                textDirection =
                                    TextDirection.Rtl,
                                textAlign = TextAlign.Right,
                                fontSize = 16.sp
                            )
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text("فرمان یا سؤال خود را بنویس")
            },
            singleLine = true,
            textStyle = TextStyle(
                textDirection = TextDirection.Rtl,
                textAlign = TextAlign.Right
            )
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {

            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    val intent = Intent(
                        RecognizerIntent
                            .ACTION_RECOGNIZE_SPEECH
                    ).apply {
                        putExtra(
                            RecognizerIntent
                                .EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent
                                .LANGUAGE_MODEL_FREE_FORM
                        )

                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE,
                            "fa-IR"
                        )

                        putExtra(
                            RecognizerIntent.EXTRA_PROMPT,
                            "فرمان فارسی را بگو"
                        )
                    }

                    try {
                        voiceLauncher.launch(intent)
                    } catch (_: Exception) {
                        val error =
                            "تشخیص گفتار در دسترس نیست."

                        messages.add(
                            ChatMessage(error, false)
                        )

                        if (voiceEnabled) {
                            speak(error)
                        }
                    }
                }
            ) {
                Text("🎙 میکروفون")
            }

            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    if (input.isNotBlank()) {
                        sendCommand(input.trim())
                        input = ""
                    }
                }
            ) {
                Text("ارسال")
            }
        }
    }
}
