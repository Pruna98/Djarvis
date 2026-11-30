kotlin
package com.example.jarvis

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File

class ElevenLabsTts(
private val context: Context
) {

private val client = OkHttpClient()

suspend fun speak(text: String) = withContext(Dispatchers.IO) {
if (text.isBlank()) return@withContext
if (BuildConfig.ELEVENLABSAPIKEY.isBlank()) return@withContext
if (BuildConfig.ELEVENLABSVOICEID.isBlank()) return@withContext

val url = "https://api.elevenlabs.io/v1/text-to-speech/${BuildConfig.ELEVENLABSVOICEID}"

val body = JSONObject()
.put("text", text)
.put("modelid", "elevenmultilingualv2")
.put(
"voicesettings",
JSONObject()
.put("stability", 0.45)
.put("similarity_boost", 0.75)
.put("style", 0.35)
.put("use_speaker_boost", true)
)

val request = Request.Builder()
.url(url)
.addHeader("xi-api-key", BuildConfig.ELEVENLABS_API_KEY)
.addHeader("Content-Type", "application/json")
.post(body.toString().toRequestBody("application/json".toMediaType()))
.build()

val response = client.newCall(request).execute()

if (!response.isSuccessful) {
return@withContext
}

val bytes = response.body?.bytes() ?: return@withContext
val file = File(context.cacheDir, "jarvis_tts.mp3")
file.writeBytes(bytes)

withContext(Dispatchers.Main) {
val player = MediaPlayer()
player.setDataSource(file.absolutePath)
player.prepare()
player.start()
}
}
}
```
