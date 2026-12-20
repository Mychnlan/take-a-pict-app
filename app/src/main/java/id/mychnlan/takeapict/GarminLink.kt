package id.mychnlan.takeapict

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp

internal class GarminLink(
    context: Context,
    private val status: (String) -> Unit,
    private val takePhoto: ((String) -> Unit) -> Unit,
) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val app = IQApp("df8fbb63a4c1494782cb7fc80253fe6e")
    private val handled = LinkedHashMap<String, String>()
    private var sdk: ConnectIQ? = null

    fun start() {
        val current = ConnectIQ.getInstance(context, ConnectIQ.IQConnectType.WIRELESS)
        sdk = current
        status("Menghubungkan Garmin…")
        current.initialize(context, false, object : ConnectIQ.ConnectIQListener {
            override fun onSdkReady() {
                main.post {
                    if (sdk === current) register(current)
                }
            }

            override fun onInitializeError(error: ConnectIQ.IQSdkErrorStatus) {
                main.post {
                    if (sdk === current) fail("Garmin Connect belum siap. Cek aplikasi dan koneksi Bluetooth.")
                }
            }

            override fun onSdkShutDown() {
                main.post {
                    if (sdk === current) fail("Koneksi Garmin berhenti. Mulai ulang sesi.")
                }
            }
        })
    }

    private fun register(current: ConnectIQ) {
        try {
            val connected = current.connectedDevices.orEmpty()
            val watch = connected.firstOrNull { it.friendlyName.contains("Forerunner 165", ignoreCase = true) }
                ?: connected.singleOrNull()
            if (watch == null) {
                fail("Sambungkan Forerunner 165 di Garmin Connect, lalu mulai ulang sesi.")
                return
            }
            // A local PRG uses the same manifest ID as its companion, without a Store listing.
            current.registerForAppEvents(watch, app) { device, source, messages, result ->
                val message = messages?.singleOrNull() as? String
                main.post {
                    if (sdk !== current || result != ConnectIQ.IQMessageStatus.SUCCESS ||
                        device?.deviceIdentifier != watch.deviceIdentifier ||
                        source?.applicationId?.replace("-", "")?.equals(app.applicationId, true) != true ||
                        message == null
                    ) return@post

                    val fields = message.split(':')
                    if (fields.size != 3 || fields[0] != "capture") return@post
                    val sentAt = fields[1].toLongOrNull() ?: return@post
                    if (fields[2].toLongOrNull() == null) return@post
                    val now = System.currentTimeMillis() / 1000
                    if (sentAt !in (now - 30)..(now + 10)) return@post
                    val requestId = fields.drop(1).joinToString(":")

                    fun reply(code: String) {
                        if (sdk === current) runCatching {
                            current.sendMessage(watch, app, "result:$requestId:$code", null)
                        }
                    }
                    val previous = handled[requestId]
                    if (previous != null) {
                        if (previous != "pending") reply(previous)
                        return@post
                    }
                    handled[requestId] = "pending"
                    if (handled.size > 32) handled.remove(handled.keys.first())
                    takePhoto { code ->
                        if (sdk === current) {
                            handled[requestId] = code
                            reply(code)
                        }
                    }
                }
            }
            status("Sesi aktif · ${watch.friendlyName}")
        } catch (_: Exception) {
            fail("Gagal mendaftarkan jam. Cek Bluetooth dan mulai ulang sesi.")
        }
    }

    private fun fail(message: String) {
        stop()
        status(message)
    }

    fun stop() {
        val current = sdk
        sdk = null
        handled.clear()
        if (current != null) {
            runCatching { current.unregisterAllForEvents() }
            runCatching { current.shutdown(context) }
        }
    }
}
