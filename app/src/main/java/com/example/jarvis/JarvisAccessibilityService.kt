```kotlin
package com.example.jarvis

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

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
current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
return
}

current = current.parent
}

val rect = Rect()
node.getBoundsInScreen(rect)

val path = Path().apply {
moveTo(
rect.centerX().toFloat(),
rect.centerY().toFloat()
)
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
AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
text
)
}

input.performAction(
AccessibilityNodeInfo.ACTION_SET_TEXT,
args
)
}

private fun findFocusedInput(
root: AccessibilityNodeInfo
): AccessibilityNodeInfo? {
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
```
