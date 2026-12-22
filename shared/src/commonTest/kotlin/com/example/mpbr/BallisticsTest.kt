package com.example.mpbr

import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * Multiplatform unit tests for the pure-Kotlin ballistics core (commonTest, so
 * they run on every target). Run on Linux with: ./gradlew :shared:testAndroidHostTest
 * On a Mac, also: ./gradlew :shared:iosSimulatorArm64Test
 *
 * The M80 reference numbers pin the app's documented default behaviour (see the
 * README "Default sanity check" section, which is kept in sync with these).
 */
class BallisticsTest {

    private val parma = Ballistics.Atmosphere(
        altitudeFt = 2231.0, temperatureF = 70.0, humidityPct = 25.0
    )

    private fun m80(atm: Ballistics.Atmosphere = parma) = Ballistics.calculateMpbr(
        muzzleVelocity      = 2750.0,
        ballisticCoeff      = 0.398,
        sightHeightIn       = 2.6,
        vitalZoneDiameterIn = 6.0,
        bulletWeightGr      = 147.0,
        dragModel           = Ballistics.DragModel.G1,
        atmosphere          = atm
    )

    // ---- Documented default-scenario sanity numbers ------------------------

    @Test
    fun m80DefaultScenarioMatchesDocumentedNumbers() {
        val r = m80()
        assertEquals("near zero",     40.0,  r.nearZeroYards,         2.0)
        assertEquals("far zero",      245.0, r.farZeroYards,          3.0)
        assertEquals("MPBR",          284.0, r.mpbrYards,             3.0)
        assertEquals("max ordinate",  3.0,   r.maxOrdinateInches,     0.1)
        assertEquals("ordinate range", 145.0, r.maxOrdinateRangeYards, 5.0)
        assertEquals("bore angle",    7.1,   r.boreAngleMoa,          0.3)
    }

    @Test
    fun m80MaxOrdinateEqualsHalfVitalZone() {
        // The bore-angle bisection's whole job: peak height == vitalZone / 2.
        val r = m80()
        assertEquals(3.0, r.maxOrdinateInches, 0.05)
    }

    @Test
    fun m80MuzzleEnergyMatchesClosedForm() {
        // KE = ½mv²: 147 gr @ 2750 fps ≈ 2468 ft·lb.
        val r = m80()
        assertEquals(2468.0, r.energyAtMuzzleFtLb, 5.0)
    }

    @Test
    fun zeroBulletWeightYieldsZeroEnergy() {
        val r = Ballistics.calculateMpbr(2750.0, 0.398, 2.6, 6.0, bulletWeightGr = 0.0)
        assertEquals(0.0, r.energyAtMuzzleFtLb, 1e-9)
        assertEquals(0.0, r.energyAtNearZeroFtLb, 1e-9)
        assertTrue(r.trajectoryTable.all { it.energyFtLb == 0.0 })
    }

    // ---- Atmosphere --------------------------------------------------------

    @Test
    fun standardAtmosphereIsUnityDensityAndStandardSpeedOfSound() {
        assertEquals(1.0, Ballistics.Atmosphere.STANDARD.densityRatio(), 1e-9)
        assertEquals(1116.45, Ballistics.Atmosphere.STANDARD.speedOfSound(), 1e-6)
    }

    @Test
    fun altitudeReducesDensity() {
        val sea = Ballistics.Atmosphere(0.0, 59.0, 0.0).densityRatio()
        val mile = Ballistics.Atmosphere(5280.0, 59.0, 0.0).densityRatio()
        assertTrue("density should fall with altitude", mile < sea)
        // Temperature is held at the user-entered value (not lapsed with
        // altitude), so this is the pure ICAO pressure ratio: ~0.823 at 1 mile.
        assertEquals(0.823, mile, 0.005)
    }

    @Test
    fun humidityReducesDensitySlightly() {
        val dry   = Ballistics.Atmosphere(0.0, 95.0, 0.0).densityRatio()
        val humid = Ballistics.Atmosphere(0.0, 95.0, 100.0).densityRatio()
        assertTrue("humid air is less dense", humid < dry)
        assertTrue("but only slightly", humid > dry * 0.97)
    }

    @Test
    fun temperatureRaisesSpeedOfSound() {
        val cold = Ballistics.Atmosphere(0.0, 0.0, 0.0).speedOfSound()
        val hot  = Ballistics.Atmosphere(0.0, 100.0, 0.0).speedOfSound()
        assertTrue(hot > cold)
    }

    // ---- Drag table interpolation ------------------------------------------

