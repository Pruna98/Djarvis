```kotlin
package com.example.jarvis

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*

class PairingManager(
private val context: Context
) {

private val serviceId = "com.example.jarvis.PAIRING"
private val strategy = Strategy.P2PCLUSTER
private val client = Nearby.getConnectionsClient(context)

private val pairedEndpoints = mutableMapOf<String, String>()

fun startAdvertising(
deviceName: String = android.os.Build.MODEL
) {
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

fun stop() {
client.stopAdvertising()
client.stopDiscovery()
}

fun sendToDevice(
deviceId: String,
message: String
) {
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

override fun onPayloadReceived(
endpointId: String,
payload: Payload
) {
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
client.acceptConnection(
endpointId,
payloadCallback
)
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
```
