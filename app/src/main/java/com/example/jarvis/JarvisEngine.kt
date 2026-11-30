```kotlin
package com.example.jarvis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class JarvisEngine(
private val context: Context,
private val llmClient: LlmClient,
private val repository: JarvisRepository,
private val tts: ElevenLabsTts,
private val pairingManager: PairingManager
) {

private val appAccessRepository = AppAccessRepository(context)

private val selfUpgradeManager = SelfUpgradeManager(
llmClient = llmClient,
repository = repository
)

private val systemPrompt = """
Ты — Джарвис, личный ИИ-агент пользователя на Android.

Ты можешь:
- общаться с пользователем;
- помнить взаимодействия;
- открывать разрешённые приложения;
- нажимать элементы по тексту;
- вводить текст в активное поле;
- отправлять сообщения на сопряжённые устройства;
- создавать себе новые prompt-навыки;
- генерировать патчи кода для пересборки приложения.

Важные правила безопасности:
1. Не работай с банковскими приложениями.
2. Не вводи пароли, коды подтверждения, банковские данные.
3. Не делай покупки, переводы, удаления, публикации и отправку сообщений без явного подтверждения пользователя.
4. Если действие связано с деньгами, документами, аккаунтами или безопасностью — попроси пользователя сделать вручную.
5. Не обещай, что выполнил действие, если не было action.
6. Отвечай как Джарвис: кратко, уверенно, полезно.

Если пользователь просит добавить функцию, создать навык или пересобрать себя:
- не пытайся сам изменить APK;
- создай prompt-навык, если функцию можно сделать через инструкции;
- создай патч кода, если нужна новая нативная функция Android;
- объясни пользователю, что патч надо подтвердить и вставить в проект.

Верни строго JSON:
{
"say": "ответ пользователю",
"remember": "что запомнить или пустая строка",
"actions": 
{
"type": "open_app",
"package": "package.name"
},
{
"type": "tap_text",
"text": "текст кнопки"
},
{
"type": "input_text",
"text": "текст для ввода"
},
{
"type": "back"
},
{
"type": "home"
},
{
"type": "send_to_device",
"device_id": "id",
"payload": "текст"
}

}
""".trimIndent()

suspend fun handleUserMessage(
message: String,
fromVoice: Boolean
): String {
val cleanMessage = normalizeJarvisAddress(message, fromVoice)

if (cleanMessage.isBlank()) {
return ""
}

if (isSelfUpgradeRequest(cleanMessage)) {
val result = selfUpgradeManager.createUpgrade(cleanMessage)
repository.rememberInteraction(cleanMessage, result)
tts.speak(result)
return result
}

val contextText = repository.buildContext()

val raw = try {
llmClient.askJson(
systemPrompt = systemPrompt,
userMessage = cleanMessage,
context = contextText
)
} catch (e: Throwable) {
val errorText = "Не смог подключиться к модели: ${e.message}"
repository.rememberAction(errorText)
return errorText
}

val parsed = try {
JSONObject(raw)
} catch (e: Throwable) {
val fallback = raw.take(1000)
repository.rememberInteraction(cleanMessage, fallback)
tts.speak(fallback)
return fallback
}

val say = parsed.optString("say", "")
val remember = parsed.optString("remember", "")
val actions = parsed.optJSONArray("actions") ?: JSONArray()

if (remember.isNotBlank()) {
repository.rememberFact(remember)
}

executeActions(actions)

repository.rememberInteraction(
user = cleanMessage,
assistant = say
)

if (say.isNotBlank()) {
tts.speak(say)
}

return say
}

private fun normalizeJarvisAddress(
message: String,
fromVoice: Boolean
): String {
val text = message.trim()

if (!fromVoice) return text

val lower = text.lowercase(Locale.getDefault())

if (!lower.contains("джарвис") && !lower.contains("jarvis")) {
return ""
}

return text
.replace("Джарвис", "", ignoreCase = true)
.replace("Jarvis", "", ignoreCase = true)
.trim()
}

private fun isSelfUpgradeRequest(message: String): Boolean {
val lower = message.lowercase(Locale.getDefault())

return lower.contains("добавь себе функцию") ||
lower.contains("пересобери себя") ||
lower.contains("создай новый навык") ||
lower.contains("добавь навык") ||
lower.contains("расширь себя")
}

private suspend fun executeActions(actions: JSONArray) {
for (i in 0 until actions.length()) {
val item = actions.optJSONObject(i) ?: continue
val type = item.optString("type")

when (type) {
"open_app" -> {
val packageName = item.optString("package")

if (!appAccessRepository.isAllowed(packageName)) {
repository.rememberAction("Доступ к $packageName запрещён или не выдан.")
continue
}

JarvisAccessibilityService.instance?.performJarvisAction(
JarvisAction.OpenApp(packageName)
)

repository.rememberAction("Открыл приложение $packageName")
}

"tap_text" -> {
val text = item.optString("text")

JarvisAccessibilityService.instance?.performJarvisAction(
JarvisAction.TapText(text)
)

repository.rememberAction("Нажал элемент: $text")
}

"input_text" -> {
val text = item.optString("text")

if (looksSensitive(text)) {
repository.rememberAction("Отклонён ввод чувствительных данных.")
continue
}

JarvisAccessibilityService.instance?.performJarvisAction(
JarvisAction.InputText(text)
)

repository.rememberAction("Ввёл текст: $text")
}

"back" -> {
JarvisAccessibilityService.instance?.performJarvisAction(
JarvisAction.Back
)
}

"home" -> {
JarvisAccessibilityService.instance?.performJarvisAction(
JarvisAction.Home
)
}

"send_to_device" -> {
val deviceId = item.optString("device_id")
val payload = item.optString("payload")

pairingManager.sendToDevice(deviceId, payload)
repository.rememberAction("Отправил на устройство $deviceId: $payload")
}
}
}
}

private fun looksSensitive(text: String): Boolean {
val lower = text.lowercase(Locale.getDefault())

return lower.contains("пароль") ||
lower.contains("password") ||
lower.contains("код") ||
lower.contains("pin") ||
lower.contains("cvv") ||
lower.contains("карта") ||
Regex("\\b\\d{4}\\s?\\d{4}\\s?\\d{4}\\s?\\d{4}\\b").containsMatchIn(text)
}
}
```