    @Test
    fun dragTableExactNodesAndClamping() {
        // Node values straight from the embedded G1/G7 tables.
        assertEquals(0.2629, Ballistics.cd(Ballistics.DragModel.G1, 0.0), 1e-9)
        assertEquals(0.5934, Ballistics.cd(Ballistics.DragModel.G1, 2.0), 1e-9)
        assertEquals(0.4988, Ballistics.cd(Ballistics.DragModel.G1, 5.0), 1e-9)
        assertEquals(0.1198, Ballistics.cd(Ballistics.DragModel.G7, 0.0), 1e-9)
        assertEquals(0.2980, Ballistics.cd(Ballistics.DragModel.G7, 2.0), 1e-9)
        assertEquals(0.1618, Ballistics.cd(Ballistics.DragModel.G7, 5.0), 1e-9)
        // Beyond-table Mach clamps to the last entry.
        assertEquals(0.4988, Ballistics.cd(Ballistics.DragModel.G1, 9.0), 1e-9)
    }

    @Test
    fun dragTableLinearMidpoint() {
        // G1 between M0.60 (0.2034) and M0.70 (0.2165): midpoint at M0.65.
        assertEquals(0.20995, Ballistics.cd(Ballistics.DragModel.G1, 0.65), 1e-9)
    }

    @Test
    fun transonicDragRiseIsPresent() {
        val subsonic   = Ballistics.cd(Ballistics.DragModel.G1, 0.8)
        val transonic  = Ballistics.cd(Ballistics.DragModel.G1, 1.1)
        assertTrue("drag must spike through the sound barrier", transonic > subsonic * 1.5)
    }

    // ---- Drag tables vs. published factory ballistics ----------------------
    //
    // Node pins above only prove the table equals itself. These check the whole
    // engine against manufacturers' own downrange velocities — the one external
    // truth a wrong-but-plausible drag table can't satisfy (the app's original
    // tables passed every other test while reading 300–500 fps high at 500 yd).
    // Hornady quotes BCs at ICAO standard, i.e. Atmosphere.STANDARD.

    /** Velocities at 100–500 yd in the standard atmosphere. */
    private fun velocities(mv: Double, bc: Double, model: Ballistics.DragModel) =
        Ballistics.calculateMpbr(mv, bc, 1.5, 6.0, dragModel = model, tableStepYards = 100)
            .trajectoryTable.map { it.velocityFps }

    private fun assertVelocities(label: String, expected: List<Double>, actual: List<Double>) {
        assertEquals("$label: row count", expected.size, actual.size)
        expected.forEachIndexed { i, e ->
            assertEquals("$label @ ${(i + 1) * 100} yd", e, actual[i], 10.0)
        }
    }

    @Test
    fun g1TableReproducesFactoryVelocityTables() {
        // Hornady BLACK #82271, 338 ARC 175gr HP Match, G1 .385 — Mach 1.9 down to 1.1.
        assertVelocities("338 ARC 175gr HP Match",
            listOf(1878.0, 1694.0, 1525.0, 1373.0, 1242.0),
            velocities(2075.0, 0.385, Ballistics.DragModel.G1))
        // Hornady Subsonic #82272, 338 ARC 307gr Sub-X, G1 .375 — subsonic branch.
        assertVelocities("338 ARC 307gr Sub-X",
            listOf(990.0, 942.0, 901.0, 866.0, 833.0),
            velocities(1050.0, 0.375, Ballistics.DragModel.G1))
        // Hornady Match #80966, 308 Win 168gr ELD Match, G1 .523 — Mach 2.4 down to 1.7.
        assertVelocities("308 Win 168gr ELD Match (G1)",
            listOf(2530.0, 2366.0, 2209.0, 2057.0, 1912.0),
            velocities(2700.0, 0.523, Ballistics.DragModel.G1))
    }

    @Test
    fun g7TableReproducesFactoryVelocityTable() {
        // Same Hornady #80966 load through the G7 table with its G7 BC (.263):
        // both models must land on the one published trajectory.
        assertVelocities("308 Win 168gr ELD Match (G7)",
            listOf(2530.0, 2366.0, 2209.0, 2057.0, 1912.0),
            velocities(2700.0, 0.263, Ballistics.DragModel.G7))
    }

    // ---- Trajectory table & angular conversions ----------------------------

    /** Synthetic straight-line trajectory: height falls 1" per yard from 0. */
    private fun syntheticTraj(maxYd: Int) = (0..maxYd).map { yd ->
        Ballistics.TrajectoryPoint(
            rangeYards = yd.toDouble(), heightInches = -yd.toDouble(),
            lateralInches = yd * 0.5, velocityFps = 2000.0 - yd, timeSeconds = yd * 0.001
        )
    }

