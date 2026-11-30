```kotlin
package com.example.jarvis

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

class PackageInstallReceiver : BroadcastReceiver() {

override fun onReceive(
context: Context,
intent: Intent
) {
val packageName = intent.data?.schemeSpecificPart ?: return

val accessRepository = AppAccessRepository(context)

if (accessRepository.isBankingOrBlocked(packageName)) {
accessRepository.deny(packageName)
return
}

accessRepository.deny(packageName)

val channelId = "newapps"
val manager = context.getSystemService(
Context.NOTIFICATIONSERVICE
) as NotificationManager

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
```
