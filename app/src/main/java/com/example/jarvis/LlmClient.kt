```kotlin
package com.example.jarvis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class LlmClient {

private val client = OkHttpClient()

suspend fun askJson(
systemPrompt: String,
userMessage: String,
context: String
): String = withContext(Dispatchers.IO) {
val url = "${BuildConfig.LLM_BASE_URL.trimEnd('/')}/chat/completions"

val messages = JSONArray()
.put(
JSONObject()
.put("role", "system")
.put("content", systemPrompt)
)
.put(
JSONObject()
.put("role", "user")
.put(
"content",
"""
Контекст:
$context

Запрос пользователя:
$userMessage
""".trimIndent()
)
)

val body = JSONObject()
.put("model", BuildConfig.LLM_MODEL)
.put("temperature", 0.2)
.put("messages", messages)
.put(
"response_format",
JSONObject().put("type", "json_object")
)

val request = Request.Builder()
.url(url)
.addHeader("Authorization", "Bearer ${BuildConfig.LLM_API_KEY}")
.addHeader("Content-Type", "application/json")
.post(body.toString().toRequestBody("application/json".toMediaType()))
.build()

val response = client.newCall(request).execute()

if (!response.isSuccessful) {
error("LLM error: ${response.code} ${response.body?.string()}")
}

val raw = response.body?.string().orEmpty()
val json = JSONObject(raw)

json
.getJSONArray("choices")
.getJSONObject(0)
.getJSONObject("message")
.getString("content")
}
}
```
