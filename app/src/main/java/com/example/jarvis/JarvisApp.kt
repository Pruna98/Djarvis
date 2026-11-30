`kotlin
package com.example.jarvis

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.media.MediaPlayer
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.room.*
import com.example.jarvis.BuildConfig
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

// =====================================================
// MAIN ACTIVITY
// =====================================================

class MainActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val db = JarvisDatabase.get(this)
        val repository = JarvisRepository(db.jarvisDao())

        val pairingManager = PairingManager(this)

        val engine = JarvisEngine(
            context = this,
            llmClient = LlmClient(),
            repository = repository,
            tts = ElevenLabsTts(this),
            pairingManager = pairingManager
        )

        setContent {
            MaterialTheme {
                val messages = remember {
                    mutableStateListOf<Pair<String, String>>()
                }

                var input by remember {
                    mutableStateOf("")
                }

                val permissionsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    startJarvisVoiceService()
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {

                    Text(
                        text = "Jarvis",
                        style = MaterialTheme.typography.headlineMedium
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            permissionsLauncher.launch(
                                arrayOf(
                                    Manifest.permission.RECORD_AUDIO,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_ADVERTISE,
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                )
                            )
                        }
                    ) {
                        Text("Включить Джарвиса")
                    }

                    Button(
                        onClick = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    ) {
                        Text("Открыть Accessibility")
                    }

                    Button(
                        onClick = {
                            pairingManager.startAdvertising()
                            pairingManager.startDiscovery()
                        }
                        ) {
                        Text("Сопряжение с планшетом")
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                val upgrades = repository.getUpgrades()
                                val text = if (upgrades.isEmpty()) {
                                    "Пока нет патчей пересборки."
                                } else {
                                    upgrades.joinToString("\n\n") {
                                        "Файл: ${it.filePath}\n\n${it.fileContent}"
                                    }
                                }

                                messages.add("Патчи" to text)
                            }
                        }
                    ) {
                        Text("Показать патчи пересборки")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        items(messages.size) { index ->
                            val item = messages[index]

                            Text(
                                text = "${item.first}: ${item.second}",
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }

                    Row {
                        OutlinedTextField(
                            modifier = Modifier.weight(1f),
                            value = input,
                            onValueChange = { input = it },
                            placeholder = {
                                Text("Напиши Джарвису")
                            }
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = {
                                val userText = input.trim()
                                if (userText.isBlank()) return@Button

                                input = ""
                                messages.add("Ты" to userText)

                                scope.launch {
                                    val answer = engine.handleUserMessage(userText, fromVoice = false)
                                    messages.add("Джарвис" to answer)
                                }
                            }
                        ) {
                            Text("ОК")
                        }
                    }
                }
            }
        }
    }

    private fun startJarvisVoiceService() {
        val intent = Intent(this, JarvisVoiceService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }
}

// =====================================================
// ROOM DATABASE
// =====================================================

@Entity(tableName = "memory")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val type: String,
    val content: String
)

@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val name: String,
    val trigger: String,
    val instruction: String,
    val enabled: Boolean = true
)

@Entity(tableName = "upgrades")
data class UpgradeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val title: String,
    val filePath: String,
    val fileContent: String
)

@Dao
interface JarvisDao {

    @Insert
    suspend fun insertMemory(item: MemoryEntity)

    @Query("SELECT * FROM memory ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recentMemory(limit: Int = 50): List<MemoryEntity>

    @Insert
    suspend fun insertSkill(item: SkillEntity)
    @Query("SELECT  FROM skills WHERE enabled = 1 ORDER BY timestamp ASC")
    suspend fun activeSkills(): List<SkillEntity>

    @Insert
    suspend fun insertUpgrade(item: UpgradeEntity)

    @Query("SELECT  FROM upgrades ORDER BY timestamp DESC")
    suspend fun upgrades(): List<UpgradeEntity>
}

@Database(
    entities = 
        MemoryEntity::class,
        SkillEntity::class,
        UpgradeEntity::class
    ,
    version = 1
)
abstract class JarvisDatabase : RoomDatabase() {

    abstract fun jarvisDao(): JarvisDao

    companion object {
        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        fun get(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis.db"
                ).build().also {
                    INSTANCE = it
                }
            }
        }
    }
}

class JarvisRepository(
    private val dao: JarvisDao
) {

    suspend fun rememberInteraction(user: String, assistant: String) {
        dao.insertMemory(
            MemoryEntity(
                type = "interaction",
                content = "Пользователь: $user\nДжарвис: $assistant"
            )
        )
    }

    suspend fun rememberAction(action: String) {
        dao.insertMemory(
            MemoryEntity(
                type = "action",
                content = action
            )
        )
    }

    suspend fun rememberFact(fact: String) {
        dao.insertMemory(
            MemoryEntity(
                type = "fact",
                content = fact
            )
        )
    }

    suspend fun addSkill(name: String, trigger: String, instruction: String) {
        dao.insertSkill(
            SkillEntity(
                name = name,
                trigger = trigger,
                instruction = instruction
            )
        )
    }

    suspend fun addUpgrade(title: String, filePath: String, fileContent: String) {
        dao.insertUpgrade(
            UpgradeEntity(
                title = title,
                filePath = filePath,
                fileContent = fileContent
            )
        )
    }

    suspend fun getUpgrades(): List<UpgradeEntity> {
        return dao.upgrades()
    }

    suspend fun buildContext(): String {
        val memory = dao.recentMemory(50)
            .reversed()
            .joinToString("\n\n") {
                "${it.type} ${it.content}"
            }

        val skills = dao.activeSkills()
            .joinToString("\n\n") {
                """
                Навык: ${it.name}
                Триггер: ${it.trigger}
                Инструкция: ${it.instruction}
                """.trimIndent()
            }

        return """
            Память:
            $memory
            
            Активные навыки:
            $skills
        """.trimIndent()
    }
}

// =====================================================
// LLM CLIENT
// =====================================================

class LlmClient {

    private val client = OkHttpClient()

    suspend fun askJson(
        systemPrompt: String,
        userMessage: String,
        context: String
    ): String = withContext(Dispatchers.IO) {
        val url = "${BuildConfig.LLMBASEURL.trimEnd('/')}/chat/completions"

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
        .put("model", BuildConfig.LLMMODEL)
            .put("temperature", 0.2)
            .put("messages", messages)
            .put(
                "responseformat",
                JSONObject().put("type", "jsonobject")
            )

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${BuildConfig.LLMAPIKEY}")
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

// =====================================================
// ACTIONS
// =====================================================

sealed class JarvisAction {
    data class OpenApp(val packageName: String) : JarvisAction()
    data class TapText(val text: String) : JarvisAction()
    data class InputText(val text: String) : JarvisAction()
    data object Back : JarvisAction()
    data object Home : JarvisAction()
    data class SendToDevice(val deviceId: String, val payload: String) : JarvisAction()
}

// =====================================================
// JARVIS ENGINE
// =====================================================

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
          "actions": [
            {
              "type": "openapp",
              "package": "package.name"
            },
            {
              "type": "taptext",
              "text": "текст кнопки"
            },
            {
              "type": "inputtext",
              "text": "текст для ввода"
            },
            {
              "type": "back"
            },
            {
              "type": "home"
            },
            {
              "type": "sendtodevice",
              "deviceid": "id",
              "payload": "текст"
            }
          ]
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

    private fun normalizeJarvisAddress(message: String, fromVoice: Boolean): String {
        val text = message.trim()

        if (!fromVoice) return text

        val lower = text.lowercase(Locale.getDefault())

        if (!lower.contains("джарвис")) {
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
                "openapp" -> {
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

                "taptext" -> {
                    val text = item.optString("text")

                    JarvisAccessibilityService.instance?.performJarvisAction(
                        JarvisAction.TapText(text)
                    )

                    repository.rememberAction("Нажал элемент: $text")
                }

                "inputtext" -> {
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

                "sendtodevice" -> {
                    val deviceId = item.optString("deviceid")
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

// =====================================================
// SELF-UPGRADE MANAGER
// =====================================================

class SelfUpgradeManager(
    private val llmClient: LlmClient,
    private val repository: JarvisRepository
) {

    private val upgradePrompt = """
        Ты модуль саморасширения Джарвиса.
        
        Пользователь просит добавить новую функцию.
        
        Твоя задача:
        1. Если функцию можно добавить как prompt-навык — создай skill.
        2. Если нужна новая Android-функция — создай patchfiles.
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

// =====================================================
// ELEVENLABS TTS
// =====================================================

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
                    .put("similarityboost", 0.75)
                    .put("style", 0.35)
                    .put("usespeakerboost", true)
            )

        val request = Request.Builder()
            .url(url)
            .addHeader("xi-api-key", BuildConfig.ELEVENLABSAPIKEY)
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()

        if (!response.isSuccessful) {
            return@withContext
        }

        val bytes = response.body?.bytes() ?: return@withContext
        val file = File(context.cacheDir, "jarvistts.mp3")
        file.writeBytes(bytes)

        withContext(Dispatchers.Main) {
            val player = MediaPlayer()
            player.setDataSource(file.absolutePath)
            player.prepare()
            player.start()
        }
    }
}

// =====================================================
// VOICE FOREGROUND SERVICE
// =====================================================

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
        val channelId = "jarvisvoice"

        val manager = getSystemService(NotificationManager::class.java)

        manager.createNotificationChannel(
            NotificationChannel(
                channelId,
                "Jarvis Voice",
                NotificationManager.IMPORTANCELOW
            )
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.icbtnspeaknow)
            .setContentTitle("Джарвис слушает")
            .setContentText("Скажи: «Джарвис, ...»")
            .setOngoing(true)
            .build()

        startForeground(1001, notification)
    }

    private fun startListening() {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORDAUDIO
            ) != PackageManager.PERMISSIONGRANTED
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
                        engine.handleUserMessage(command, fromVoice = true)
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

// =====================================================
// ACCESSIBILITY SERVICE
// =====================================================

class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        var instance: JarvisAccessibilityService? = null
            private set

        private val blockedPackages = setOf(
            "ru.sberbankmobile",
            "ru.sberbankmobile.beta",
            "ru.tinkoff.mb",
            "com.idamob.tinkoff.android",
            "ru.vtb24.mobilebanking.android",
            "ru.alfabank.mobile.android",
            "ru.gazprombank.android.mobilebank.app",
            "ru.raiffeisennews",
            "ru.ozon.bank",
            "ru.yoomoney"
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return

        if (isBlocked(packageName)) {
            performGlobalAction(GLOBALACTIONBACK)
        }
    }

    override fun onInterrupt() = Unit

    fun performJarvisAction(action: JarvisAction) {
        when (action) {
            is JarvisAction.OpenApp -> openApp(action.packageName)
            is JarvisAction.TapText -> tapText(action.text)
            is JarvisAction.InputText -> inputText(action.text)
            JarvisAction.Back -> performGlobalAction(GLOBALACTIONBACK)
            JarvisAction.Home -> performGlobalAction(GLOBALACTIONHOME)
            is JarvisAction.SendToDevice -> Unit
        }
    }

    private fun openApp(packageName: String) {
        if (isBlocked(packageName)) return

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: return

        launchIntent.addFlags(Intent.FLAGACTIVITYNEWTASK)
        startActivity(launchIntent)
    }

    private fun tapText(text: String) {
        val root = rootInActiveWindow ?: return
        val nodes = root.findAccessibilityNodeInfosByText(text)

        val node = nodes.firstOrNull {
            it.isVisibleToUser
        } ?: return

        clickNode(node)
    }

    private fun clickNode(node: AccessibilityNodeInfo) {
        var current: AccessibilityNodeInfo? = node

        while (current != null) {
            if (current.isClickable) {
                current.performAction(AccessibilityNodeInfo.ACTIONCLICK)
                return
            }

            current = current.parent
        }

        val rect = Rect()
        node.getBoundsInScreen(rect)

        val path = Path().apply {
            moveTo(rect.centerX().toFloat(), rect.centerY().toFloat())
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0,
                    80
                )
            )
            .build()

        dispatchGesture(gesture, null, null)
    }

    private fun inputText(text: String) {
        val root = rootInActiveWindow ?: return
        val input = findFocusedInput(root) ?: return

        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTIONARGUMENTSETTEXTCHARSEQUENCE,
                text
            )
        }

        input.performAction(AccessibilityNodeInfo.ACTIONSETTEXT, args)
    }

    private fun findFocusedInput(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isFocused && root.isEditable) return root

        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val found = findFocusedInput(child)

            if (found != null) return found
        }

        return null
    }

    private fun isBlocked(packageName: String): Boolean {
        if (blockedPackages.contains(packageName)) return true

        val lower = packageName.lowercase(Locale.getDefault())

        return lower.contains("bank") ||
            lower.contains("банк") ||
            lower.contains("sber") ||
            lower.contains("сбер") ||
            lower.contains("tinkoff") ||
            lower.contains("tbank") ||
            lower.contains("vtb") ||
            lower.contains("альфа") ||
            lower.contains("alfabank") ||
            lower.contains("gazprombank") ||
            lower.contains("raiffeisen") ||
            lower.contains("yoomoney") ||
            lower.contains("crypto") ||
            lower.contains("wallet")
    }
}

// =====================================================
// APP ACCESS
// =====================================================

class AppAccessRepository(
    private val context: Context
) {

    private val prefs = context.getSharedPreferences("appaccess", Context.MODEPRIVATE)

    fun isAllowed(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (isBankingOrBlocked(packageName)) return false

        return prefs.getBoolean(packageName, true)
    }

    fun allow(packageName: String) {
        if (isBankingOrBlocked(packageName)) return
        prefs.edit().putBoolean(packageName, true).apply()
    }

    fun deny(packageName: String) {
        prefs.edit().putBoolean(packageName, false).apply()
    }

    fun isBankingOrBlocked(packageName: String): Boolean {
      val lower = packageName.lowercase(Locale.getDefault())

        return lower.contains("bank") ||
            lower.contains("банк") ||
            lower.contains("sber") ||
            lower.contains("сбер") ||
            lower.contains("tinkoff") ||
            lower.contains("tbank") ||
            lower.contains("vtb") ||
            lower.contains("alfabank") ||
            lower.contains("gazprombank") ||
            lower.contains("raiffeisen") ||
            lower.contains("yoomoney") ||
            lower.contains("crypto") ||
            lower.contains("wallet")
    }
}

// =====================================================
// PACKAGE INSTALL RECEIVER
// =====================================================

class PackageInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.data?.schemeSpecificPart ?: return

        val repository = AppAccessRepository(context)

        if (repository.isBankingOrBlocked(packageName)) {
            repository.deny(packageName)
            return
        }

        val channelId = "newapps"
        val manager = context.getSystemService(Context.NOTIFICATIONSERVICE) as NotificationManager

        manager.createNotificationChannel(
            NotificationChannel(
                channelId,
                "Новые приложения",
                NotificationManager.IMPORTANCEDEFAULT
            )
        )

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAGACTIVITYNEWTASK or Intent.FLAGACTIVITYCLEARTOP
            putExtra("newpackage", packageName)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            packageName.hashCode(),
            openIntent,
            PendingIntent.FLAGIMMUTABLE or PendingIntent.FLAGUPDATECURRENT
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.icdialoginfo)
            .setContentTitle("Новое приложение")
            .setContentText("Разрешить Джарвису работать с $packageName?")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(packageName.hashCode(), notification)
    }
}

// =====================================================
// PAIRING MANAGER
// =====================================================

class PairingManager(
    private val context: Context
) {

    private val serviceId = "com.example.jarvis.PAIRING"
    private val strategy = Strategy.P2PCLUSTER
    private val client = Nearby.getConnectionsClient(context)

    private val pairedEndpoints = mutableMapOf<String, String>()

    fun startAdvertising(deviceName: String = android.os.Build.MODEL) {
        val options = AdvertisingOptions.Builder()
            .setStrategy(strategy)
            .build()

        client.startAdvertising(
            deviceName,
            serviceId,
            connectionLifecycleCallback,
            options
        )
    }

    fun startDiscovery() {
        val options = DiscoveryOptions.Builder()
            .setStrategy(strategy)
            .build()

        client.startDiscovery(
            serviceId,
            endpointDiscoveryCallback,
            options
        )
    }

    fun sendToDevice(deviceId: String, message: String) {
        val endpointId = pairedEndpointsdeviceId ?: return
        val payload = Payload.fromBytes(message.toByteArray())
        client.sendPayload(endpointId, payload)
    }

    fun sendToAll(message: String) {
        val payload = Payload.fromBytes(message.toByteArray())

        pairedEndpoints.values.forEach {
            client.sendPayload(it, payload)
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {

        override fun onEndpointFound(
            endpointId: String,
            info: DiscoveredEndpointInfo
        ) {
            client.requestConnection(
                android.os.Build.MODEL,
              endpointId,
                connectionLifecycleCallback
            )
        }

        override fun onEndpointLost(endpointId: String) {
            pairedEndpoints.remove(endpointId)
        }
    }

    private val payloadCallback = object : PayloadCallback() {

        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            val message = String(bytes)

            println("Jarvis received from $endpointId: $message")
        }

        override fun onPayloadTransferUpdate(
            endpointId: String,
            update: PayloadTransferUpdate
        ) = Unit
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {

        override fun onConnectionInitiated(
            endpointId: String,
            connectionInfo: ConnectionInfo
        ) {
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(
            endpointId: String,
            result: ConnectionResolution
        ) {
            if (result.status.isSuccess) {
                pairedEndpoints[endpointId] = endpointId
            }
        }

        override fun onDisconnected(endpointId: String) {
            pairedEndpoints.remove(endpointId)
        }
    }
}
