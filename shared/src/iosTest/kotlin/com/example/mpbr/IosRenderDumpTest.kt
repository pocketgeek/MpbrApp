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
        val deadHold = Ballistics.RETICLE_PRESETS.first { it.style == Ballistics.ReticleStyle.BDC }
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
    }
}