    @Test
    fun trajectoryTableSamplesExactSteps() {
        val rows = Ballistics.trajectoryTable(syntheticTraj(500), 0.0, stepYards = 100, maxYards = 500)
        assertEquals(listOf(100, 200, 300, 400, 500), rows.map { it.rangeYards })
        assertEquals(100.0, rows[0].dropInches, 1e-9)
        assertEquals(1900.0, rows[0].velocityFps, 1e-9)
    }

    @Test
    fun trajectoryTableRespectsMinYards() {
        val rows = Ballistics.trajectoryTable(syntheticTraj(500), 0.0, 100, 500, minYards = 250)
        assertEquals(listOf(300, 400, 500), rows.map { it.rangeYards })
    }

    @Test
    fun moaAndMilConversionConstants() {
        // A 1.0472" drop at 100 yd is exactly 1 MOA; 3.6" at 100 yd is 1 mil.
        val traj = listOf(
            Ballistics.TrajectoryPoint(0.0, 0.0, 0.0, 2000.0, 0.0),
            Ballistics.TrajectoryPoint(100.0, -1.0472, 3.6, 1900.0, 0.15),
            Ballistics.TrajectoryPoint(101.0, -1.0472, 3.6, 1899.0, 0.152)
        )
        val row = Ballistics.trajectoryTable(traj, 0.0, stepYards = 100, maxYards = 100).single()
        assertEquals(1.0, row.holdoverMoa, 1e-6)
        assertEquals(1.0, row.driftMil, 1e-6)
    }

    @Test
    fun trajectoryAtInterpolatesAndBoundsChecks() {
        val traj = syntheticTraj(300)
        val row = Ballistics.trajectoryAt(traj, 150, 100.0)
        assertNotNull(row)
        assertEquals(150.0, row!!.dropInches, 1e-9)
        assertNull(Ballistics.trajectoryAt(traj, 5000))
        assertNull(Ballistics.trajectoryAt(emptyList(), 100))
        assertNull(Ballistics.trajectoryAt(traj, 0))
    }

    // ---- Wind ---------------------------------------------------------------

    @Test
    fun crosswindProducesDownwindDrift() {
        val calm  = m80()
        val windy = Ballistics.calculateMpbr(
            2750.0, 0.398, 2.6, 6.0, 147.0,
            Ballistics.DragModel.G1, parma, windSpeedMph = 10.0
        )
        val calmDrift  = calm.trajectoryTable.last().driftInches
        val windyDrift = windy.trajectoryTable.last().driftInches
        assertEquals("no wind, no drift", 0.0, calmDrift, 0.05)
        assertTrue("10 mph must drift downwind at 500 yd", windyDrift > 5.0)
        // Wind shouldn't meaningfully move the zeros.
        assertEquals(calm.farZeroYards, windy.farZeroYards, 1.0)
    }

    @Test
    fun headwindIncreasesDropAndTailwindReducesIt() {
        val calm = m80()
        val head = Ballistics.calculateMpbr(
            2750.0, 0.398, 2.6, 6.0, 147.0,
            Ballistics.DragModel.G1, parma, headwindMph = 20.0
        )
        val tail = Ballistics.calculateMpbr(
            2750.0, 0.398, 2.6, 6.0, 147.0,
            Ballistics.DragModel.G1, parma, headwindMph = -20.0
        )
        // A headwind raises airspeed → more drag → the bullet falls out of the
        // vital zone sooner; a tailwind does the opposite. The effect at 20 mph
        // is small but must be strictly ordered.
        assertTrue("headwind must shorten MPBR", head.mpbrYards < calm.mpbrYards)
        assertTrue("tailwind must extend MPBR",  tail.mpbrYards > calm.mpbrYards)
        assertTrue("headwind must shorten far zero", head.farZeroYards < calm.farZeroYards)
        // More drag also means less retained velocity at the far zero.
        assertTrue("headwind must cost velocity", head.velocityAtFarZeroFps < calm.velocityAtFarZeroFps)
        // Pure headwind produces no lateral drift.
        assertEquals("headwind alone must not drift", 0.0,
            head.trajectoryTable.last().driftInches, 0.05)
    }

    @Test
    fun zeroHeadwindDefaultMatchesExplicitZero() {
        val implicit = m80()
        val explicit = Ballistics.calculateMpbr(
            2750.0, 0.398, 2.6, 6.0, 147.0,
            Ballistics.DragModel.G1, parma, headwindMph = 0.0
        )
        assertEquals(implicit.mpbrYards,    explicit.mpbrYards,    1e-9)
        assertEquals(implicit.farZeroYards, explicit.farZeroYards, 1e-9)
        assertEquals(implicit.boreAngleMoa, explicit.boreAngleMoa, 1e-9)
    }

