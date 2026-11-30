```kotlin
package com.example.jarvis

import android.content.Context
import java.util.Locale

class AppAccessRepository(
private val context: Context
) {

private val prefs = context.getSharedPreferences(
"app_access",
Context.MODE_PRIVATE
)

fun isAllowed(packageName: String): Boolean {
if (packageName.isBlank()) return false
if (isBankingOrBlocked(packageName)) return false

return prefs.getBoolean(packageName, true)
}

fun allow(packageName: String) {
if (isBankingOrBlocked(packageName)) return

prefs.edit()
.putBoolean(packageName, true)
.apply()
}

fun deny(packageName: String) {
prefs.edit()
.putBoolean(packageName, false)
.apply()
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
```
