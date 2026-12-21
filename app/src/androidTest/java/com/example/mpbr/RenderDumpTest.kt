package com.example.mpbr

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Renders every reticle illustration and a set of DOPE chart variants to lossless
 * PNGs under the app's external files dir (`.../files/render/`), for pixel-diffing
 * drawing-code refactors (and, later, comparing against the iOS renderer).
 *
 * Run:  ./gradlew :app:connectedDebugAndroidTest
 * Pull: adb pull /sdcard/Android/data/us.pgnet.mpbr/files/render
 *
 * Asserts nothing about the pixels itself; it only fails if rendering throws.
 */
@RunWith(AndroidJUnit4::class)
class RenderDumpTest {

    private val parma = Ballistics.Atmosphere(altitudeFt = 2231.0, temperatureF = 70.0, humidityPct = 25.0)

    private fun m80(windMph: Double = 0.0, headwindMph: Double = 0.0, maxYd: Int = 500) =
        Ballistics.calculateMpbr(
            muzzleVelocity = 2750.0, ballisticCoeff = 0.398, sightHeightIn = 2.6,
            vitalZoneDiameterIn = 6.0, bulletWeightGr = 147.0,
            atmosphere = parma, windSpeedMph = windMph, headwindMph = headwindMph,
            tableMaxYards = maxYd
        )

    private val outDir: File by lazy {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        File(ctx.getExternalFilesDir(null), "render").apply { deleteRecursively(); mkdirs() }
    }