    // ---- Input validation ---------------------------------------------------

    @Test
    fun rejectsMuzzleVelocityBelowFloor() {
        assertFailsWith<IllegalArgumentException> {
            Ballistics.calculateMpbr(399.0, 0.398, 2.6, 6.0)
        }
    }

    @Test
    fun rejectsNonPositiveBc() {
        assertFailsWith<IllegalArgumentException> {
            Ballistics.calculateMpbr(2750.0, 0.0, 2.6, 6.0)
        }
    }

    @Test
    fun rejectsNonPositiveVitalZone() {
        assertFailsWith<IllegalArgumentException> {
            Ballistics.calculateMpbr(2750.0, 0.398, 2.6, 0.0)
        }
    }

    @Test
    fun minimumVelocityWithExtremeLowBcStillFindsZeros() {
        // Pins that the 400 fps floor makes the "no far zero" guard defensive
        // only: even a wildly low BC at the minimum legal MV still arcs back
        // through the line of sight before the simulator's velocity cutoff,
        // so every accepted input produces a usable result.
        val r = Ballistics.calculateMpbr(400.0, 0.005, 2.6, 6.0)
        assertTrue(r.farZeroYards > 0.0)
        assertTrue(r.mpbrYards > r.farZeroYards)
    }

    // ---- Preset data integrity ----------------------------------------------

    @Test
    fun ammoPresetNamesAreUnique() {
        val dupes = Ballistics.PRESETS.groupBy { it.name }.filterValues { it.size > 1 }.keys
        assertTrue("duplicate ammo preset names: $dupes", dupes.isEmpty())
    }

    @Test
    fun reticlePresetNamesAreUnique() {
        val dupes = Ballistics.RETICLE_PRESETS.groupBy { it.name }.filterValues { it.size > 1 }.keys
        assertTrue("duplicate reticle preset names: $dupes", dupes.isEmpty())
    }

    @Test
    fun ammoPresetsHaveSaneFields() {
        for (p in Ballistics.PRESETS) {
            assertTrue("${p.name}: caliber must be set", p.caliber.isNotBlank())
            assertTrue("${p.name}: MV ${p.muzzleVelocityFps} below app minimum",
                p.muzzleVelocityFps >= 400.0)
            assertTrue("${p.name}: implausible BC ${p.ballisticCoeff}",
                p.ballisticCoeff > 0.0 && p.ballisticCoeff < 1.2)
            assertTrue("${p.name}: weight must be positive", p.bulletWeightGr > 0.0)
            assertTrue("${p.name}: sight height must be ≥ 0", p.sightHeightIn >= 0.0)
            assertTrue("${p.name}: vital zone must be positive", p.vitalZoneIn > 0.0)
        }
    }

    @Test
    fun everyAmmoPresetProducesAValidResult() {
        // The whole catalog must survive calculateMpbr — no preset may ship
        // values the engine itself rejects.
        for (p in Ballistics.PRESETS) {
            val r = Ballistics.calculateMpbr(
                p.muzzleVelocityFps, p.ballisticCoeff, p.sightHeightIn,
                p.vitalZoneIn, p.bulletWeightGr, p.dragModel
            )
            assertTrue("${p.name}: far zero not found", r.farZeroYards > 0.0)
            assertTrue("${p.name}: MPBR not found", r.mpbrYards > r.farZeroYards)
        }
    }

    @Test
    fun sfpMagnificationStepsUseHalfPowerWhenTheyFitAndAlwaysEndAtMax() {
        assertEquals(listOf(1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0), sfpMagnificationSteps(1.0, 4.0))
        assertEquals(listOf(1.5, 2.0, 2.5, 3.0, 3.5, 4.0), sfpMagnificationSteps(1.5, 4.0))
        // 1-8× at 0.5× would be 15 panels: widen to whole powers.
        assertEquals((1..8).map { it.toDouble() }, sfpMagnificationSteps(1.0, 8.0))
        // 3-9× at 0.5× is 13 panels; at 1× it's 7.
        assertEquals((3..9).map { it.toDouble() }, sfpMagnificationSteps(3.0, 9.0))
        for (r in Ballistics.RETICLE_PRESETS.filter { it.sfpMagnification > 0.0 }) {
            val steps = sfpMagnificationSteps(r.sfpMinMagnification, r.sfpMagnification)
            assertTrue("${r.name}: ${steps.size} panels", steps.size in 2..SFP_PAGE_MAX_PANELS)
            assertEquals(r.sfpMinMagnification, steps.first(), 1e-9)
            assertEquals(r.sfpMagnification, steps.last(), 1e-9)
        }
    }

