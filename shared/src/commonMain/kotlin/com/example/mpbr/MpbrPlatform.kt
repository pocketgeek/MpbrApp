package com.example.mpbr

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Everything the shared UI needs from the host OS. Android: AndroidPlatform in :app.
 * iOS: IosPlatform in shared/iosMain. Implementations report outcomes through
 * [onResult] callbacks as user-facing text, which the UI shows via [showMessage].
 */
interface MpbrPlatform {
    /** Raw sessions JSON array as last written by [writeSessionsJson], or null if none. */
    fun readSessionsJson(): String?
    fun writeSessionsJson(json: String)

    /** Save [chart] to the photo library / gallery; may first ask for permission. */
    fun saveChart(chart: ImageBitmap, ammoLabel: String, onResult: (message: String) -> Unit)

    /** Open the system share sheet for [chart] as a JPEG. */
    fun shareChart(chart: ImageBitmap, ammoLabel: String, onResult: (message: String) -> Unit)

    /** Open the system print dialog for [chart], scaled to fit the page. */
    fun printChart(chart: ImageBitmap, jobName: String)

    /** The five-tap easter egg on the "Ammunition" label. */
    fun playGunshot()

    /**
     * Show a short transient message natively (Android: Toast) and return true, or
     * return false to have the shared UI show it as a snackbar (iOS has no toast).
     */
    fun showMessage(text: String): Boolean
}

/**
 * Renders a chart drawing into an [ImageBitmap]. [draw] calls its `newCanvas(width,
 * height)` argument at least once; the last canvas requested becomes the image
 * (renderDopeChart first asks for a 1×1 canvas to measure text).
 * Android: android.graphics.Bitmap + AndroidChartCanvas. iOS: Skia bitmap + SkiaChartCanvas.
 */
expect fun renderImage(draw: (newCanvas: (width: Int, height: Int) -> ChartCanvas) -> Unit): ImageBitmap

/** Local wall-clock date and time, for session names, chart dates and file names. */
data class LocalStamp(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int) {
    private fun Int.p2() = toString().padStart(2, '0')
    /** yyyy-MM-dd */
    fun isoDate() = "$year-${month.p2()}-${day.p2()}"
    /** MM/dd */
    fun monthDay() = "${month.p2()}/${day.p2()}"
    /** yyyyMMdd_HHmmss */
    fun fileStamp() = "$year${month.p2()}${day.p2()}_${hour.p2()}${minute.p2()}${second.p2()}"
}

expect fun nowLocal(): LocalStamp

/** "DOPE_<label with non-alphanumerics as _>_<yyyyMMdd_HHmmss>.jpg" */
fun dopeChartFileName(ammoLabel: String, now: LocalStamp = nowLocal()): String =
    "DOPE_${ammoLabel.replace(Regex("[^A-Za-z0-9]"), "_")}_${now.fileStamp()}.jpg"