    private fun save(name: String, bmp: Bitmap) {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        File(outDir, "$safe.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Same entry points the shared UI uses (renderImage → AndroidChartCanvas), with the
    // pre-port wrapper signatures so the cases below read as they always have.
    private fun buildReticleBitmap(
        result: Ballistics.MpbrResult, reticle: Ballistics.ReticlePreset,
        targetOnlyRow: Ballistics.TrajectoryRow? = null, magFactor: Double = 1.0
    ): Bitmap = renderImage { renderReticle(it, result, reticle, targetOnlyRow, magFactor) }.asAndroidBitmap()

    private fun buildDopeChartBitmap(
        result: Ballistics.MpbrResult, ammoLabel: String, altFt: Double, tempF: Double, rhPct: Double,
        windMph: Double, vitalZoneIn: Double, showEnergy: Boolean, showDrift: Boolean,
        reticle: Ballistics.ReticlePreset? = null, cardTitle: String = "MPBR DOPE CARD",
        metricMode: Boolean = false, notes: String = "", magFactor: Double = 1.0, headwindMph: Double = 0.0
    ): Bitmap = renderImage {
        renderDopeChart(it, nowLocal().isoDate(), result, ammoLabel, altFt, tempF, rhPct, windMph, vitalZoneIn,
            showEnergy, showDrift, reticle, cardTitle, metricMode, notes, magFactor, headwindMph)
    }.asAndroidBitmap()

    @Test
    fun dumpAll() {
        val calm  = m80()
        val windy = m80(windMph = 10.0, maxYd = 800)

        Ballistics.RETICLE_PRESETS.forEachIndexed { i, r ->
            val tag = "reticle_%02d_%s".format(java.util.Locale.US, i, r.name)
            save("${tag}_calm", buildReticleBitmap(calm, r))
            save("${tag}_windy", buildReticleBitmap(windy, r))
            if (r.sfpMagnification > 0.0) save("${tag}_mag60", buildReticleBitmap(windy, r, magFactor = 0.6))
        }
        val deadHold = Ballistics.reticlePreset("Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 4-12x44)")!!
        val milRet   = Ballistics.RETICLE_PRESETS.first { it.unit == Ballistics.ReticleUnit.MIL }
        val row300   = calm.trajectoryTable.first { it.rangeYards == 300 }
        save("reticle_target_row", buildReticleBitmap(calm, deadHold, targetOnlyRow = row300))

        save("dope_plain", buildDopeChartBitmap(calm, "M80 147gr FMJ", 2231.0, 70.0, 25.0, 0.0, 6.0,
            showEnergy = true, showDrift = false))
        save("dope_reticle_wind_notes", buildDopeChartBitmap(m80(10.0, 5.0), "M80 147gr FMJ", 2231.0, 70.0, 25.0, 10.0, 6.0,
            showEnergy = true, showDrift = true, reticle = deadHold, cardTitle = "Test Card",
            notes = "Zero 100 yd\nTurret: 2 clicks up", magFactor = 0.75, headwindMph = 5.0))
        save("dope_metric_mil", buildDopeChartBitmap(m80(-8.0, -3.0), "M80 147gr FMJ", 2231.0, 70.0, 25.0, -8.0, 6.0,
            showEnergy = true, showDrift = true, reticle = milRet, metricMode = true, headwindMph = -3.0))
        save("dope_no_energy", buildDopeChartBitmap(calm, "Custom", 0.0, 59.0, 0.0, 0.0, 8.0,
            showEnergy = false, showDrift = false, cardTitle = ""))
        // Worst case for text fitting: every table column, a long reticle name, long header lines and notes.
        val longRet = Ballistics.RETICLE_PRESETS.maxBy { it.name.length }
        save("dope_overflow_metric", buildDopeChartBitmap(m80(-12.0, -15.0, 1000), "400 Legend 300gr Super Suppressed (subsonic)", 12345.0, -20.0, 100.0, -12.0, 10.0,
            showEnergy = true, showDrift = true, reticle = longRet, cardTitle = "Elk Camp 2026 Long-Range DOPE Card for the Bergara",
            notes = "Zeroed 2026-11-30 at 100 yd off a bench with a bipod and rear bag, 5-shot group 0.9 MOA\nTurret: 2 clicks up", metricMode = true, headwindMph = -15.0, magFactor = 0.5))
        save("dope_overflow_all_cols", buildDopeChartBitmap(m80(12.0, 15.0, 1000), "400 Legend 300gr Super Suppressed (subsonic)", 12345.0, 100.0, 100.0, 12.0, 10.0,
            showEnergy = true, showDrift = true))
        // AR-BDC3 zoomed out to the manual's framing (ranging ladder and edge posts in view),
        // for comparing against Vortex manual M-00281-0 p.2.
        val arBdc3 = Ballistics.RETICLE_PRESETS.first { it.style == Ballistics.ReticleStyle.AR_BDC3 }
        save("reticle_ar_bdc3_full_view", buildReticleBitmap(calm, arBdc3.copy(vertExtent = 42.0)))
        // EBR-7C on a DOPE chart: the finest-detail reticle (0.1 MRAD ticks, 0.2 MRAD wind dots)
        // at the chart's heavier line scale, for comparing against Vortex manual M-00286-0.
        val ebr7c = Ballistics.RETICLE_PRESETS.first { it.style == Ballistics.ReticleStyle.VORTEX_EBR7C_MRAD_TREE }
        save("dope_ebr7c_mrad_wind", buildDopeChartBitmap(m80(10.0, 0.0, 1000), "M80 147gr FMJ", 2231.0, 70.0, 25.0, 10.0, 6.0,
            showEnergy = true, showDrift = true, reticle = ebr7c))
        // SFP holdovers-by-magnification page, for every SFP reticle (calm and windy).
        Ballistics.RETICLE_PRESETS.filter { it.sfpMagnification > 0.0 }.forEachIndexed { i, r ->
            save("sfp_mags_${i}_calm", renderImage { renderSfpMagnificationPage(it, nowLocal().isoDate(), calm, r, "M80 147gr FMJ") }.asAndroidBitmap())
            save("sfp_mags_${i}_windy", renderImage { renderSfpMagnificationPage(it, nowLocal().isoDate(), windy, r, "M80 147gr FMJ, 10 mph crosswind") }.asAndroidBitmap())
        }
    }
}