    @Test
    fun rangeColorsDifferWithinEveryViewAndStayFixedAcrossViews() {
        // 50 and 750 yd share the second view, so they must not share a color even though
        // there are more ranges overall than palette colors.
        val views = listOf(
            setOf(50, 300, 400, 550, 700), setOf(50, 750), setOf(50, 600),
            setOf(50, 550, 800), setOf(50, 500, 700), setOf(50, 450, 650, 800),
            setOf(50, 300, 400, 500, 600, 650, 700, 750, 800)
        )
        val c = rangeColorIndices(views)
        for (v in views) assertEquals("colors repeat within $v: $c", v.size, v.map { c.getValue(it) }.toSet().size)
    }

    @Test
    fun ebr7cTreeRowsWidenInTheManualsSteps() {
        // Row half-widths read off Vortex's EBR-7C manuals (M-00248-0 MRAD, M-00247-0 MOA).
        // MRAD rows 1..10 pair up from the first row; MOA rows 4..36 start with a single row.
        assertEquals(listOf(2f, 2f, 3f, 3f, 4f, 4f, 5f, 5f, 6f, 6f), (1..10).map { ebr7cRowHalfWidth(true, it) })
        assertEquals(listOf(8f, 12f, 12f, 16f, 16f, 20f, 20f, 24f, 24f), (1..9).map { ebr7cRowHalfWidth(false, it) })
    }

    @Test
    fun athlonAndGriffinTreeRowsWidenInTheManualsSteps() {
        // Row half-widths measured from each reticle manual's own diagram (see ChartDrawing.kt).
        // These reticles look alike and are not: a row width copied from a sibling is how the
        // EBR-7C, VMR-4 and MR5 drawings were each wrong at some point.
        assertEquals(listOf(1, 1, 1, 2, 2, 3, 3, 4, 4, 4), (1..10).map { apmrRowHalfWidth(it) })          // APMR, APRS3, APRS5
        assertEquals(listOf(1, 2, 2, 2, 3, 3, 3, 4, 4, 4), (1..10).map { aprs6RowHalfWidth(it) })         // APRS1, APRS6
        assertEquals(listOf(1, 2, 2, 3, 3, 4, 4, 5, 5, 6), (1..10).map { aprs11RowHalfWidth(it) })        // APRS11, 13, 15
        assertEquals(0, aprs6RowHalfWidth(11)); assertEquals(0, aprs11RowHalfWidth(11)); assertEquals(0, aprs11RowHalfWidth(0))
        assertEquals(listOf(5, 10, 10, 15, 15, 20, 20, 25), (5..40 step 5).map { aplr2RowHalfWidth(it) }) // APLR2, APLR4
        assertEquals(listOf(5, 10, 10, 15, 15, 15, 15, 20, 20, 20), (5..50 step 5).map { aplr6RowHalfWidth(it) })
        assertEquals(listOf(5, 10, 10, 15, 15, 20, 20, 25, 25, 30), (5..50 step 5).map { aplr11RowHalfWidth(it) })
        assertEquals(0, aplr6RowHalfWidth(55)); assertEquals(0, aplr11RowHalfWidth(55))
        // Primary Arms ACSS Griffin MIL G2: rows 2..14 mil
        assertEquals(listOf(1, 3, 3, 5, 5, 6, 5, 6, 5, 6, 5, 6, 5), (2..14).map { griffinMilG2RowHalfWidth(it) })
        assertEquals(0, griffinMilG2RowHalfWidth(1)); assertEquals(0, griffinMilG2RowHalfWidth(15))
    }

    @Test
    fun reticlePickerFieldsIdentifyEveryPreset() {
        val presets = Ballistics.RETICLE_PRESETS
        for (r in presets) {
            assertTrue("${r.name}: vendor, model and version must be set",
                r.vendor.isNotBlank() && r.model.isNotBlank() && r.version.isNotBlank())
        }
        // The chart label and the saved id are the picker's three answers on one line.
        val ebr7c = presets.single { it.vendor == "Vortex" && it.model == "EBR-7C" && it.version == "MRAD, FFP" }
        assertEquals("Vortex EBR-7C (MRAD, FFP)", ebr7c.name)
        assertEquals("Vortex EBR-7C (MRAD, FFP)", ebr7c.copy(vertExtent = 20.0).name)
        val spider = presets.first { it.vendor == Ballistics.OTHER_RETICLE_VENDOR }
        assertEquals("\"Other\" is a picker group, not part of the name", "${spider.model} (${spider.version})", spider.name)
        // Vendor → Reticle → Version must lead to exactly one preset.
        val dupes = presets.groupBy { Triple(it.vendor, it.model, it.version) }.filterValues { it.size > 1 }
        assertTrue("picker paths shared by several presets: ${dupes.keys}", dupes.isEmpty())
        // One vendor name per maker (no "SIG" next to "SIG Sauer"), "Other" last.
        assertEquals(presets.map { it.vendor }.toSet(), Ballistics.RETICLE_VENDORS.toSet())
        assertEquals(Ballistics.OTHER_RETICLE_VENDOR, Ballistics.RETICLE_VENDORS.last())
        assertEquals(
            listOf("German ZB26/ZB30 AA Spider Sight (MOA, 1×)", "U.S. 2.36\" Bazooka D7161556 (MOA, 1×)"),
            presets.filter { it.vendor == Ballistics.OTHER_RETICLE_VENDOR }.map { it.name }
        )
    }

