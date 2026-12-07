package com.example.mpbr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Sessions saved by the Android app before the multiplatform move were written with
 * org.json (which escapes '/' as "\/" and omits null keys); older versions also lack
 * the later keys. All of them must still load, with the documented fallbacks.
 */
class SessionsJsonTest {

    private val full = SessionData(
        name = "M80 147gr FMJ — 11/18", muzzleVel = "2750", bc = "0.398", bulletWeight = "147",
        sightHeight = "2.60", vitalZone = "6.0", dragModel = "G1", presetName = "M80 147gr FMJ",
        altitude = "2231", temperature = "70", humidity = "25", windSpeed = "10", headwind = "-3",
        tableStart = "0", tableEnd = "800", tableStep = "50", dopeTitle = "MPBR DOPE CARD",
        dopeNotes = "Zero 100 yd\nTurret: 2 \"clicks\" up", reticleName = "Vortex Dead-Hold BDC (MOA, SFP)",
        currentMag = "6", targetDistEnabled = true, targetDistYards = "350", targetOnlyCallout = true
    )

    @Test
    fun readsOrgJsonOutputWrittenByEarlierVersions() {
        // Byte-for-byte what org.json's JSONArray.toString() produced for `full`.
        val legacy = """[{"name":"M80 147gr FMJ — 11\/18","muzzleVel":"2750","bc":"0.398","bulletWeight":"147",""" +
            """"sightHeight":"2.60","vitalZone":"6.0","dragModel":"G1","presetName":"M80 147gr FMJ",""" +
            """"altitude":"2231","temperature":"70","humidity":"25","windSpeed":"10","headwind":"-3",""" +
            """"tableStart":"0","tableEnd":"800","tableStep":"50","dopeTitle":"MPBR DOPE CARD",""" +
            """"dopeNotes":"Zero 100 yd\nTurret: 2 \"clicks\" up","reticleName":"Vortex Dead-Hold BDC (MOA, SFP)",""" +
            """"currentMag":"6","targetDistEnabled":true,"targetDistYards":"350","targetOnlyCallout":true}]"""
        assertEquals(listOf(full), sessionsFromJson(legacy))
    }

    @Test
    fun oldSessionsWithoutLaterKeysGetFallbacks() {
        val v1 = """[{"name":"Old","muzzleVel":"3000","bc":"0.5","bulletWeight":"0","sightHeight":"1.5",""" +
            """"vitalZone":"8.0","dragModel":"G7","altitude":"0","temperature":"59","humidity":"0",""" +
            """"windSpeed":"0","tableStart":"0","tableEnd":"500","tableStep":"50","dopeTitle":"T"}]"""
        val s = sessionsFromJson(v1).single()
        assertEquals(null, s.presetName)
        assertEquals(null, s.reticleName)
        assertEquals("0", s.headwind)
        assertEquals("", s.dopeNotes)
        assertEquals("", s.currentMag)
        assertEquals("", s.customName)
        assertEquals(false, s.targetDistEnabled)
        assertEquals("100", s.targetDistYards)
        assertEquals(false, s.targetOnlyCallout)
    }

    @Test
    fun roundTripsAndOmitsNullNames() {
        val custom = full.copy(name = "Custom — 11/22", presetName = null, reticleName = null, customName = "Hand load 168 SMK")
        val json = sessionsToJson(listOf(full, custom))
        assertEquals(listOf(full, custom), sessionsFromJson(json))
        val first = json.substring(0, json.indexOf("Custom"))
        assertEquals(false, "customName" in first, json)   // empty name omitted, like older saves
        val second = json.substring(json.indexOf("Custom"))
        assertEquals(false, "presetName" in second, json)
        assertEquals(false, "reticleName" in second, json)
    }

    @Test
    fun missingRequiredFieldFails() {
        assertFailsWith<IllegalArgumentException> { sessionsFromJson("""[{"name":"x"}]""") }
    }

    @Test
    fun storeSaveOverwritesByNameRenameAndDelete() {
        val platform = object : MpbrPlatform {
            var stored: String? = null
            override fun readSessionsJson() = stored
            override fun writeSessionsJson(json: String) { stored = json }
            override fun saveChart(charts: List<androidx.compose.ui.graphics.ImageBitmap>, ammoLabel: String, onResult: (String) -> Unit) = Unit
            override fun shareChart(charts: List<androidx.compose.ui.graphics.ImageBitmap>, ammoLabel: String, onResult: (String) -> Unit) = Unit
            override fun printChart(charts: List<androidx.compose.ui.graphics.ImageBitmap>, jobName: String) = Unit
            override fun playGunshot() = Unit
            override fun showMessage(text: String) = true
        }
        val store = SessionStore(platform)
        assertEquals(emptyList(), store.load())
        store.save(full)
        store.save(full.copy(name = "B"))
        store.save(full.copy(muzzleVel = "2800"))          // same name → overwrite in place
        assertEquals(listOf("2800", "2750"), store.load().map { it.muzzleVel })
        store.rename("B", "C")
        assertEquals(listOf(full.name, "C"), store.load().map { it.name })
        store.delete(full.name)
        assertEquals(listOf("C"), store.load().map { it.name })
    }

    @Test
    fun namesAndFileNames() {
        val t = LocalStamp(2026, 3, 7, 9, 5, 2)
        assertEquals("M80 — 03/07", buildSessionName("M80", t))
        assertEquals("Custom — 03/07", buildSessionName(null, t))
        assertEquals("2026-03-07", t.isoDate())
        assertEquals("DOPE_M80_147gr_FMJ_20260307_090502.jpg", dopeChartFileName("M80 147gr FMJ", t))
        assertEquals("DOPE_M80_147gr_FMJ_20260307_090502_p2.jpg", dopeChartFileName("M80 147gr FMJ", t, page = 2))
    }
}
