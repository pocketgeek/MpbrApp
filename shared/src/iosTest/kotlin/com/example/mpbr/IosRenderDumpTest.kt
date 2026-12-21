package com.example.mpbr

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.create
import platform.Foundation.writeToFile
import kotlin.test.Test

/**
 * iOS counterpart of the Android RenderDumpTest: renders the same reticle and DOPE
 * chart cases through SkiaChartCanvas into /tmp/mpbr-render-ios/ on the Mac running
 * the simulator, for side-by-side comparison with the Android PNGs.
 * Run on the Mac: ./gradlew :shared:iosSimulatorArm64Test
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosRenderDumpTest {

    private val outDir = "/tmp/mpbr-render-ios"
    private val parma = Ballistics.Atmosphere(altitudeFt = 2231.0, temperatureF = 70.0, humidityPct = 25.0)

    private fun m80(windMph: Double = 0.0, headwindMph: Double = 0.0, maxYd: Int = 500) =
        Ballistics.calculateMpbr(
            muzzleVelocity = 2750.0, ballisticCoeff = 0.398, sightHeightIn = 2.6,
            vitalZoneDiameterIn = 6.0, bulletWeightGr = 147.0,
            atmosphere = parma, windSpeedMph = windMph, headwindMph = headwindMph,
            tableMaxYards = maxYd
        )

    private fun save(name: String, png: ByteArray) {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        png.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = png.size.toULong())
                .writeToFile("$outDir/$safe.png", atomically = true)
        }
    }

    @Test
    fun dumpAll() {
        NSFileManager.defaultManager.removeItemAtPath(outDir, null)
        NSFileManager.defaultManager.createDirectoryAtPath(outDir, true, null, null)
        val calm  = m80()
        val windy = m80(windMph = 10.0, maxYd = 800)
        val date  = "2026-11-22"

        Ballistics.RETICLE_PRESETS.forEachIndexed { i, r ->
            val tag = "reticle_${i.toString().padStart(2, '0')}_${r.name}"
            save("${tag}_calm", renderToPng { renderReticle(it, calm, r) })
            save("${tag}_windy", renderToPng { renderReticle(it, windy, r) })
            if (r.sfpMagnification > 0.0) save("${tag}_mag60", renderToPng { renderReticle(it, windy, r, magFactor = 0.6) })
        }
        val deadHold = Ballistics.reticlePreset("Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 4-12x44)")!!
        val milRet   = Ballistics.RETICLE_PRESETS.first { it.unit == Ballistics.ReticleUnit.MIL }
        val row300   = calm.trajectoryTable.first { it.rangeYards == 300 }
        save("reticle_target_row", renderToPng { renderReticle(it, calm, deadHold, targetOnlyRow = row300) })

        save("dope_plain", renderToPng { renderDopeChart(it, date, calm, "M80 147gr FMJ", 2231.0, 70.0, 25.0, 0.0, 6.0,
            showEnergy = true, showDrift = false) })
        save("dope_reticle_wind_notes", renderToPng { renderDopeChart(it, date, m80(10.0, 5.0), "M80 147gr FMJ", 2231.0, 70.0, 25.0, 10.0, 6.0,
            showEnergy = true, showDrift = true, reticle = deadHold, cardTitle = "Test Card",
            notes = "Zero 100 yd\nTurret: 2 clicks up", magFactor = 0.75, headwindMph = 5.0) })
        save("dope_metric_mil", renderToPng { renderDopeChart(it, date, m80(-8.0, -3.0), "M80 147gr FMJ", 2231.0, 70.0, 25.0, -8.0, 6.0,
            showEnergy = true, showDrift = true, reticle = milRet, metricMode = true, headwindMph = -3.0) })
        save("dope_no_energy", renderToPng { renderDopeChart(it, date, calm, "Custom", 0.0, 59.0, 0.0, 0.0, 8.0,
            showEnergy = false, showDrift = false, cardTitle = "") })
        // Worst case for text fitting: every table column, a long reticle name, long header lines and notes.
        val longRet = Ballistics.RETICLE_PRESETS.maxBy { it.name.length }
        save("dope_overflow_metric", renderToPng { renderDopeChart(it, date, m80(-12.0, -15.0, 1000), "400 Legend 300gr Super Suppressed (subsonic)", 12345.0, -20.0, 100.0, -12.0, 10.0,
            showEnergy = true, showDrift = true, reticle = longRet, cardTitle = "Elk Camp 2026 Long-Range DOPE Card for the Bergara",
            notes = "Zeroed 2026-11-30 at 100 yd off a bench with a bipod and rear bag, 5-shot group 0.9 MOA\nTurret: 2 clicks up", metricMode = true, headwindMph = -15.0, magFactor = 0.5)}) 
        save("dope_overflow_all_cols", renderToPng { renderDopeChart(it, date, m80(12.0, 15.0, 1000), "400 Legend 300gr Super Suppressed (subsonic)", 12345.0, 100.0, 100.0, 12.0, 10.0,
            showEnergy = true, showDrift = true) })
        // AR-BDC3 zoomed out to the manual's framing (ranging ladder and edge posts in view),
        // for comparing against Vortex manual M-00281-0 p.2.
        val arBdc3 = Ballistics.RETICLE_PRESETS.first { it.style == Ballistics.ReticleStyle.AR_BDC3 }
        save("reticle_ar_bdc3_full_view", renderToPng { renderReticle(it, calm, arBdc3.copy(vertExtent = 42.0)) })
        // EBR-7C on a DOPE chart: the finest-detail reticle (0.1 MRAD ticks, 0.2 MRAD wind dots)
        // at the chart's heavier line scale, for comparing against Vortex manual M-00286-0.
        val ebr7c = Ballistics.RETICLE_PRESETS.first { it.style == Ballistics.ReticleStyle.VORTEX_EBR7C_MRAD_TREE }
        save("dope_ebr7c_mrad_wind", renderToPng { renderDopeChart(it, date, m80(10.0, 0.0, 1000), "M80 147gr FMJ", 2231.0, 70.0, 25.0, 10.0, 6.0,
            showEnergy = true, showDrift = true, reticle = ebr7c) })
        // SFP holdovers-by-magnification page, for every SFP reticle (calm and windy).
        Ballistics.RETICLE_PRESETS.filter { it.sfpMagnification > 0.0 }.forEachIndexed { i, r ->
            save("sfp_mags_${i}_calm", renderToPng { renderSfpMagnificationPage(it, date, calm, r, "M80 147gr FMJ") })
            save("sfp_mags_${i}_windy", renderToPng { renderSfpMagnificationPage(it, date, windy, r, "M80 147gr FMJ, 10 mph crosswind") })
        }
    }
}
