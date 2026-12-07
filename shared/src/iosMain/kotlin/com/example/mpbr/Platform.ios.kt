package com.example.mpbr

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.AVFAudio.AVAudioPlayer
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitSecond
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIPrintInfo
import platform.UIKit.UIPrintInfoOutputType
import platform.UIKit.UIPrintInteractionController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual fun renderImage(draw: (newCanvas: (width: Int, height: Int) -> ChartCanvas) -> Unit): ImageBitmap {
    var bmp: Bitmap? = null
    draw { w, h ->
        Bitmap().also { it.allocN32Pixels(w, h); bmp = it }.let { SkiaChartCanvas(org.jetbrains.skia.Canvas(it)) }
    }
    return checkNotNull(bmp) { "renderer never requested a canvas" }.asComposeImageBitmap()
}

actual fun nowLocal(): LocalStamp {
    val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or
        NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitSecond
    val c = NSCalendar.currentCalendar.components(units, fromDate = NSDate())
    return LocalStamp(c.year.toInt(), c.month.toInt(), c.day.toInt(), c.hour.toInt(), c.minute.toInt(), c.second.toInt())
}

/** iOS entry point, hosted by the iosApp Xcode project (Phase 4). */
fun MainViewController(): UIViewController = ComposeUIViewController {
    MpbrApp(remember { IosPlatform() })
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData = usePinned { pinned ->
    NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
}

private fun ImageBitmap.jpegData(): NSData? =
    Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.JPEG, 95)?.bytes?.toNSData()

private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)

/** Top-most presented view controller of the key window, for presenting share/print UI. */
private fun topViewController(): UIViewController? {
    val window = UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .flatMap { scene -> scene.windows.filterIsInstance<UIWindow>() }
        .let { windows -> windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull() }
    var vc = window?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosPlatform : MpbrPlatform {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun readSessionsJson(): String? = defaults.stringForKey(SESSIONS_KEY)

    override fun writeSessionsJson(json: String) = defaults.setObject(json, forKey = SESSIONS_KEY)

    override fun saveChart(charts: List<ImageBitmap>, ammoLabel: String, onResult: (message: String) -> Unit) {
        val images = charts.map { chart -> chart.jpegData()?.let { UIImage(data = it) } ?: return onResult("Save failed") }
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
            if (status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited) {
                PHPhotoLibrary.sharedPhotoLibrary().performChanges({
                    images.forEach { PHAssetChangeRequest.creationRequestForAssetFromImage(it) }
                }) { ok, _ ->
                    onMain {
                        onResult(when {
                            !ok -> "Save failed"
                            images.size > 1 -> "Saved ${images.size} pages to Photos"
                            else -> "Saved to Photos"
                        })
                    }
                }
            } else {
                onMain { onResult("Allow Photos access in Settings to save charts") }
            }
        }
    }

    override fun shareChart(charts: List<ImageBitmap>, ammoLabel: String, onResult: (message: String) -> Unit) {
        // Share a named file (not a bare image) so receivers keep "DOPE_<load>_<time>.jpg".
        // Stale share files are dropped first, as on Android.
        val dir = NSTemporaryDirectory() + "shared_charts"
        val fm = NSFileManager.defaultManager
        fm.removeItemAtPath(dir, null)
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val now = nowLocal()
        val urls = charts.mapIndexed { i, chart ->
            val path = "$dir/${dopeChartFileName(ammoLabel, now, i + 1)}"
            val data = chart.jpegData()
            if (data == null || !data.writeToFile(path, atomically = true)) { onResult("Share failed"); return }
            NSURL.fileURLWithPath(path)
        }
        val presenter = topViewController() ?: run { onResult("Share failed"); return }
        val sheet = UIActivityViewController(activityItems = urls, applicationActivities = null)
        // iPad presents the share sheet as a popover, which needs an anchor.
        sheet.popoverPresentationController?.let { pop ->
            pop.sourceView = presenter.view
            pop.sourceRect = presenter.view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) }
        }
        presenter.presentViewController(sheet, animated = true, completion = null)
    }

    override fun printChart(charts: List<ImageBitmap>, jobName: String) {
        val images = charts.map { chart -> chart.jpegData()?.let { UIImage(data = it) } ?: return }
        val info = UIPrintInfo.printInfo().apply {
            this.jobName = jobName
            outputType = UIPrintInfoOutputType.UIPrintInfoOutputGeneral
        }
        UIPrintInteractionController.sharedPrintController.apply {
            printInfo = info
            // UIKit scales each image to fit its own page.
            if (images.size == 1) printingItem = images.single() else printingItems = images
            presentAnimated(true, completionHandler = null)
        }
    }

    override fun playGunshot() {
        if (gunshotPlayer?.playing == true) return
        gunshotPlayer = AVAudioPlayer(data = pcm16MonoToWav(gunshotPcm(), GUNSHOT_SAMPLE_RATE).toNSData(), error = null)
            .also { it.play() }
    }

    override fun showMessage(text: String): Boolean = false   // no native toast: shared UI uses a snackbar

    private companion object {
        const val SESSIONS_KEY = "mpbr_sessions.sessions"
        /** Held so the player isn't released mid-sound. */
        var gunshotPlayer: AVAudioPlayer? = null
    }
}
