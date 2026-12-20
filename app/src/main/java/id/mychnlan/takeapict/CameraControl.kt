package id.mychnlan.takeapict

internal enum class CameraMode(val wireName: String) {
    PHOTO("photo"),
    VIDEO("video"),
}

internal enum class CameraControl(
    val title: String,
    val cameraScreen: String,
    val labels: Set<String>,
    val viewIds: Set<String> = emptySet(),
) {
    PHOTO_SHUTTER(
        "Shutter foto", "Foto",
        setOf("take photo", "take picture", "capture photo", "camera shutter", "shutter", "ambil foto", "ambil gambar", "jepret"),
        setOf("shutter", "shutter_button", "shutter_button_view", "capture_button"),
    ),
    VIDEO_SHUTTER(
        "Shutter video", "Video",
        setOf("record video", "start recording", "start video recording", "start video", "rekam video", "mulai merekam", "mulai rekam video"),
        setOf("record_button", "video_shutter_button", "start_recording_button", "video_record_button"),
    ),
    PHOTO_MODE(
        "Tab Foto", "Video",
        setOf("photo", "picture", "photo mode", "foto", "mode foto"),
        setOf("photo_mode", "photo_mode_button"),
    ),
    VIDEO_MODE(
        "Tab Video", "Foto",
        setOf("video", "video mode", "mode video"),
        setOf("video_mode", "video_mode_button"),
    ),
    FLIP_PHOTO("Ganti kamera di mode Foto", "Foto", flipLabels, flipIds),
    FLIP_VIDEO("Ganti kamera di mode Video", "Video", flipLabels, flipIds),
    STOP_RECORDING(
        "Berhenti merekam", "Video",
        setOf("stop recording", "stop video recording", "stop video", "berhenti merekam", "hentikan rekaman", "hentikan perekaman"),
        setOf("stop_recording_button", "stop_video_button"),
    );

    companion object {
        val calibratable = entries.filterNot { it == STOP_RECORDING }
        val photoCaptureLabels = PHOTO_SHUTTER.labels - setOf("camera shutter", "shutter")
    }
}

private val flipLabels = setOf(
    "switch camera", "switch cameras", "flip camera", "swap camera", "switch to front camera",
    "switch to rear camera", "switch to back camera", "ganti kamera", "alih kamera",
    "beralih kamera", "ganti ke kamera depan", "ganti ke kamera belakang",
)
private val flipIds = setOf("switch_camera", "switch_camera_button", "camera_switch", "flip_camera", "camera_toggle")