    @Test
    fun savedReticleNamesResolveIncludingRenamedAndRemovedPresets() {
        for (r in Ballistics.RETICLE_PRESETS) assertEquals(r.name, r, Ballistics.reticlePreset(r.name))
        assertEquals(null, Ballistics.reticlePreset(null))
        assertEquals(null, Ballistics.reticlePreset(""))
        assertEquals(null, Ballistics.reticlePreset("No such reticle"))

        // Every reticle name v2.29 could save in a session. Since then names are built from
        // the picker fields (and the Razor HD Gen II EBR-7C presets are gone), so many of these
        // are no longer a preset's name — each must still load a reticle.
        val v229 = listOf(
            "Burris Fullfield Plex (MOA, SFP)",
            "Burris Fullfield Ballistic E3 (MOA, SFP)",
            "Burris RT-3 Ballistic 3X (MOA, 3x)",
            "Burris RT-6 Ballistic AR (MIL, SFP)",
            "EOTech VUDU HC1 (MOA, SFP)",
            "EOTech VUDU MD6 (MOA, SFP)",
            "EOTech VUDU MR5 (MRAD, FFP)",
            "EOTech VUDU 3-9×32 MR5 (MRAD, SFP)",
            "Firefield RapidStrike Circle Dot (MOA, SFP)",
            "Firefield RapidStrike CR1 1-10x24 (MOA, SFP)",
            "German ZB26/ZB30 AA Spider Sight (MOA, 1×)",
            "Holosun 510C (2 MOA / 65 MOA)",
            "Holosun 510C (65 MOA ring only)",
            "Holosun 507 COMP (2 MOA / 8-20-32 MOA CRS)",
            "Holosun 507 COMP (32 MOA ring only)",
            "Holosun 507K (2 MOA / 32 MOA)",
            "Holosun 507K (32 MOA ring only)",
            "Leupold VX-Freedom MOA-Ring 1.5-4x20 (MOA, SFP)",
            "Primary Arms GLx 2X ACSS CQB-M5 5.56 (MOA, 2×)",
            "SIG Sauer Tango SPR BDC1 (MOA, SFP)",
            "SIG Sauer Tango SPR FL-4 (MOA, SFP)",
            "SIG Sauer Tango-MSR MRAD Milling 2.0 (MRAD, FFP)",
            "SIG Sauer Tango-MSR MOA Milling 2.0 (MOA, FFP)",
            "Trijicon ACOG TA31 Donut (MOA, 4×)",
            "U.S. 2.36\" Bazooka D7161556 (MOA, 1×)",
            "UUQ Ranger ER Arrow BDC (MOA, 3×)",
            "Viridian MDS25 BRC (MOA, 1×)",
            "Vortex Dead-Hold BDC (MOA, SFP)",
            "Vortex Dead-Hold 2A BDC 1-4x24 (MOA, SFP)",
            "Vortex EBR-7C (MOA, FFP)",
            "Vortex EBR-7C (MRAD, FFP)",
            "Vortex EBR-7C Razor HD Gen II (MOA, FFP)",
            "Vortex EBR-7C Razor HD Gen II (MRAD, FFP)",
            "Vortex EBR-2C (MOA, FFP)",
            "Vortex EBR-2C (MRAD, FFP)",
            "Vortex Spitfire AR DRT (MOA, 1×)",
            "Vortex Strike Eagle AR-BDC3 (MOA, SFP)",
            "Vortex VMR-3 Viper HD 3-15x44 (MOA, SFP)",
            "Vortex VMR-3 Viper HD 3-15x44 (MRAD, SFP)",
            "Vortex VMR-4 (MOA, FFP)",
            "Vortex VMR-4 (MRAD, FFP)",
        )
        for (old in v229) assertTrue("a session saved with \"$old\" would lose its reticle", Ballistics.reticlePreset(old) != null)
        fun now(old: String) = Ballistics.reticlePreset(old)?.name
        assertEquals("Vortex VMR-3 (MRAD, SFP — Viper HD 3-15x44)", now("Vortex VMR-3 Viper HD 3-15x44 (MRAD, SFP)"))
        // … and so do the names v2.30 gave them, before the 5-25x50 got presets of its own.
        assertEquals("Vortex VMR-3 (MOA, SFP — Viper HD 3-15x44)", now("Vortex VMR-3 (MOA, SFP)"))
        assertEquals("Vortex VMR-3 (MRAD, SFP — Viper HD 3-15x44)", now("Vortex VMR-3 (MRAD, SFP)"))
        assertEquals("Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 4-12x44)", now("Vortex Dead-Hold BDC (MOA, SFP)"))
        assertEquals("EOTech MR5 (MRAD, SFP)", now("EOTech VUDU 3-9×32 MR5 (MRAD, SFP)"))
        assertEquals("EOTech MR5 (MRAD, FFP)", now("EOTech VUDU MR5 (MRAD, FFP)"))
        assertEquals("SIG Sauer Milling 2.0 (MOA, FFP)", now("SIG Sauer Tango-MSR MOA Milling 2.0 (MOA, FFP)"))
        assertEquals("Holosun 507K (2 MOA dot / 32 MOA ring)", now("Holosun 507K (2 MOA / 32 MOA)"))
        assertEquals("Holosun 507K (32 MOA ring only)", now("Holosun 507K (32 MOA ring only)"))
        assertEquals("Vortex EBR-7C (MOA, FFP)", now("Vortex EBR-7C Razor HD Gen II (MOA, FFP)"))
        assertEquals("Vortex EBR-7C (MRAD, FFP)", now("Vortex EBR-7C Razor HD Gen II (MRAD, FFP)"))
        // A renamed preset keeps its drawing: same unit, style and SFP calibration as before.
        val vmr3 = Ballistics.reticlePreset("Vortex VMR-3 Viper HD 3-15x44 (MOA, SFP)")!!
        assertEquals(Ballistics.ReticleStyle.VORTEX_VMR3, vmr3.style)
        assertEquals(Ballistics.ReticleUnit.MOA, vmr3.unit)
        assertEquals(15.0, vmr3.sfpMagnification, 0.0)
    }

