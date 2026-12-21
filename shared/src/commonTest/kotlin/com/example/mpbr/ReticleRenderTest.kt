package com.example.mpbr

import kotlin.test.Test

/**
 * Draws every reticle preset through all three renderers on a canvas that only counts calls.
 * It checks that nothing throws and that something is drawn inside the scope circle — the
 * pixels themselves are compared on a device (RenderDumpTest / IosRenderDumpTest).
 *
 * The canvas measures text the way real ones do: not exactly in proportion to the text
 * size. A label that is scaled to fit can therefore still come out a few pixels too wide,
 * which once made the SFP magnification page throw for long reticle names.
 */
class ReticleRenderTest {

    private class CountingCanvas : ChartCanvas {
        var shapes = 0
        var clipDepth = 0
        var shapesInClip = 0
        private var saves = 0
        private val clipAt = mutableListOf<Int>()

        private fun shape() { shapes++; if (clipDepth > 0) shapesInClip++ }
        override fun drawColor(color: Int) {}
        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: ChartPaint) = shape()
        override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: ChartPaint) = shape()
        override fun drawArc(oval: ChartRect, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: ChartPaint) = shape()
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: ChartPaint) = shape()
        override fun drawPath(path: ChartPath, paint: ChartPaint) = shape()
        override fun drawText(text: String, x: Float, y: Float, paint: ChartPaint) {}
        // Hinted text: a per-glyph advance rounded to whole pixels, plus side bearings.
        override fun measureText(text: String, paint: ChartPaint): Float =
            text.length * mathRound(paint.textSize * 0.56f).toFloat() + 4f
        override fun save(): Int = saves++
        override fun clipPath(path: ChartPath) { clipDepth++; clipAt += saves }
        override fun restoreToCount(saveCount: Int) {
            saves = saveCount
            while (clipAt.isNotEmpty() && clipAt.last() > saveCount) { clipAt.removeAt(clipAt.size - 1); clipDepth-- }
        }
        override fun translate(dx: Float, dy: Float) {}
    }

    private val parma = Ballistics.Atmosphere(altitudeFt = 2231.0, temperatureF = 70.0, humidityPct = 25.0)

    private fun m80(windMph: Double = 0.0, maxYd: Int = 500) = Ballistics.calculateMpbr(
        muzzleVelocity = 2750.0, ballisticCoeff = 0.398, sightHeightIn = 2.6,
        vitalZoneDiameterIn = 6.0, bulletWeightGr = 147.0,
        atmosphere = parma, windSpeedMph = windMph, tableMaxYards = maxYd
    )

    @Test
    fun everyReticlePresetRendersOnTheCardTheChartAndTheSfpPage() {
        val calm = m80()
        val windy = m80(windMph = 10.0, maxYd = 800)
        for (r in Ballistics.RETICLE_PRESETS) {
            for (result in listOf(calm, windy)) {
                val card = CountingCanvas()
                renderReticle({ _, _ -> card }, result, r)
                assertTrue("${r.name}: the reticle draws nothing inside the scope circle", card.shapesInClip > 0)

                renderDopeChart({ _, _ -> CountingCanvas() }, "2026-01-01", result, "M80 147gr FMJ",
                    2231.0, 70.0, 25.0, 10.0, 6.0, showEnergy = true, showDrift = true, reticle = r)

                if (r.sfpMagnification > 0.0) {
                    renderReticle({ _, _ -> CountingCanvas() }, result, r, magFactor = 0.6)
                    renderSfpMagnificationPage({ _, _ -> CountingCanvas() }, "2026-01-01", result, r, "M80 147gr FMJ")
                }
            }
        }
    }
}
