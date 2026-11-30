kotlin
package com.example.jarvis

import android.content.Context
import androidx.room.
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

@Query("SELECT FROM memory ORDER BY timestamp DESC LIMIT :limit")
suspend fun recentMemory(limit: Int = 50): List<MemoryEntity>

@Insert
suspend fun insertSkill(item: SkillEntity)

@Query("SELECT FROM skills WHERE enabled = 1 ORDER BY timestamp ASC")
suspend fun activeSkills(): List<SkillEntity>

@Insert
suspend fun insertUpgrade(item: UpgradeEntity)

@Query("SELECT FROM upgrades ORDER BY timestamp DESC")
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

suspend fun addSkill(
name: String,
trigger: String,
instruction: String
) {
dao.insertSkill(
SkillEntity(
name = name,
trigger = trigger,
instruction = instruction
)
)
}

suspend fun addUpgrade(
title: String,
filePath: String,
fileContent: String
) {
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
```
