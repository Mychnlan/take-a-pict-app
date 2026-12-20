package id.mychnlan.takeapict

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

internal class ShutterService : AccessibilityService() {
    companion object {
        var instance: ShutterService? = null
            private set

        private const val MODE_SETTLE_MS = 500L
        private val spaces = Regex("\\s+")
    }

    private val preferences by lazy { getSharedPreferences("shutter-calibration", MODE_PRIVATE) }
    private val windowsManager by lazy { getSystemService(WindowManager::class.java) }
    private var link: GarminLink? = null
    private var cameraPackage: String? = null
    private val main = Handler(Looper.getMainLooper())
    private var refreshScheduled = false
    private val refreshMode = Runnable {
        refreshScheduled = false
        cameraRoot()?.let { readMode(cameraNodes(it)) }
    }
    private var calibrationPending: CameraControl? = null
    private var overlay: View? = null
    private var mode = CameraMode.PHOTO
    private var publishedMode: CameraMode? = null
    private var busy = false
    private var session = 0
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
        }, ::runCommand).also { garmin ->
            runCatching { garmin.start() }.onFailure {
                stopSession()
                status = "Garmin Connect belum siap."
                onChange?.invoke()
            }
        }
    }

    fun stopSession() {
        removeOverlay()
        calibrationPending = null
        cancelModeRefresh()
        mode = CameraMode.PHOTO
        publishedMode = null
        busy = false
        session++
        link?.stop()
        link = null
        cameraPackage = null
        listenTo(packageName)
        active = false
        status = "Sesi dihentikan."
        onChange?.invoke()
    }

    fun calibrate(packageName: String, control: CameraControl) {
        stopSession()
        cameraPackage = packageName
        listenTo(packageName)
        calibrationPending = control
    }

    private fun listenTo(targetPackage: String) {
        val configuration = serviceInfo ?: return
        configuration.packageNames = arrayOf(targetPackage)
        serviceInfo = configuration
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != cameraPackage) return
        val pending = calibrationPending
        if (pending != null) {
            cameraRoot() ?: return
            calibrationPending = null
            showCalibrationPrompt(pending)
        } else if (active && !busy && !refreshScheduled) {
            refreshScheduled = true
            main.postDelayed(refreshMode, 300)
        }
    }

    private fun cancelModeRefresh() {
        main.removeCallbacks(refreshMode)
        refreshScheduled = false
    }

    private fun cameraRoot(): AccessibilityNodeInfo? {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return null
        return rootInActiveWindow?.takeIf {
            it.packageName?.toString() == cameraPackage && it.isVisibleToUser && !it.isPassword
        }
    }

    private fun runCommand(command: String, reply: (String, CameraMode?) -> Unit) {
        if (!active || overlay != null || calibrationPending != null) {
            reply("inactive", null)
            return
        }
        if (busy) {
            reply("busy", null)
            return
        }
        val root = cameraRoot()
        if (root == null) {
            reply("open_camera", null)
            return
        }

        val nodes = cameraNodes(root)
        val current = readMode(nodes)
        if (command == "state") {
            reply("ok", current)
            return
        }
        val requestedMode = when (command) {
            "mode_photo" -> CameraMode.PHOTO
            "mode_video" -> CameraMode.VIDEO
            else -> null
        }
        val recording = nodes.findControl(CameraControl.STOP_RECORDING)
        if (recording != null && (requestedMode != null || command == "flip")) {
            reply("recording", current)
            return
        }
        if (requestedMode != null && requestedMode == current) {
            reply("ok", current)
            return
        }

        val control = when (requestedMode) {
            CameraMode.PHOTO -> CameraControl.PHOTO_MODE
            CameraMode.VIDEO -> CameraControl.VIDEO_MODE
            null -> when {
                command == "flip" && current == CameraMode.PHOTO -> CameraControl.FLIP_PHOTO
                command == "flip" -> CameraControl.FLIP_VIDEO
                current == CameraMode.PHOTO -> CameraControl.PHOTO_SHUTTER
                recording != null -> CameraControl.STOP_RECORDING
                else -> CameraControl.VIDEO_SHUTTER
            }
        }
        val node = nodes.findControl(control)
        val point = savedPoint(root, control)
        val sharedShutter = if (control == CameraControl.VIDEO_SHUTTER && node == null && point == null) {
            nodes.firstOrNull { it.controlId in CameraControl.PHOTO_SHUTTER.viewIds && !it.hasLabel(CameraControl.photoCaptureLabels) }
        } else {
            null
        }
        val commandSession = session
        busy = true
        cancelModeRefresh()
        pressControl(root, node ?: sharedShutter, point) { result ->
            if (commandSession != session) return@pressControl
            if (result == "pressed" && requestedMode != null) {
                main.postDelayed({
                    if (commandSession == session) {
                        busy = false
                        val updatedRoot = cameraRoot()
                        if (updatedRoot == null) {
                            reply("open_camera", null)
                        } else {
                            val detected = detectMode(cameraNodes(updatedRoot))
                            updateMode(detected ?: requestedMode)
                            reply(if (mode == requestedMode) "ok" else "failed", mode)
                        }
                    }
                }, MODE_SETTLE_MS)
            } else {
                busy = false
                reply(result, mode)
            }
        }
    }

    private fun readMode(nodes: List<AccessibilityNodeInfo>): CameraMode {
        updateMode(detectMode(nodes) ?: mode)
        return mode
    }

    private fun updateMode(value: CameraMode) {
        mode = value
        if (publishedMode != value && link?.publishMode(value) == true) publishedMode = value
    }

    private fun detectMode(nodes: List<AccessibilityNodeInfo>): CameraMode? {
        val selectedPhoto = nodes.any { it.isActiveTab(CameraControl.PHOTO_MODE) }
        val selectedVideo = nodes.any { it.isActiveTab(CameraControl.VIDEO_MODE) }
        if (selectedPhoto != selectedVideo) return if (selectedPhoto) CameraMode.PHOTO else CameraMode.VIDEO
        val photoShutter = nodes.any { it.hasLabel(CameraControl.photoCaptureLabels) }
        val videoShutter = nodes.findControl(CameraControl.VIDEO_SHUTTER) != null ||
            nodes.findControl(CameraControl.STOP_RECORDING) != null
        if (photoShutter == videoShutter) return null
        return if (photoShutter) CameraMode.PHOTO else CameraMode.VIDEO
    }

    private fun pressControl(
        root: AccessibilityNodeInfo,
        node: AccessibilityNodeInfo?,
        saved: Pair<Float, Float>?,
        reply: (String) -> Unit,
    ) {
        if (node != null && node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            reply("pressed")
            return
        }
        val point = node?.let {
            val bounds = Rect()
            it.getBoundsInScreen(bounds)
            bounds.centerX().toFloat() to bounds.centerY().toFloat()
        } ?: saved
        val rootBounds = Rect()
        root.getBoundsInScreen(rootBounds)
        if (point == null || !rootBounds.contains(point.first.toInt(), point.second.toInt())) {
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

    private fun cameraNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val candidates = ArrayDeque<AccessibilityNodeInfo>()
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val bounds = Rect()
        candidates.add(root)
        repeat(350) {
            val node = candidates.removeFirstOrNull() ?: return nodes
            if (!node.isVisibleToUser) return@repeat
            node.getBoundsInScreen(bounds)
            if (node.isEnabled && !bounds.isEmpty) nodes.add(node)
            for (index in 0 until node.childCount) node.getChild(index)?.let(candidates::addLast)
        }
        return nodes
    }

    private fun List<AccessibilityNodeInfo>.findControl(control: CameraControl): AccessibilityNodeInfo? =
        firstOrNull { it.hasLabel(control) } ?: firstOrNull { it.controlId in control.viewIds }

    private fun AccessibilityNodeInfo.isActiveTab(control: CameraControl): Boolean =
        (isSelected || isChecked || parent?.isSelected == true) && (hasLabel(control) || controlId in control.viewIds)

    private fun AccessibilityNodeInfo.hasLabel(control: CameraControl): Boolean = hasLabel(control.labels)

    private fun AccessibilityNodeInfo.hasLabel(labels: Set<String>): Boolean =
        text.normalized() in labels || contentDescription.normalized() in labels

    private val AccessibilityNodeInfo.controlId: String?
        get() = viewIdResourceName?.substringAfterLast('/')

    private fun CharSequence?.normalized(): String =
        this?.toString()?.trim()?.replace(spaces, " ")?.lowercase(Locale.ROOT).orEmpty()

    private fun calibrationKey(root: AccessibilityNodeInfo): String {
        val bounds = Rect()
        root.getBoundsInScreen(bounds)
        return "${root.packageName}/${root.className}/${bounds.flattenToString()}/${displayRotation()}"
    }

    private fun displayRotation(): Int {
        @Suppress("DEPRECATION")
        return windowsManager.defaultDisplay.rotation
    }

    private fun savedPoint(root: AccessibilityNodeInfo, control: CameraControl): Pair<Float, Float>? {
        val key = calibrationKey(root, control)
        val x = preferences.getFloat("$key.x", -1f)
        val y = preferences.getFloat("$key.y", -1f)
        return if (x >= 0 && y >= 0) x to y else null
    }

    private fun calibrationKey(root: AccessibilityNodeInfo, control: CameraControl): String {
        val screen = calibrationKey(root)
        // Keep existing shutter calibrations usable for Photo mode.
        return if (control == CameraControl.PHOTO_SHUTTER) screen else "$screen/${control.name}"
    }

    private fun showCalibrationPrompt(control: CameraControl) {
        val prompt = Button(this).apply {
            text = "Buka mode ${control.cameraScreen}, lalu ketuk di sini"
            isAllCaps = false
            setOnClickListener {
                removeOverlay()
                cameraRoot()?.let { showCalibration(it, control) }
                    ?: Toast.makeText(this@ShutterService, "Buka kamera untuk kalibrasi.", Toast.LENGTH_LONG).show()
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (resources.displayMetrics.density * 28).toInt()
        }
        addOverlay(prompt, params)
    }

    private fun showCalibration(root: AccessibilityNodeInfo, control: CameraControl) {
        val key = calibrationKey(root, control)
        val bounds = Rect()
        root.getBoundsInScreen(bounds)
        val tip = TextView(this).apply {
            text = "Ketuk ${control.title}. Ketuk pita ini untuk batal."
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
                        Toast.makeText(this@ShutterService, "${control.title} tersimpan. Mulai sesi dari Take a Pict.", Toast.LENGTH_LONG).show()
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
        addOverlay(tip, params)
    }

    private fun addOverlay(view: View, params: WindowManager.LayoutParams) {
        runCatching { windowsManager.addView(view, params) }
            .onSuccess { overlay = view }
            .onFailure { Toast.makeText(this, "Kalibrasi tidak dapat dibuka.", Toast.LENGTH_LONG).show() }
    }

    private fun removeOverlay() {
        overlay?.let { runCatching { windowsManager.removeView(it) } }
        overlay = null
    }
}
