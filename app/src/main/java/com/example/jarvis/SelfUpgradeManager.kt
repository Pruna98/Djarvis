```kotlin
package com.example.jarvis

import org.json.JSONArray
import org.json.JSONObject

class SelfUpgradeManager(
private val llmClient: LlmClient,
private val repository: JarvisRepository
) {

private val upgradePrompt = """
Ты модуль саморасширения Джарвиса.

Пользователь просит добавить новую функцию.

Твоя задача:
1. Если функцию можно добавить как prompt-навык — создай skill.
2. Если нужна новая Android-функция — создай patch_files.
3. Не создавай вредные функции.
4. Не добавляй функции для обхода разрешений, скрытого слежения, банковских операций, кражи данных, паролей или кодов.
5. Пиши код Kotlin/Android только безопасный и понятный.

Верни строго JSON:
{
"say": "что сказать пользователю",
"skill": {
"name": "название навыка или пусто",
"trigger": "когда применять навык",
"instruction": "как Джарвис должен действовать"
},
"patchfiles": [
{
"path": "путь файла",
"content": "содержимое файла или фрагмент"
}
]
}
""".trimIndent()

suspend fun createUpgrade(userRequest: String): String {
val context = repository.buildContext()

val raw = try {
llmClient.askJson(
systemPrompt = upgradePrompt,
userMessage = userRequest,
context = context
)
} catch (e: Throwable) {
return "Не смог создать обновление: ${e.message}"
}

val json = try {
JSONObject(raw)
} catch (e: Throwable) {
return "Модель вернула некорректный план обновления."
}

val say = json.optString(
"say",
"Я подготовил обновление. Проверь его перед применением."
)

val skill = json.optJSONObject("skill")

if (skill != null) {
val name = skill.optString("name")
val trigger = skill.optString("trigger")
val instruction = skill.optString("instruction")

if (name.isNotBlank() && instruction.isNotBlank()) {
repository.addSkill(
name = name,
trigger = trigger,
instruction = instruction
)

repository.rememberAction("Добавлен новый prompt-навык: $name")
}
}

val patchFiles = json.optJSONArray("patchfiles") ?: JSONArray()

for (i in 0 until patchFiles.length()) {
val file = patchFiles.optJSONObject(i) ?: continue

val path = file.optString("path")
val content = file.optString("content")

if (path.isNotBlank() && content.isNotBlank()) {
repository.addUpgrade(
title = userRequest.take(120),
filePath = path,
fileContent = content
)
}
}

val result = buildString {
append(say)

if (skill != null && skill.optString("name").isNotBlank()) {
append("\n\nНовый навык активирован: ")
append(skill.optString("name"))
}

if (patchFiles.length() > 0) {
append("\n\nЯ также подготовил патчи кода. Нажми «Показать патчи пересборки» в приложении.")
}
}

repository.rememberFact("Запрос на саморасширение: $userRequest")
return result
}
}