    @Test
    fun ebr7cPresetsDescribeAStadiaThatEndsBeforeItsPosts() {
        val ebr7c = Ballistics.RETICLE_PRESETS.filter {
            it.style == Ballistics.ReticleStyle.VORTEX_EBR7C_MRAD_TREE || it.style == Ballistics.ReticleStyle.VORTEX_EBR7C_MOA_TREE
        }
        assertEquals("one preset per unit", listOf(Ballistics.ReticleUnit.MOA, Ballistics.ReticleUnit.MIL), ebr7c.map { it.unit })
        for (r in ebr7c) {
            val mil = r.unit == Ballistics.ReticleUnit.MIL
            val stadiaEnd = r.windageMarks.first()
            assertTrue("${r.name}: stadia must reach past the coarse inner scale", stadiaEnd > (if (mil) 4.0 else 12.0))
            assertTrue("${r.name}: posts start after the stadia ends", r.postStart > stadiaEnd)
            assertTrue("${r.name}: post ticks sit on the posts", r.windageMarks.drop(1).all { it >= r.postStart })
            assertTrue("${r.name}: thin top line starts above the top stadia", r.holdoverMarks.single() > (if (mil) 10.0 else 32.0))
            assertTrue("${r.name}: view must include the bottom post", r.vertExtent > (if (mil) 11.0 else 38.0))
        }
    }

