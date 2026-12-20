package id.mychnlan.takeapict

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

internal class ShutterService : AccessibilityService() {
    companion object {
        var instance: ShutterService? = null
            private set

        private val shutterLabels = setOf(
            "take photo", "take picture", "capture photo", "camera shutter", "shutter",
            "ambil foto", "ambil gambar", "jepret",
        )
        private val shutterIds = setOf("shutter", "shutter_button", "shutter_button_view", "capture_button")
    }

    private val preferences by lazy { getSharedPreferences("shutter-calibration", MODE_PRIVATE) }
    private val windowsManager by lazy { getSystemService(WindowManager::class.java) }
    private var link: GarminLink? = null
    private var cameraPackage: String? = null
    private var calibrationPending = false
    private var overlay: View? = null
    var active = false
        private set
    var status = "Sesi belum aktif."
        private set
    var onChange: (() -> Unit)? = null

    override fun onServiceConnected() {
        instance = this
        listenTo(packageName)
    }

    override fun onDestroy() {
        stopSession()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() = stopSession()

    fun startSession(packageName: String) {
        stopSession()
        cameraPackage = packageName
        listenTo(packageName)
        active = true
        link = GarminLink(this, { message ->
            status = message
            active = message.startsWith("Menghubungkan") || message.startsWith("Sesi aktif")
            onChange?.invoke()
        }, ::pressShutter).also { garmin ->
            runCatching { garmin.start() }.onFailure {
                stopSession()
                status = "Garmin Connect belum siap."
                onChange?.invoke()
            }
        }
    }

    fun stopSession() {
        removeOverlay()
        calibrationPending = false
        link?.stop()
        link = null
        cameraPackage = null
        listenTo(packageName)
        active = false
        status = "Sesi dihentikan."
        onChange?.invoke()
    }

    fun calibrate(packageName: String) {
        stopSession()
        cameraPackage = packageName
        listenTo(packageName)
        calibrationPending = true
    }

    private fun listenTo(targetPackage: String) {
        val configuration = serviceInfo ?: return
        configuration.packageNames = arrayOf(targetPackage)
        serviceInfo = configuration
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!calibrationPending || event.packageName?.toString() != cameraPackage) return
        val root = cameraRoot() ?: return
        if (!root.isVisibleToUser || root.isPassword) return
        calibrationPending = false
        showCalibration(root)
    }

    private fun cameraRoot(): AccessibilityNodeInfo? {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return null
        return rootInActiveWindow?.takeIf { it.packageName?.toString() == cameraPackage }
    }

    private fun pressShutter(reply: (String) -> Unit) {
        if (!active || overlay != null || calibrationPending) {
            reply("inactive")
            return
        }
        val root = cameraRoot()
        if (root == null) {
            reply("open_camera")
            return
        }

        val shutter = findShutter(root)
        if (shutter != null && shutter.isClickable && shutter.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            reply("pressed")
            return
        }
        val bounds = Rect()
        shutter?.getBoundsInScreen(bounds)
        val point = if (!bounds.isEmpty) {
            bounds.centerX().toFloat() to bounds.centerY().toFloat()
        } else {
            savedPoint(root)
        }
        if (point == null) {
            reply("calibrate")
            return
        }
        val rootBounds = Rect()
        root.getBoundsInScreen(rootBounds)
        if (!rootBounds.contains(point.first.toInt(), point.second.toInt())) {
            reply("calibrate")
            return
        }
        val gesture = GestureDescription.Builder().addStroke(
            GestureDescription.StrokeDescription(
                Path().apply { moveTo(point.first, point.second) }, 0, 65,
            ),
        ).build()
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) = reply("pressed")
            override fun onCancelled(gestureDescription: GestureDescription) = reply("failed")
        }, null)
        if (!dispatched) reply("failed")
    }

    private fun findShutter(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val candidates = ArrayDeque<AccessibilityNodeInfo>()
        candidates.add(root)
        repeat(350) {
            val node = candidates.removeFirstOrNull() ?: return null
            if (!node.isVisibleToUser) return@repeat
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (node.isEnabled && !bounds.isEmpty &&
                (node.contentDescription.normalized() in shutterLabels ||
                    node.text.normalized() in shutterLabels ||
                    node.viewIdResourceName?.substringAfterLast('/') in shutterIds)
            ) return node
            for (index in 0 until node.childCount) node.getChild(index)?.let(candidates::addLast)
        }
        return null
    }

    private fun CharSequence?.normalized(): String = this?.toString()?.trim()
        ?.replace(Regex("\\s+"), " ")?.lowercase(Locale.ROOT).orEmpty()

    private fun calibrationKey(root: AccessibilityNodeInfo): String {
        val bounds = Rect()
        root.getBoundsInScreen(bounds)
        return "${root.packageName}/${root.className}/${bounds.flattenToString()}/${displayRotation()}"
    }

    private fun displayRotation(): Int {
        @Suppress("DEPRECATION")
        return windowsManager.defaultDisplay.rotation
    }

    private fun savedPoint(root: AccessibilityNodeInfo): Pair<Float, Float>? {
        val key = calibrationKey(root)
        val x = preferences.getFloat("$key.x", -1f)
        val y = preferences.getFloat("$key.y", -1f)
        return if (x >= 0 && y >= 0) x to y else null
    }

    private fun showCalibration(root: AccessibilityNodeInfo) {
        val key = calibrationKey(root)
        val bounds = Rect()
        root.getBoundsInScreen(bounds)
        val tip = TextView(this).apply {
            text = "Ketuk tepat pada tombol shutter. Ketuk pita ini untuk batal."
            textSize = 17f
            setTextColor(Color.WHITE)
            setShadowLayer(3f, 0f, 1f, Color.BLACK)
            setBackgroundColor(0x29000000)
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            val padding = (resources.displayMetrics.density * 24).toInt()
            setPadding(padding, padding * 3, padding, 0)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    val x = event.rawX
                    val y = event.rawY
                    if (event.y >= padding * 6 && bounds.contains(x.toInt(), y.toInt())) {
                        preferences.edit().putFloat("$key.x", x).putFloat("$key.y", y).apply()
                        Toast.makeText(this@ShutterService, "Titik shutter tersimpan. Mulai sesi untuk memotret.", Toast.LENGTH_LONG).show()
                    }
                    removeOverlay()
                }
                true
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        )
        runCatching { windowsManager.addView(tip, params) }
            .onSuccess { overlay = tip }
            .onFailure { Toast.makeText(this, "Kalibrasi tidak dapat dibuka.", Toast.LENGTH_LONG).show() }
    }

    private fun removeOverlay() {
        overlay?.let { runCatching { windowsManager.removeView(it) } }
        overlay = null
    }
}
