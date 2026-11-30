```kotlin
package com.example.jarvis

sealed class JarvisAction {

data class OpenApp(
val packageName: String
) : JarvisAction()

data class TapText(
val text: String
) : JarvisAction()

data class InputText(
val text: String
) : JarvisAction()

data object Back : JarvisAction()

data object Home : JarvisAction()

data class SendToDevice(
val deviceId: String,
val payload: String
) : JarvisAction()
}
```
