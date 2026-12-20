package id.mychnlan.takeapict

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var statusText: TextView
    private lateinit var permissionButton: Button
    private lateinit var sessionButton: Button
    private lateinit var calibrationButton: Button
    private lateinit var stopButton: Button

    private data class Camera(val name: String, val intent: Intent)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(32))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(244, 248, 245))
            isFillViewport = true
            addView(page)
        }
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        setContentView(scroll)
        page.addView(TextView(this).apply {
            text = "Take a Pict"
            textSize = 34f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(20, 54, 47))
        })
        page.addView(TextView(this).apply {
            text = "Kendalikan foto, video, dan kamera depan atau belakang dari Forerunner 165. Hasilnya tersimpan di kamera bawaan."
            textSize = 16f
            setPadding(0, dp(8), 0, dp(16))
        })
        statusText = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.rgb(21, 63, 53))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(Color.rgb(224, 237, 228))
        }
        page.addView(statusText)
        permissionButton = button(page, "Buka pengaturan Aksesibilitas") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        sessionButton = button(page, "Mulai sesi dan buka Kamera") {
            chooseCamera { service, camera ->
                service.startSession(camera.intent.component!!.packageName)
                openCamera(service, camera)
            }
        }
        calibrationButton = button(page, "Kalibrasi kontrol kamera") {
            val controls = CameraControl.calibratable
            AlertDialog.Builder(this).setTitle("Pilih kontrol yang akan dikalibrasi")
                .setItems(controls.map(CameraControl::title).toTypedArray()) { _, choice ->
                    chooseCamera { service, camera ->
                        service.calibrate(camera.intent.component!!.packageName, controls[choice])
                        openCamera(service, camera)
                    }
                }.show()
        }
        stopButton = button(page, "Akhiri sesi") { ShutterService.instance?.stopSession() }
    }

    override fun onResume() {
        super.onResume()
        ShutterService.instance?.onChange = ::render
        render()
    }

    override fun onPause() {
        ShutterService.instance?.onChange = null
        super.onPause()
    }

    private fun render() {
        val service = ShutterService.instance
        statusText.text = service?.status ?: "Aktifkan Take a Pict di Aksesibilitas untuk memakai tombol shutter."
        permissionButton.visibility = if (service == null) View.VISIBLE else View.GONE
        sessionButton.isEnabled = service != null
        calibrationButton.isEnabled = service != null
        stopButton.isEnabled = service?.active == true
    }

    private fun chooseCamera(action: (ShutterService, Camera) -> Unit) {
        val service = ShutterService.instance ?: return
        val cameraAction = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        val cameras = packageManager.queryIntentActivities(cameraAction, 0)
            .filter { it.activityInfo.applicationInfo.flags and systemFlags != 0 }
            .distinctBy { it.activityInfo.packageName }
            .map {
                Camera(
                    it.loadLabel(packageManager).toString(),
                    Intent(cameraAction).setClassName(it.activityInfo.packageName, it.activityInfo.name),
                )
            }
        when (cameras.size) {
            0 -> Toast.makeText(this, "Kamera bawaan tidak ditemukan.", Toast.LENGTH_LONG).show()
            1 -> action(service, cameras.single())
            else -> AlertDialog.Builder(this).setTitle("Pilih kamera bawaan")
                .setItems(cameras.map(Camera::name).toTypedArray()) { _, choice ->
                    if (ShutterService.instance === service) action(service, cameras[choice])
                }.show()
        }
    }

    private fun openCamera(service: ShutterService, camera: Camera) {
        runCatching { startActivity(camera.intent) }.onFailure {
            service.stopSession()
            Toast.makeText(this, "Kamera bawaan tidak dapat dibuka.", Toast.LENGTH_LONG).show()
        }
    }

    private fun button(page: LinearLayout, label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(52)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { action() }
            page.addView(this)
        }
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
