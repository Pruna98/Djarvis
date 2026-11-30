```kotlin
package com.example.jarvis

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import java.util.Locale

class JarvisVoiceService : Service() {

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private var recognizer: SpeechRecognizer? = null
private lateinit var engine: JarvisEngine

override fun onCreate() {
super.onCreate()

startAsForeground()

val db = JarvisDatabase.get(this)
val repository = JarvisRepository(db.jarvisDao())

engine = JarvisEngine(
context = this,
llmClient = LlmClient(),
repository = repository,
tts = ElevenLabsTts(this),
pairingManager = PairingManager(this)
)

startListening()
}

override fun onBind(intent: Intent?): IBinder? = null

private fun startAsForeground() {
val channelId = "jarvis_voice"

val manager = getSystemService(NotificationManager::class.java)

manager.createNotificationChannel(
NotificationChannel(
channelId,
"Jarvis Voice",
NotificationManager.IMPORTANCE_LOW
)
)

val notification = NotificationCompat.Builder(this, channelId)
.setSmallIcon(android.R.drawable.ic_btn_speak_now)
.setContentTitle("Джарвис слушает")
.setContentText("Скажи: «Джарвис, ...»")
.setOngoing(true)
.build()

startForeground(1001, notification)
}

private fun startListening() {
if (ActivityCompat.checkSelfPermission(
this,
Manifest.permission.RECORD_AUDIO
) != PackageManager.PERMISSION_GRANTED
) {
stopSelf()
return
}

recognizer = SpeechRecognizer.createSpeechRecognizer(this)

recognizer?.setRecognitionListener(object : RecognitionListener {

override fun onReadyForSpeech(params: Bundle?) = Unit

override fun onBeginningOfSpeech() = Unit

override fun onRmsChanged(rmsdB: Float) = Unit

override fun onBufferReceived(buffer: ByteArray?) = Unit

override fun onEndOfSpeech() = Unit

override fun onPartialResults(partialResults: Bundle?) = Unit

override fun onEvent(eventType: Int, params: Bundle?) = Unit

override fun onError(error: Int) {
restartListening()
}

override fun onResults(results: Bundle?) {
val command = results
  ?.getStringArrayList(SpeechRecognizer.RESULTSRECOGNITION)
?.firstOrNull()
.orEmpty()

if (command.isNotBlank()) {
scope.launch {
engine.handleUserMessage(
message = command,
fromVoice = true
)
}
}

restartListening()
}
})

listenOnce()
}

private fun listenOnce() {
val intent = Intent(RecognizerIntent.ACTIONRECOGNIZESPEECH).apply {
putExtra(
RecognizerIntent.EXTRALANGUAGEMODEL,
RecognizerIntent.LANGUAGEMODELFREEFORM
)

putExtra(RecognizerIntent.EXTRALANGUAGE, Locale.getDefault())
putExtra(RecognizerIntent.EXTRAPARTIALRESULTS, false)
putExtra(RecognizerIntent.EXTRAMAXRESULTS, 3)
}

recognizer?.startListening(intent)
}

private fun restartListening() {
scope.launch {
delay(500)
recognizer?.cancel()
listenOnce()
}
}

override fun onDestroy() {
recognizer?.destroy()
recognizer = null
super.onDestroy()
}
}
```
