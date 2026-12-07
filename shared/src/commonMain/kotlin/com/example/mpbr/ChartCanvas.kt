package com.example.mpbr

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * Minimal platform-neutral 2D canvas used by the reticle illustration and DOPE chart
 * drawing code (ChartDrawing.kt). It deliberately mirrors the subset of
 * android.graphics.Canvas / Paint / Path that code was written against, so the
 * drawing logic moved into common code almost verbatim:
 *   - Android: AndroidChartCanvas (androidMain) forwards 1:1 to android.graphics.Canvas,
 *     so Android output is pixel-identical to the pre-port renderer.
 *   - iOS:     a Skia-backed implementation (Skia is also the engine under Android's
 *     Canvas, so geometry, stroking and anti-aliasing match; only fonts differ).
 *
 * Semantics (defaults, angles, hairlines) follow android.graphics exactly — when in
 * doubt about what a call does, the Android documentation is the spec.
 */

/** ARGB color ints, same encoding as android.graphics.Color. */
object ChartColor {
    const val BLACK   = 0xFF000000.toInt()
    const val DKGRAY  = 0xFF444444.toInt()
    const val LTGRAY  = 0xFFCCCCCC.toInt()
    const val WHITE   = 0xFFFFFFFF.toInt()

    fun rgb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
}

enum class PaintStyle { FILL, STROKE, FILL_AND_STROKE }
enum class TextAlign { LEFT, CENTER, RIGHT }
enum class StrokeCap { BUTT, ROUND, SQUARE }
enum class StrokeJoin { MITER, ROUND, BEVEL }
enum class PathDirection { CW, CCW }

/**
 * Mutable paint, configured with `.apply { ... }` like android.graphics.Paint.
 * Defaults match a new android.graphics.Paint (black, hairline stroke width 0,
 * FILL, 12 px text, left-aligned, butt caps, miter joins).
 * [antiAlias] = true corresponds to `Paint(Paint.ANTI_ALIAS_FLAG)`, false to `Paint()`.
 */
class ChartPaint(var antiAlias: Boolean = true) {
    var color: Int = ChartColor.BLACK
    var strokeWidth: Float = 0f
    var style: PaintStyle = PaintStyle.FILL
    var textSize: Float = 12f
    var bold: Boolean = false
    var textAlign: TextAlign = TextAlign.LEFT
    var strokeCap: StrokeCap = StrokeCap.BUTT
    var strokeJoin: StrokeJoin = StrokeJoin.MITER
    /** On/off interval lengths for a dashed stroke (DashPathEffect with phase 0), or null. */
    var dash: FloatArray? = null
}

data class ChartRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Recorded path; each platform replays [ops] into its native path type. */
class ChartPath {
    sealed interface Op
    data class MoveTo(val x: Float, val y: Float) : Op
    data class LineTo(val x: Float, val y: Float) : Op
    data class AddCircle(val x: Float, val y: Float, val radius: Float, val dir: PathDirection) : Op
    data object Close : Op

    val ops = mutableListOf<Op>()

    fun moveTo(x: Float, y: Float) { ops += MoveTo(x, y) }
    fun lineTo(x: Float, y: Float) { ops += LineTo(x, y) }
    fun addCircle(x: Float, y: Float, radius: Float, dir: PathDirection) { ops += AddCircle(x, y, radius, dir) }
    fun close() { ops += Close }
}

interface ChartCanvas {
    fun drawColor(color: Int)
    fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: ChartPaint)
    fun drawCircle(cx: Float, cy: Float, radius: Float, paint: ChartPaint)
    /** Angles in degrees, 0° = 3 o'clock, positive sweep = clockwise (Android convention). */
    fun drawArc(oval: ChartRect, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: ChartPaint)
    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: ChartPaint)
    fun drawPath(path: ChartPath, paint: ChartPaint)
    /** [y] is the text baseline; [x] is interpreted per [ChartPaint.textAlign]. */
    fun drawText(text: String, x: Float, y: Float, paint: ChartPaint)
    fun measureText(text: String, paint: ChartPaint): Float
    fun save(): Int
    fun clipPath(path: ChartPath)
    fun restoreToCount(saveCount: Int)
    /** Shifts the origin, until the matching [restoreToCount]. */
    fun translate(dx: Float, dy: Float)
}

/** Same contract as androidx.core.graphics.withClip(Path). */
inline fun ChartCanvas.withClip(clipPath: ChartPath, block: ChartCanvas.() -> Unit) {
    val checkpoint = save()
    clipPath(clipPath)
    try {
        block()
    } finally {
        restoreToCount(checkpoint)
    }
}

/**
 * java.lang.Math.round semantics (ties toward +∞) for common code. Kotlin's
 * roundToInt/roundToLong document the same tie rule and are Math.round on the JVM.
 */
fun mathRound(x: Float): Int = x.roundToInt()
fun mathRound(x: Double): Long = x.roundToLong()
