package com.example.mpbr

import java.io.File
import kotlin.test.Test

/**
 * A development tool, not a test: it does nothing unless RET_OUT names a directory. Then it
 * writes the on-screen reticle card of every preset whose name contains RET_FILTER (several
 * substrings separated by "|"; all presets when unset) as an SVG, so a drawing can be laid
 * over the maker's artwork without a device:
 *
 *   RET_OUT=/some/dir RET_FILTER="V-Plex|VMR-1" ./gradlew :shared:testAndroidHostTest --tests '*SvgRenderDumpTest*'
 *
 * The scope circle is at x = 286, y = 280 with r = 224 on the 1100 x 560 card. Geometry is
 * what the app draws; text widths are approximate (no font metrics on the host).
 */
class SvgRenderDumpTest {
    private class SvgCanvas(val w: Int, val h: Int) : ChartCanvas {
        val sb = StringBuilder()
        private var depth = 0
        private var clipId = 0
        private fun col(c: Int) = "#%06x".format(c and 0xFFFFFF)
        private fun paint(p: ChartPaint, forceStroke: Boolean = false): String =
            if (p.style == PaintStyle.STROKE || forceStroke)
                "fill=\"none\" stroke=\"${col(p.color)}\" stroke-width=\"${p.strokeWidth.coerceAtLeast(1f)}\"" +
                    (p.dash?.let { " stroke-dasharray=\"${it.joinToString(",")}\"" } ?: "") +
                    (if (p.strokeCap == StrokeCap.ROUND) " stroke-linecap=\"round\"" else "")
            else "fill=\"${col(p.color)}\" stroke=\"none\""
        private fun d(path: ChartPath): String = buildString {
            for (op in path.ops) when (op) {
                is ChartPath.MoveTo -> append("M${op.x} ${op.y} ")
                is ChartPath.LineTo -> append("L${op.x} ${op.y} ")
                is ChartPath.AddCircle -> append("M${op.x - op.radius} ${op.y} a${op.radius} ${op.radius} 0 1 0 ${2 * op.radius} 0 a${op.radius} ${op.radius} 0 1 0 ${-2 * op.radius} 0 Z ")
                ChartPath.Close -> append("Z ")
            }
        }
        override fun drawColor(color: Int) { sb.append("<rect width=\"$w\" height=\"$h\" fill=\"${col(color)}\"/>\n") }
        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: ChartPaint) {
            sb.append("<line x1=\"$startX\" y1=\"$startY\" x2=\"$stopX\" y2=\"$stopY\" ${paint(paint, true)}/>\n")
        }
        override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: ChartPaint) {
            sb.append("<circle cx=\"$cx\" cy=\"$cy\" r=\"$radius\" ${paint(paint)}/>\n")
        }
        override fun drawArc(oval: ChartRect, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: ChartPaint) {
            val rx = (oval.right - oval.left) / 2; val ry = (oval.bottom - oval.top) / 2
            val cx = oval.left + rx; val cy = oval.top + ry
            fun pt(a: Float) = Pair(cx + rx * kotlin.math.cos(Math.toRadians(a.toDouble())).toFloat(), cy + ry * kotlin.math.sin(Math.toRadians(a.toDouble())).toFloat())
            val (x0, y0) = pt(startAngle); val (x1, y1) = pt(startAngle + sweepAngle)
            val large = if (kotlin.math.abs(sweepAngle) > 180f) 1 else 0
            val sweep = if (sweepAngle >= 0f) 1 else 0
            sb.append("<path d=\"M$x0 $y0 A$rx $ry 0 $large $sweep $x1 $y1\" ${paint(paint)}/>\n")
        }
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: ChartPaint) {
            sb.append("<rect x=\"${minOf(left, right)}\" y=\"${minOf(top, bottom)}\" width=\"${kotlin.math.abs(right - left)}\" height=\"${kotlin.math.abs(bottom - top)}\" ${paint(paint)}/>\n")
        }
        override fun drawPath(path: ChartPath, paint: ChartPaint) { sb.append("<path d=\"${d(path)}\" ${paint(paint)}/>\n") }
        override fun drawText(text: String, x: Float, y: Float, paint: ChartPaint) {
            val anchor = when (paint.textAlign) { TextAlign.LEFT -> "start"; TextAlign.CENTER -> "middle"; TextAlign.RIGHT -> "end" }
            val esc = text.replace("&", "&amp;").replace("<", "&lt;")
            sb.append("<text x=\"$x\" y=\"$y\" font-family=\"Roboto, Arial, sans-serif\" font-size=\"${paint.textSize}\" text-anchor=\"$anchor\" fill=\"${col(paint.color)}\"${if (paint.bold) " font-weight=\"bold\"" else ""}>$esc</text>\n")
        }
        override fun measureText(text: String, paint: ChartPaint): Float = text.length * paint.textSize * 0.55f
        override fun save(): Int = depth
        override fun clipPath(path: ChartPath) {
            clipId++
            sb.append("<clipPath id=\"c$clipId\"><path d=\"${d(path)}\"/></clipPath>\n<g clip-path=\"url(#c$clipId)\">\n"); depth++
        }
        override fun restoreToCount(saveCount: Int) { while (depth > saveCount) { sb.append("</g>\n"); depth-- } }
        override fun translate(dx: Float, dy: Float) { sb.append("<g transform=\"translate($dx $dy)\">\n"); depth++ }
        fun svg() = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"$w\" height=\"$h\" viewBox=\"0 0 $w $h\">\n$sb</svg>\n"
    }

    @Test
    fun dump() {
        val out = File(System.getenv("RET_OUT") ?: return).apply { mkdirs() }
        val filter = System.getenv("RET_FILTER") ?: ""
        val parma = Ballistics.Atmosphere(altitudeFt = 2231.0, temperatureF = 70.0, humidityPct = 25.0)
        val calm = Ballistics.calculateMpbr(
            muzzleVelocity = 2750.0, ballisticCoeff = 0.398, sightHeightIn = 2.6,
            vitalZoneDiameterIn = 6.0, bulletWeightGr = 147.0, atmosphere = parma, tableMaxYards = 500
        )
        for (r in Ballistics.RETICLE_PRESETS) {
            if (filter.split("|").none { r.name.contains(it) }) continue
            var cv: SvgCanvas? = null
            renderReticle({ w, h -> SvgCanvas(w, h).also { cv = it } }, calm, r)
            File(out, r.name.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_') + ".svg").writeText(cv!!.svg())
        }
    }
}
