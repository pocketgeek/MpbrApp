package com.example.mpbr

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface

/**
 * [ChartCanvas] over a Skia canvas (iOS). Android's Canvas is itself Skia, so
 * shapes, stroking, clipping and anti-aliasing match the Android renderer; text uses
 * the iOS system font instead of Roboto, so glyph shapes and widths differ slightly.
 */
class SkiaChartCanvas(private val canvas: Canvas) : ChartCanvas {

    private fun ChartPaint.toSkia(): Paint = Paint().also { p ->
        p.isAntiAlias = antiAlias
        p.color = color
        p.strokeWidth = strokeWidth
        p.mode = when (style) {
            PaintStyle.FILL -> PaintMode.FILL
            PaintStyle.STROKE -> PaintMode.STROKE
            PaintStyle.FILL_AND_STROKE -> PaintMode.STROKE_AND_FILL
        }
        p.strokeCap = when (strokeCap) {
            StrokeCap.BUTT -> PaintStrokeCap.BUTT
            StrokeCap.ROUND -> PaintStrokeCap.ROUND
            StrokeCap.SQUARE -> PaintStrokeCap.SQUARE
        }
        p.strokeJoin = when (strokeJoin) {
            StrokeJoin.MITER -> PaintStrokeJoin.MITER
            StrokeJoin.ROUND -> PaintStrokeJoin.ROUND
            StrokeJoin.BEVEL -> PaintStrokeJoin.BEVEL
        }
        dash?.let { p.pathEffect = PathEffect.makeDash(it, 0f) }
    }

    private fun ChartPath.toSkia(): Path = PathBuilder().also { p ->
        for (op in ops) when (op) {
            is ChartPath.MoveTo -> p.moveTo(op.x, op.y)
            is ChartPath.LineTo -> p.lineTo(op.x, op.y)
            is ChartPath.AddCircle -> p.addCircle(op.x, op.y, op.radius,
                if (op.dir == PathDirection.CW) org.jetbrains.skia.PathDirection.CLOCKWISE
                else org.jetbrains.skia.PathDirection.COUNTER_CLOCKWISE)
            ChartPath.Close -> p.closePath()
        }
    }.detach()

    private fun ChartPaint.font(): Font = Font(if (bold) boldFace else regularFace, textSize)

    // Sum of glyph advances: the width drawString() actually covers. skiko's
    // Font.measureTextWidth() under-reports it badly (645 px vs 1429 px drawn for a
    // 50-character 54 px line), which broke DOPE chart text wrapping and centering.
    private fun Font.advance(text: String): Float = getWidths(getStringGlyphs(text)).sum()

    override fun drawColor(color: Int) {
        canvas.drawPaint(Paint().also { it.color = color })
    }

    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: ChartPaint) {
        canvas.drawLine(startX, startY, stopX, stopY, paint.toSkia())
    }

    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: ChartPaint) {
        canvas.drawCircle(cx, cy, radius, paint.toSkia())
    }

    override fun drawArc(oval: ChartRect, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: ChartPaint) {
        canvas.drawArc(oval.left, oval.top, oval.right, oval.bottom, startAngle, sweepAngle, useCenter, paint.toSkia())
    }

    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: ChartPaint) {
        canvas.drawRect(Rect.makeLTRB(left, top, right, bottom), paint.toSkia())
    }

    override fun drawPath(path: ChartPath, paint: ChartPaint) {
        canvas.drawPath(path.toSkia(), paint.toSkia())
    }

    override fun drawText(text: String, x: Float, y: Float, paint: ChartPaint) {
        val font = paint.font()
        val dx = when (paint.textAlign) {
            TextAlign.LEFT -> 0f
            TextAlign.CENTER -> font.advance(text) / 2f
            TextAlign.RIGHT -> font.advance(text)
        }
        canvas.drawString(text, x - dx, y, font, paint.toSkia())
    }

    override fun measureText(text: String, paint: ChartPaint): Float = paint.font().advance(text)

    override fun save(): Int = canvas.save()

    override fun clipPath(path: ChartPath) {
        canvas.clipPath(path.toSkia(), ClipMode.INTERSECT, true)
    }

    override fun restoreToCount(saveCount: Int) {
        canvas.restoreToCount(saveCount)
    }

    override fun translate(dx: Float, dy: Float) {
        canvas.translate(dx, dy)
    }

    private companion object {
        val regularFace: Typeface by lazy { systemFace(FontStyle.NORMAL) }
        val boldFace: Typeface by lazy { systemFace(FontStyle.BOLD) }

        fun systemFace(style: FontStyle): Typeface =
            FontMgr.default.matchFamilyStyle("Helvetica Neue", style)
                ?: FontMgr.default.legacyMakeTypeface("", style)
                ?: error("no system typeface")
    }
}

/** Renders [draw] onto a fresh raster surface of the size it requests and returns PNG bytes. */
fun renderToPng(draw: (newCanvas: (width: Int, height: Int) -> ChartCanvas) -> Unit): ByteArray {
    var surface: Surface? = null
    draw { w, h -> Surface.makeRasterN32Premul(w, h).also { surface = it }.let { SkiaChartCanvas(it.canvas) } }
    val s = checkNotNull(surface) { "renderer never requested a canvas" }
    return checkNotNull(s.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)) { "PNG encode failed" }.bytes
}
