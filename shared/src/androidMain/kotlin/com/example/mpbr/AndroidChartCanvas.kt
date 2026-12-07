package com.example.mpbr

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/**
 * [ChartCanvas] over an android.graphics.Canvas. Each call maps 1:1 onto the
 * android.graphics call the drawing code made before it moved to common code, with
 * a fresh Paint built per call exactly as that code did, so output is pixel-identical.
 */
class AndroidChartCanvas(private val canvas: Canvas) : ChartCanvas {

    private fun ChartPaint.toAndroid(): Paint =
        Paint(if (antiAlias) Paint.ANTI_ALIAS_FLAG else 0).also { p ->
            p.color = color
            p.strokeWidth = strokeWidth
            p.style = when (style) {
                PaintStyle.FILL -> Paint.Style.FILL
                PaintStyle.STROKE -> Paint.Style.STROKE
                PaintStyle.FILL_AND_STROKE -> Paint.Style.FILL_AND_STROKE
            }
            p.textSize = textSize
            if (bold) p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = when (textAlign) {
                TextAlign.LEFT -> Paint.Align.LEFT
                TextAlign.CENTER -> Paint.Align.CENTER
                TextAlign.RIGHT -> Paint.Align.RIGHT
            }
            p.strokeCap = when (strokeCap) {
                StrokeCap.BUTT -> Paint.Cap.BUTT
                StrokeCap.ROUND -> Paint.Cap.ROUND
                StrokeCap.SQUARE -> Paint.Cap.SQUARE
            }
            p.strokeJoin = when (strokeJoin) {
                StrokeJoin.MITER -> Paint.Join.MITER
                StrokeJoin.ROUND -> Paint.Join.ROUND
                StrokeJoin.BEVEL -> Paint.Join.BEVEL
            }
            dash?.let { p.pathEffect = DashPathEffect(it, 0f) }
        }

    private fun ChartPath.toAndroid(): Path = Path().also { p ->
        for (op in ops) when (op) {
            is ChartPath.MoveTo -> p.moveTo(op.x, op.y)
            is ChartPath.LineTo -> p.lineTo(op.x, op.y)
            is ChartPath.AddCircle -> p.addCircle(op.x, op.y, op.radius,
                if (op.dir == PathDirection.CW) Path.Direction.CW else Path.Direction.CCW)
            ChartPath.Close -> p.close()
        }
    }

    override fun drawColor(color: Int) = canvas.drawColor(color)

    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: ChartPaint) =
        canvas.drawLine(startX, startY, stopX, stopY, paint.toAndroid())

    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: ChartPaint) =
        canvas.drawCircle(cx, cy, radius, paint.toAndroid())

    override fun drawArc(oval: ChartRect, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: ChartPaint) =
        canvas.drawArc(RectF(oval.left, oval.top, oval.right, oval.bottom), startAngle, sweepAngle, useCenter, paint.toAndroid())

    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: ChartPaint) =
        canvas.drawRect(left, top, right, bottom, paint.toAndroid())

    override fun drawPath(path: ChartPath, paint: ChartPaint) =
        canvas.drawPath(path.toAndroid(), paint.toAndroid())

    override fun drawText(text: String, x: Float, y: Float, paint: ChartPaint) =
        canvas.drawText(text, x, y, paint.toAndroid())

    override fun measureText(text: String, paint: ChartPaint): Float = paint.toAndroid().measureText(text)

    override fun save(): Int = canvas.save()

    override fun clipPath(path: ChartPath) {
        canvas.clipPath(path.toAndroid())
    }

    override fun restoreToCount(saveCount: Int) = canvas.restoreToCount(saveCount)

    override fun translate(dx: Float, dy: Float) = canvas.translate(dx, dy)
}