    @Test
    fun ebr2cMatchesTheDiamondbackTacticalSubtensionSheets() {
        // Row half-widths read off Vortex's EBR-2C sheets (VTX_DBK-10027 MRAD, VTX_DBK-10026 MOA):
        // MRAD rows 1..10, MOA rows 4..36. Measured from the EBR-2C's own artwork, not copied
        // from the EBR-7C, whose steps they happen to equal.
        assertEquals(listOf(2f, 2f, 3f, 3f, 4f, 4f, 5f, 5f, 6f, 6f), (1..10).map { ebr2cRowHalfWidth(true, it) })
        assertEquals(listOf(8f, 12f, 12f, 16f, 16f, 20f, 20f, 24f, 24f), (1..9).map { ebr2cRowHalfWidth(false, it) })

        // Printed on the sheets: side posts 37 MOA / 9.1 MRAD out, bottom post 38 MOA / 11 MRAD down.
        val ebr2c = Ballistics.RETICLE_PRESETS.filter {
            it.style == Ballistics.ReticleStyle.VORTEX_EBR2C_MRAD_TREE || it.style == Ballistics.ReticleStyle.VORTEX_EBR2C_MOA_TREE
        }
        assertEquals("one preset per unit", listOf(Ballistics.ReticleUnit.MOA, Ballistics.ReticleUnit.MIL), ebr2c.map { it.unit })
        for (r in ebr2c) {
            val mil = r.unit == Ballistics.ReticleUnit.MIL
            assertEquals(r.name, if (mil) Ballistics.ReticleStyle.VORTEX_EBR2C_MRAD_TREE else Ballistics.ReticleStyle.VORTEX_EBR2C_MOA_TREE, r.style)
            assertEquals("${r.name}: tree-row pitch", if (mil) 1.0 else 4.0, r.majorSpacing, 1e-9)
            assertEquals("${r.name}: wind-dot pitch", if (mil) 0.2 else 1.0, r.minorSpacing, 1e-9)
            assertEquals("${r.name}: side posts", if (mil) 9.1 else 37.0, r.postStart, 1e-9)
            assertTrue("${r.name}: view must include the bottom post and its cross tick", r.vertExtent > (if (mil) 12.0 else 40.0))
            assertEquals("${r.name}: first focal plane", 0.0, r.sfpMagnification, 0.0)
        }
    }

    @Test
    fun vmr3PresetsMatchTheViperHdSubtensionSheets() {
        // Printed on Vortex's sheets for the Viper HD 3-15x44 VMR-3 — MOA (VPR-31502): hashes
        // 2 MOA apart, long ones 4 MOA apart, side posts 18 MOA out, bottom post 30 MOA down;
        // MRAD (VPR-31503): 0.5 / 1 MRAD, side posts 5 MRAD out, bottom post 9 MRAD down.
        // Both valid at the highest magnification. The MRAD values are not the MOA ones converted.
        val vmr3 = Ballistics.RETICLE_PRESETS.filter { it.style == Ballistics.ReticleStyle.VORTEX_VMR3 }
        // The Viper HD 5-25x50's sheets (VPR-52503 / VPR-52504) print the same positions, valid at
        // 20x — so two scopes per unit, differing only in calibration.
        assertEquals(4, vmr3.size)
        for (moa in vmr3.filter { it.unit == Ballistics.ReticleUnit.MOA }) {
            assertEquals(2.0, moa.minorSpacing, 1e-9)
            assertEquals(4.0, moa.majorSpacing, 1e-9)
            assertEquals(18.0, moa.postStart, 1e-9)
            assertEquals(listOf(30.0), moa.holdoverMarks)
        }
        for (mrad in vmr3.filter { it.unit == Ballistics.ReticleUnit.MIL }) {
            assertEquals(0.5, mrad.minorSpacing, 1e-9)
            assertEquals(1.0, mrad.majorSpacing, 1e-9)
            assertEquals(5.0, mrad.postStart, 1e-9)
            assertEquals(listOf(9.0), mrad.holdoverMarks)
        }
        for (r in vmr3) {
            val big = "5-25x50" in r.version
            assertEquals(r.name, if (big) 20.0 else 15.0, r.sfpMagnification, 1e-9)
            assertEquals(r.name, if (big) 5.0 else 3.0, r.sfpMinMagnification, 1e-9)
            assertTrue("${r.name}: the bottom post must be inside the view", r.vertExtent > r.holdoverMarks[0])
        }
        assertEquals(2, vmr3.count { "3-15x44" in it.version })
        assertEquals(2, vmr3.count { "5-25x50" in it.version })
    }

    @Test
    fun sfpReticlesDeclareCalibratedMagnificationAndOthersDoNot() {
        for (r in Ballistics.RETICLE_PRESETS) {
            if (r.name.contains("SFP")) {
                assertTrue("${r.name}: SFP reticle needs sfpMagnification > 0",
                    r.sfpMagnification > 0.0)
                assertTrue("${r.name}: SFP reticle needs 0 < sfpMinMagnification < sfpMagnification",
                    r.sfpMinMagnification > 0.0 && r.sfpMinMagnification < r.sfpMagnification)
            } else {
                assertEquals("${r.name}: non-SFP reticle must not set sfpMagnification",
                    0.0, r.sfpMagnification, 1e-9)
                assertEquals("${r.name}: non-SFP reticle must not set sfpMinMagnification",
                    0.0, r.sfpMinMagnification, 1e-9)
            }
            assertTrue("${r.name}: vertExtent must be positive", r.vertExtent > 0.0)
        }
    }
}
