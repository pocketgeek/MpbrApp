package com.example.mpbr

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Calendar

actual fun renderImage(draw: (newCanvas: (width: Int, height: Int) -> ChartCanvas) -> Unit): ImageBitmap {
    var bmp: Bitmap? = null
    draw { w, h ->
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp = it }.let { AndroidChartCanvas(Canvas(it)) }
    }
    return checkNotNull(bmp) { "renderer never requested a canvas" }.asImageBitmap()
}

actual fun nowLocal(): LocalStamp {
    val c = Calendar.getInstance()
    return LocalStamp(
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND)
    )
}
