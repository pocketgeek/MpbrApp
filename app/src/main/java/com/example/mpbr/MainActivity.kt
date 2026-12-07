package com.example.mpbr

import android.Manifest
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.print.PrintManager
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.content.edit
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android host for the shared UI (MpbrApp in shared/commonMain). Everything here is
 * the Android side of [MpbrPlatform]: SharedPreferences sessions, MediaStore save,
 * FileProvider share, PrintManager print (BitmapPagesPrintAdapter), AudioTrack sound, Toast messages.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MpbrApp(rememberAndroidPlatform()) }
    }
}

@Composable
private fun rememberAndroidPlatform(): MpbrPlatform {
    val context = LocalContext.current
    // WRITE_EXTERNAL_STORAGE is only needed (and only declared, maxSdkVersion=28)
    // for MediaStore inserts on API < 29.
    val onPermissionResult = remember { mutableStateOf<(Boolean) -> Unit>({}) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> onPermissionResult.value(granted) }
    return remember(context) {
        AndroidPlatform(context) { onGranted ->
            onPermissionResult.value = onGranted
            permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

private class AndroidPlatform(
    private val context: Context,
    private val requestWritePermission: (onResult: (granted: Boolean) -> Unit) -> Unit
) : MpbrPlatform {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readSessionsJson(): String? = prefs.getString("sessions", null)

    override fun writeSessionsJson(json: String) = prefs.edit { putString("sessions", json) }

    override fun saveChart(charts: List<ImageBitmap>, ammoLabel: String, onResult: (message: String) -> Unit) {
        fun doSave() {
            val now = nowLocal()
            val ok = charts.withIndex().all { (i, chart) ->
                saveDopeChart(context, chart.asAndroidBitmap(), dopeChartFileName(ammoLabel, now, i + 1))
            }
            onResult(when {
                !ok -> "Save failed"
                charts.size > 1 -> "Saved ${charts.size} pages to Pictures/MPBR DOPE Charts"
                else -> "Saved to Pictures/MPBR DOPE Charts"
            })
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
        ) {
            requestWritePermission { granted -> if (granted) doSave() }
        } else {
            doSave()
        }
    }

    override fun shareChart(charts: List<ImageBitmap>, ammoLabel: String, onResult: (message: String) -> Unit) {
        if (!shareDopeChart(context, charts.map { it.asAndroidBitmap() }, ammoLabel)) onResult("Share failed")
    }

    override fun printChart(charts: List<ImageBitmap>, jobName: String) {
        // Always our own adapter, not PrintHelper: PrintHelper only prints one bitmap and
        // labels every job a photo, which print services (e.g. Mopria) print single-sided.
        context.getSystemService(PrintManager::class.java)
            .print(jobName, BitmapPagesPrintAdapter(context, charts.map { it.asAndroidBitmap() }, jobName), null)
    }

    override fun playGunshot() {
        if (!gunshotPlaying.compareAndSet(false, true)) return
        Thread {
            val buf = gunshotPcm()
            val minBuf = AudioTrack.getMinBufferSize(
                GUNSHOT_SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            @Suppress("DEPRECATION")
            val track = AudioTrack(
                AudioManager.STREAM_MUSIC, GUNSHOT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, buf.size * 2), AudioTrack.MODE_STATIC
            )
            track.write(buf, 0, buf.size)
            track.play()
            Thread.sleep(600)
            track.stop()
            track.release()
            gunshotPlaying.set(false)
        }.start()
    }

    override fun showMessage(text: String): Boolean {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        return true
    }

    private companion object {
        const val PREFS_NAME = "mpbr_sessions"
        val gunshotPlaying = AtomicBoolean(false)
    }
}

/** Saves [bmp] as JPEG [name] in Pictures/MPBR DOPE Charts via MediaStore. Returns true on success. */
private fun saveDopeChart(context: Context, bmp: Bitmap, name: String): Boolean {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE,    "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MPBR DOPE Charts")
                put(MediaStore.Images.Media.IS_PENDING,    1)
            }
        }
        val uri = context.contentResolver
            .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)
            ?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        true
    } catch (_: Exception) { false }
}

/**
 * Writes [bitmaps] (the chart's pages) as JPEGs into the app cache and opens the system share sheet.
 * The file is served to the receiving app through the FileProvider declared in
 * the manifest (authority "<applicationId>.fileprovider", scope: cache/shared_charts
 * per res/xml/file_paths.xml). Stale share files are dropped first so the cache
 * only ever holds the chart currently being shared. Returns false on failure.
 */
private fun shareDopeChart(context: Context, bitmaps: List<Bitmap>, ammoLabel: String): Boolean = try {
    val dir = File(context.cacheDir, "shared_charts")
    dir.mkdirs()
    dir.listFiles()?.forEach { it.delete() }
    val now = nowLocal()
    val uris = bitmaps.mapIndexed { i, bmp ->
        val file = File(dir, dopeChartFileName(ammoLabel, now, i + 1))
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uris.single())
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "image/jpeg"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        // The read grant reaches every URI only through ClipData.
        clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share DOPE Chart"))
    true
} catch (_: Exception) { false }
