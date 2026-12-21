package com.example.mpbr

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Point-mass exterior ballistics with G1 or G7 drag function.
 *
 * Atmosphere defaults to ICAO standard sea level (59 °F, 29.92 inHg, 0% RH);
 * altitude / temperature / humidity inputs scale air density (and speed of
 * sound) accordingly. No wind, no spin drift, no Coriolis — flat-fire.
 *
 * Coordinate system:
 *   x = horizontal range (ft)
 *   y = height relative to line of sight (ft)
 *   LOS is horizontal at y = 0; bore axis starts at y = -sightHeight,
 *   tilted up by launchAngle so the trajectory crosses LOS at zero ranges.
 */
object Ballistics {

    private const val G                  = 32.17405
    private const val SPEED_OF_SOUND_STD = 1116.45      // ft/s at 59 °F
    // Drag calibration: a = (DRAG_K * rho_ratio / BC) * v² * Cd(M).
    // Derived from G-standard projectile, ICAO SL air density.
    private const val DRAG_K             = 0.0002049
    private const val P_STD_INHG         = 29.92
    private const val T_STD_RANKINE      = 518.67       // 59 °F = 518.67 °R

    enum class DragModel { G1, G7 }
    enum class AmmoCategory { RIFLE, RIMFIRE, PISTOL, SHOTGUN }

    enum class ReticleUnit  { MIL, MOA }
    enum class ReticleStyle { HASH, DOT, CHRISTMAS_TREE, BDC, DRT, BRC, AR_BDC3, FIREFIELD_CIRCLE_DOT, DUPLEX, BALLISTIC_E3, BALLISTIC_3X, SIG_FL4, ACOG_CHEVRON, ACOG_DONUT, CHEVRON_BDC, LEAD_RINGS, SPIDER_SIGHT, RING_BDC, SIG_MRAD_MILLING, SIG_MOA_MILLING, EOTECH_MR5_TREE, VORTEX_EBR7C_MOA_TREE, VORTEX_EBR7C_MRAD_TREE, VORTEX_VMR4_MOA_TREE, VORTEX_VMR4_MRAD_TREE, VORTEX_EBR2C_MOA_TREE, VORTEX_EBR2C_MRAD_TREE, HOLOSUN_510C, HOLOSUN_507COMP, HOLOSUN_507K, EOTECH_HC1, EOTECH_MD6, VORTEX_DEADHOLD_2A, PA_ACSS_CQB_M5, VORTEX_VMR3, LEUPOLD_DUPLEX, LEUPOLD_HUNT_PLEX, LEUPOLD_TRI_MOA, LEUPOLD_WIND_PLEX, VORTEX_V_PLEX, VORTEX_VMR1, VORTEX_VMR2, VORTEX_JM1_BDC, BURRIS_BALLISTIC_PLEX, BURRIS_BALLISTIC_CQ, SIG_BDC6, SIG_BALLISTIC_CIRCLE_DOT, RED_DOT, ZEISS_Z_PLEX, ZEISS_60, ZEISS_ZMOA1, NIGHTFORCE_MOAR, NIKON_BDC, NIKON_NIKOPLEX, VORTEX_DEADHOLD_BDC, TRIJICON_ACOG_CHEVRON, EOTECH_HWS, VORTEX_AR_BDC4, VORTEX_EBR8, TRIJICON_ACOG_CROSSHAIR, VORTEX_EBR4, LEUPOLD_BOONE_CROCKETT, LEUPOLD_TMR, NIGHTFORCE_MIL_C, PA_ACSS_RAPTOR, ATHLON_BDC600, NIGHTFORCE_MIL_XT, ATHLON_APMR, ATHLON_APLR2, PA_ACSS_NOVA, TRIJICON_TRIANGLE_POST, TRIJICON_ACCUPOINT_DUPLEX, TRIJICON_ACCUPOINT_GERMAN4, BUSHNELL_DEPLOY_MOA, SCR_MIL, KAHLES_SKMR, SB_P4FL, NIGHTFORCE_MIL_R,
        TRIJICON_ACOG_HORSESHOE, TRIJICON_VCOG_HORSESHOE, TRIJICON_VCOG_SEGMENTED_CIRCLE,
        PA_ACSS_GRIFFIN_X_MIL, ATHLON_APRS2, ATHLON_APRS3,
        TRIJICON_ACOG_CHEVRON_RCO_A4, TRIJICON_ACOG_CHEVRON_RCO_M4, TRIJICON_ACOG_CHEVRON_M193,
        TRIJICON_ACOG_CHEVRON_308, TRIJICON_ACOG_CROSSHAIR_308, TRIJICON_ACOG_TA11_CROSSHAIR,
        TRIJICON_ACOG_TA11_HORSESHOE, TRIJICON_VCOG_CROSSHAIR, TRIJICON_VCOG16_SEGMENTED_CIRCLE,
        TRIJICON_CREDO_BDC_SEGMENTED_CIRCLE,
        PA_ACSS_RAPTOR_G2, PA_ACSS_GRIFFIN_MIL_G2,
        ATHLON_APRS1, ATHLON_APRS6, ATHLON_APRS10, ATHLON_APRS11, ATHLON_APRS13, ATHLON_APRS14,
        ATHLON_APLR4, ATHLON_APLR6, ATHLON_APLR11, ATHLON_APLR2_MIL }

    /**
     * Describes a scope reticle for DOPE chart illustration.
     * majorSpacing = units between labeled/thicker marks.
     * minorSpacing = units between fine marks (0 = major-only).
     * vertExtent   = how many units are visible below the center crosshair.
     */
    data class ReticlePreset(
        // The picker's three steps, Vendor → Reticle → Version (see RETICLE_VENDORS):
        val vendor: String,                             // maker, or OTHER_RETICLE_VENDOR
        val model: String,                              // reticle type as the maker names it, e.g. "EBR-7C"
        val version: String,                            // what tells same-model presets apart: unit, focal plane
        val unit: ReticleUnit,
        val majorSpacing: Double,                       // hash reticles: units between labeled marks
        val minorSpacing: Double,                       // hash reticles: units between fine marks (0 = major-only)
        val vertExtent: Double,                         // units visible below center
        val style: ReticleStyle = ReticleStyle.HASH,
        // BDC reticles — ignored for HASH/DOT/CHRISTMAS_TREE styles:
        val holdoverMarks: List<Double> = emptyList(),  // mark positions in units below center
        val windageMarks: List<Double>  = emptyList(),  // hash positions in units each side of center
        val postStart: Double = 0.0,                    // unit where thin line transitions to thick outer post (0 = no posts)
        // SFP reticles only: the magnification the printed/etched subtensions are calibrated
        // to (0.0 = FFP, or a 1× reflex/prism sight — subtensions are accurate at any/every
        // magnification, so no scope-magnification input is shown). At any other magnification
        // a physically fixed SFP mark subtends more real-world angle the lower you zoom, so a
        // held holdover of H units lands on the illustration at H × (currentMag / sfpMagnification)
        // — see `magFactor` in MainActivity.kt's drawReticleSection.
        val sfpMagnification: Double = 0.0,
        // SFP reticles only: the scope's lowest magnification (its highest is normally
        // sfpMagnification). Sets the range of the DOPE chart's holdovers-by-magnification page.
        val sfpMinMagnification: Double = 0.0
    ) {
        /**
         * What the picker says, on one line — "Vortex EBR-7C (MRAD, FFP)". It is the label on
         * the illustration and the DOPE chart and the id saved in sessions, so changing any of
         * the three fields renames the preset: list the old name in RETIRED_RETICLE_NAMES.
         */
        val name: String =
            if (vendor == OTHER_RETICLE_VENDOR) "$model ($version)" else "$vendor $model ($version)"
    }

    /** Picker group for sights that have no maker to list (military sights and other one-offs). */
    const val OTHER_RETICLE_VENDOR = "Other"

    val RETICLE_PRESETS: List<ReticlePreset> = listOf(
        // ── Aimpoint ─────────────────────────────────────────────────────────────
        // Aimpoint red dots — plain dots; sizes from the "Dot size" row of each product page on
        // aimpoint.com (PRO, CompM5, Micro T-2 and Duty RDS 2 MOA; Micro H-2 in 2, 4 and 6 MOA
        // versions; ACRO P-2 3.5 MOA).
        ReticlePreset(
            vendor = "Aimpoint", model = "PRO", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Aimpoint", model = "CompM5", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Aimpoint", model = "Micro T-2", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Aimpoint", model = "Micro H-2", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Aimpoint", model = "Micro H-2", version = "4 MOA dot",
            ReticleUnit.MOA, 0.0, 2.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Aimpoint", model = "ACRO P-2", version = "3.5 MOA dot",
            ReticleUnit.MOA, 0.0, 1.75, 30.0,
            ReticleStyle.RED_DOT
        ),
        // ── Athlon ───────────────────────────────────────────────────────────────
        // Athlon APLR2 FFP IR MOA (Argos BTR GEN2, Ares ETR UHD) — first focal plane MOA crosshair
        // to 40 MOA each way with a dot tree below. Measured from the vector diagram of Athlon's
        // reticle manual — see drawAthlonAplr2(). majorSpacing = 5 MOA hashes and tree rows,
        // minorSpacing = hash and dot pitch, postStart = post tips.
        ReticlePreset(
            vendor = "Athlon", model = "APLR2", version = "MOA, FFP",
            ReticleUnit.MOA, 5.0, 1.0, 48.0,
            ReticleStyle.ATHLON_APLR2,
            postStart = 42.0
        ),
        // Athlon APLR2 FFP IR MIL (Talos BTR 4-14x44) — Athlon's name for a mil reticle that is not
        // the MOA APLR2 converted: 0.2 mil ticks in pairs on alternate sides of the line and a
        // tree from 2 to 9 mil. See drawAthlonAplr2Mil().
        ReticlePreset(
            vendor = "Athlon", model = "APLR2", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.0,
            ReticleStyle.ATHLON_APLR2_MIL,
            postStart = 9.5
        ),
        // Athlon APLR4 FFP MOA (Ares BTR GEN2, Midas TAC) — the APLR2's 40 MOA arms and tree with
        // a centre dot instead of the floating cross and 1 MOA ticks on one side of the line only.
        // Measured from the Ares BTR GEN2 manual's diagram — see drawAthlonAplr4(); the Midas TAC
        // manual shows the same marks with a finer line.
        ReticlePreset(
            vendor = "Athlon", model = "APLR4", version = "MOA, FFP",
            ReticleUnit.MOA, 5.0, 1.0, 50.0,
            ReticleStyle.ATHLON_APLR4,
            postStart = 42.0
        ),
        // Athlon APLR6 FFP IR MOA (Helos BTR GEN2) — floating centre cross, 30 MOA arms whose 1 MOA
        // hashes grow towards each 5, and a dot tree to 50 MOA. See drawAthlonAplr6(). postStart
        // = side post tips.
        ReticlePreset(
            vendor = "Athlon", model = "APLR6", version = "MOA, FFP",
            ReticleUnit.MOA, 5.0, 1.0, 58.0,
            ReticleStyle.ATHLON_APLR6,
            postStart = 35.0
        ),
        // Athlon APLR11 FFP IR MOA (Argos BTR GEN3) — the APLR4's layout with half-MOA ticks over
        // the outer 15 MOA of three arms, a 50 MOA lower arm and tree, and 1 MOA posts. See
        // drawAthlonAplr4().
        ReticlePreset(
            vendor = "Athlon", model = "APLR11", version = "MOA, FFP",
            ReticleUnit.MOA, 5.0, 1.0, 62.0,
            ReticleStyle.ATHLON_APLR11,
            postStart = 42.0
        ),
        // Athlon APMR FFP IR MIL (Argos BTR GEN2 6-24x50 and 8-34x56) — first focal plane mil
        // crosshair, 9 mil each way, with a dot tree below. Measured from the vector diagram of
        // Athlon's reticle manual — see drawAthlonApmr(). majorSpacing = whole-mil hashes,
        // minorSpacing = hash pitch, postStart = post tips.
        ReticlePreset(
            vendor = "Athlon", model = "APMR", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.5, 10.5,
            ReticleStyle.ATHLON_APMR,
            postStart = 9.5
        ),
        // Athlon APRS2 (Midas TAC 6-24x50 / 4-16x44) and APRS3 (Midas TAC HD 5-25x56) — first focal
        // plane, mils: the same stadia (0.2 mil windage ticks to 6 mil), the APRS3 with a dot tree
        // to 10 mil. Measured from Athlon's reticle manuals — see drawAthlonAprs(). majorSpacing =
        // numbered hashes' pitch, minorSpacing = fine tick pitch, postStart = side and top posts.
        ReticlePreset(
            vendor = "Athlon", model = "APRS2", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.0,
            ReticleStyle.ATHLON_APRS2,
            postStart = 9.5
        ),
        ReticlePreset(
            vendor = "Athlon", model = "APRS3", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.0,
            ReticleStyle.ATHLON_APRS3,
            postStart = 9.5
        ),
        // Athlon APRS5 FFP IR MIL (Ares BTR GEN2 2.5-15x50 and 4.5-27x50): the APRS3's stadia and
        // tree mark for mark, illuminated — its own manual's diagram, measured the same way, gives
        // the APRS3's numbers, so it shares that drawing. Only line and post weights differ, by scope.
        ReticlePreset(
            vendor = "Athlon", model = "APRS5", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.0,
            ReticleStyle.ATHLON_APRS3,
            postStart = 9.5
        ),
        // Athlon APRS1 FFP IR MIL (Cronus BTR GEN2): the same stadia again with 0.5 mil posts and
        // a wider tree, every row numbered. See drawAthlonAprs().
        ReticlePreset(
            vendor = "Athlon", model = "APRS1", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.0,
            ReticleStyle.ATHLON_APRS1,
            postStart = 9.5
        ),
        // Athlon's 0.2 mil "ladder" reticles — a tick every 0.2 mil on every arm, longer at whole
        // mils — each measured from its own manual's diagram; see drawAthlonMilLadder() for what
        // tells them apart. APRS6: Helos BTR GEN2, Ares ETR UHD, Cronus BTR GEN2 and Midas TAC HD
        // (the four manuals show one layout; line and post weights differ by scope). APRS11: Argos
        // BTR GEN3. APRS13 (Ares BTR GEN3, illuminated) and APRS15 (Midas TAC GEN2) are one
        // drawing; the APRS14 (Midas TAC GEN2) is the same stadia without the tree. postStart =
        // side posts.
        ReticlePreset(
            vendor = "Athlon", model = "APRS6", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.5,
            ReticleStyle.ATHLON_APRS6,
            postStart = 8.5
        ),
        ReticlePreset(
            vendor = "Athlon", model = "APRS11", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 12.4,
            ReticleStyle.ATHLON_APRS11,
            postStart = 10.42
        ),
        ReticlePreset(
            vendor = "Athlon", model = "APRS13", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 12.4,
            ReticleStyle.ATHLON_APRS13,
            postStart = 10.5
        ),
        ReticlePreset(
            vendor = "Athlon", model = "APRS14", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.5,
            ReticleStyle.ATHLON_APRS14,
            postStart = 10.5
        ),
        ReticlePreset(
            vendor = "Athlon", model = "APRS15", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 12.4,
            ReticleStyle.ATHLON_APRS13,
            postStart = 10.5
        ),
        // Athlon APRS10 FFP IR MIL (Talos BTR GEN2): half-mil ticks, 0.2 mil over the last two
        // mils, a 4 mil upper arm and a narrow tree to 9 mil. See drawAthlonAprs10().
        ReticlePreset(
            vendor = "Athlon", model = "APRS10", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.5, 11.0,
            ReticleStyle.ATHLON_APRS10,
            postStart = 9.5
        ),
        // Athlon BDC 600 IR (Talos) — SFP; four drop dots and the end of the stadia as holds,
        // windage hashes every 2 MOA. Athlon's reticle manual gives the MOA values and states the
        // magnification each scope is true at — 12× and 16× (the top power) for the 3-12x40 and
        // 4-16x40, but 18× for the 6-24x50. See drawAthlonBdc600(). holdoverMarks = the dots, then
        // the lower end of the stadia; windageMarks = windage hashes; postStart = side post tips.
        ReticlePreset(
            vendor = "Athlon", model = "BDC 600 IR", version = "MOA, SFP — Talos 3-12x40",
            ReticleUnit.MOA, 0.8, 0.3, 17.0,
            ReticleStyle.ATHLON_BDC600,
            holdoverMarks = listOf(1.5, 3.5, 6.25, 9.5, 13.6),
            windageMarks  = listOf(2.0, 4.0, 6.0),
            postStart     = 9.13,
            sfpMagnification = 12.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Athlon", model = "BDC 600 IR", version = "MOA, SFP — Talos 4-16x40",
            ReticleUnit.MOA, 0.8, 0.3, 17.0,
            ReticleStyle.ATHLON_BDC600,
            holdoverMarks = listOf(1.5, 3.5, 6.25, 9.5, 13.6),
            windageMarks  = listOf(2.0, 4.0, 6.0),
            postStart     = 9.13,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Athlon", model = "BDC 600 IR", version = "MOA, SFP — Talos 6-24x50",
            ReticleUnit.MOA, 0.8, 0.3, 17.0,
            ReticleStyle.ATHLON_BDC600,
            holdoverMarks = listOf(1.5, 3.5, 6.25, 9.5, 13.6),
            windageMarks  = listOf(2.0, 4.0, 6.0),
            postStart     = 9.13,
            sfpMagnification = 18.0,
            sfpMinMagnification = 6.0
        ),
        // ── Burris ───────────────────────────────────────────────────────────────
        // Burris Fullfield 2-8×35 SFP — Plex (duplex) reticle.
        // Classic thick outer posts tapering to thin center crosshair.
        // SFP, subtensions valid at 8× only.
        // majorSpacing = gap from center to inner face of thick post (≈3.85 MOA = 35% of scope).
        // minorSpacing = half-height of the horizontal thick bar (≈1.65 MOA = 15% of scope).
        // Vertical posts use 70% of horizontal half-height for their half-width (slightly narrower).
        // Proportions derived from Burris product image; vertExtent=11 MOA sets the scale.
        // Source: Burris Plex product image + subtension diagram.
        ReticlePreset(
            vendor = "Burris", model = "Plex", version = "MOA, SFP",
            ReticleUnit.MOA, 3.85, 0.90, 11.0,
            ReticleStyle.DUPLEX,
            sfpMagnification = 8.0,
            sfpMinMagnification = 2.0
        ),
        // Burris Fullfield 3-12×42 SFP — Ballistic E3 reticle.
        // SFP, calibrated at 12×. Source: Burris Ballistic E3 subtension diagram.
        // majorSpacing = horizontal thin-section half-extent / tick count (4 MOA).
        // minorSpacing = horizontal bar half-height (0.8 MOA → bars are ~8% of scope diameter).
        // vertExtent = 20 → 4 MOA gap = 20% of scope radius.
        // BDC marks at 1.49/4.31/7.18 MOA; line half-widths 1.5/2.5/3.5 MOA;
        // windage dots at ±1.54/2.42/3.38 MOA from vertical center. D = 1 MOA thick stub above center.
        ReticlePreset(
            vendor = "Burris", model = "Ballistic E3", version = "MOA, SFP",
            ReticleUnit.MOA, 4.0, 0.8, 20.0,
            ReticleStyle.BALLISTIC_E3,
            holdoverMarks = listOf(1.49, 4.31, 7.18),
            postStart     = 4.0,
            sfpMagnification = 12.0,
            sfpMinMagnification = 3.0
        ),
        // Burris RT-3 3x Prism Sight — Ballistic 3X reticle (model AR-332, fixed 3×).
        // Broken circle ("horseshoe" open at bottom: 300° arc, 60° gap)
        // with center dot, thin BDC post, and two crossbar hash marks for 400/500 yd.
        // Values read directly off Burris's own "Ballistic 3X Subtensions" diagram
        // (burrisoptics.com/reticles/ballistic-3x): dimension table gives A=1 MOA (post width),
        // C=.175 MOA (crossbar thickness), F=1.25 MOA (crossbar half-width from centerline,
        // same for both rows), G=10 MOA (windage arm span, tip-to-tip); yardage/MOA table
        // gives holdover 6.1 MOA at 400 yd and 9.5 MOA at 500 yd (only these two yardages
        // get an etched crossbar — 100/200/300/600 are unmarked reference points on the same
        // table). Circle radius (majorSpacing) and center dot radius (minorSpacing) are not
        // dimensioned in the table; measured proportionally from the diagram's own vector
        // artwork instead. windageMarks holds one half-width per holdoverMarks row (both 1.25
        // MOA here); postStart is the windage arm half-span (5 MOA) — arm ticks are drawn
        // automatically at 1-unit intervals out to postStart.
        ReticlePreset(
            vendor = "Burris", model = "RT-3 Ballistic 3X", version = "MOA, 3×",
            ReticleUnit.MOA, 1.65, 0.06, 13.0,
            ReticleStyle.BALLISTIC_3X,
            holdoverMarks = listOf(6.1, 9.5),
            windageMarks  = listOf(1.25, 1.25),
            postStart     = 5.0
        ),
        // Burris RT-6 1-6x24 — Ballistic AR reticle (renamed "Ballistic 5X" on Burris's
        // current site, but still the same design — the diagram image file itself is named
        // "ballistic-ar-subtensions.png", confirming the rename. Same broken-circle + BDC
        // post + windage arm family as the RT-3 Ballistic 3X above, just in MIL instead of
        // MOA and with three BDC rows instead of two. SFP, subtensions valid at 6× only.
        // Values read directly off Burris's "Reticle Subtensions (Mils)" table for the
        // 1.5-6x42 model row (closest max-mag match to the RT-6's 1-6x24; table is shared
        // across that whole reticle family): Outside Dia. = 2.25 mil, center dot Diameter =
        // .25 mil (both explicitly dimensioned in this diagram, unlike RT-3's); crossbar
        // half-widths E=.75/F=1.25/B=1.0 mil for 300/400/500 yd rows (unlike RT-3, these are
        // NOT uniform — confirmed from the diagram's own per-row arrows, not assumed); arm
        // half-span A/2=5 mil. Holdover depths .96/1.77/2.76 mil at 300/400/500 yd from the
        // same Yards/Mils/MOA table (600 yd is listed but gets no crossbar, matching RT-3's
        // convention of leaving some table rows unmarked). Source: burrisoptics.com/reticles/
        // ballistic-5x subtension diagram. vertExtent must cover the 5 mil windage arm
        // half-span (not just the 2.76 mil last holdover) since BALLISTIC_3X's arms are
        // drawn inside the same clip circle as everything else — sizing it off the holdover
        // alone (as RT-3 did, where its own 5 MOA arm span happens to be well under its
        // vertExtent=13) clips the outer arm ticks off-screen; caught by an on-emulator check.
        ReticlePreset(
            vendor = "Burris", model = "Ballistic AR", version = "MIL, SFP",
            ReticleUnit.MIL, 1.125, 0.125, 6.0,
            ReticleStyle.BALLISTIC_3X,
            holdoverMarks = listOf(0.96, 1.77, 2.76),
            windageMarks  = listOf(0.75, 1.25, 1.0),
            postStart     = 5.0,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // Burris Ballistic Plex (Fullfield II and Droptine) — plex posts with three holdover
        // hashes on the lower stadia; the tip of the bottom post is the fourth hold. SFP, valid at
        // the highest power. Numbers as printed in the Fullfield II guide p.8 and the Droptine
        // guide p.10 (burrisoptics.com): hashes 1.6 / 4.3 / 7.2 MOA and post tip 10.5 MOA for
        // every scope (the guide's 200 / 300 / 400 / 500 yd holds for a "standard" cartridge
        // zeroed at 100 yd); per scope A = thin line (minorSpacing), B = post (majorSpacing),
        // W = opening between the side posts (postStart = W / 2). Burris's web catalog image
        // prints the first hash as 1.4, and the E1/E3 sheets give this hash set as
        // 1.49 / 4.31 / 7.18 / 10.56. The 2-7x35 is left out: the guides print its A as "39" and
        // its W as 9.1 where the catalog image has 7.1.
        ReticlePreset(
            vendor = "Burris", model = "Ballistic Plex", version = "MOA, SFP — Fullfield II 3-9x40",
            ReticleUnit.MOA, 0.83, 0.31, 13.0,
            ReticleStyle.BURRIS_BALLISTIC_PLEX,
            holdoverMarks = listOf(1.6, 4.3, 7.2, 10.5),
            postStart     = 7.1 / 2,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Burris", model = "Ballistic Plex", version = "MOA, SFP — Fullfield II 3-9x50",
            ReticleUnit.MOA, 0.79, 0.29, 13.0,
            ReticleStyle.BURRIS_BALLISTIC_PLEX,
            holdoverMarks = listOf(1.6, 4.3, 7.2, 10.5),
            postStart     = 6.8 / 2,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Burris", model = "Ballistic Plex", version = "MOA, SFP — Fullfield II 4.5-14x42",
            ReticleUnit.MOA, 0.52, 0.19, 13.0,
            ReticleStyle.BURRIS_BALLISTIC_PLEX,
            holdoverMarks = listOf(1.6, 4.3, 7.2, 10.5),
            postStart     = 6.2 / 2,
            sfpMagnification = 14.0,
            sfpMinMagnification = 4.5
        ),
        // Burris Ballistic CQ — 5.56 / 7.62 close-quarters reticle of the AR-332 (3×) and AR-536
        // (5×) prism sights and the MTAC 1-4x24 (SFP, "calibrations for high power"). Burris
        // dimensions it in mils; the same values for every model (catalog table and the AR
        // guides' drawing). Measured from the vector drawing in the AR-536 guide — see
        // drawBurrisBallisticCq(). majorSpacing = ring centreline radius (7 mil inside, 9 mil
        // outside diameter), minorSpacing = centre dot radius (2/3 mil dot: its centre is the
        // 100 yd and its lower edge the 200 yd hold), holdoverMarks = the 300 / 400 / 500 /
        // 600 yd dots — Burris prints them as 3.3 / 6.1 / 9.6 / 13.6 MOA and, rounded, as
        // 1.0 / 1.8 / 2.8 / 3.9 mil; the MOA figures are used, converted — and windageMarks =
        // their radii (1/3, 1/4, .20 and .55 mil across; the last is the opening in the ring).
        ReticlePreset(
            vendor = "Burris", model = "Ballistic CQ", version = "MIL, prism 3× / 5×",
            ReticleUnit.MIL, 4.0, 0.33, 5.2,
            ReticleStyle.BURRIS_BALLISTIC_CQ,
            holdoverMarks = listOf(0.96, 1.77, 2.79, 3.96),
            windageMarks  = listOf(0.165, 0.125, 0.10, 0.275)
        ),
        ReticlePreset(
            vendor = "Burris", model = "Ballistic CQ", version = "MIL, SFP — MTAC 1-4x24",
            ReticleUnit.MIL, 4.0, 0.33, 5.2,
            ReticleStyle.BURRIS_BALLISTIC_CQ,
            holdoverMarks = listOf(0.96, 1.77, 2.79, 3.96),
            windageMarks  = listOf(0.165, 0.125, 0.10, 0.275),
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        // Burris SCR MIL (XTR II 3-15x50 / 4-20x50 / 5-25x50, XTR III 3.3-18x50 / 5.5-30x56) — first
        // focal plane, mils; "MIL-based, proprietary Burris design". Burris's XTR III user guide
        // (p.8) shows the same artwork and lettered table as Steiner's reticle guide, from which
        // drawScrMil() was measured.
        ReticlePreset(
            vendor = "Burris", model = "SCR MIL", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.5,
            ReticleStyle.SCR_MIL
        ),
        // Burris FastFire 3 — plain dot, sold with a 3 MOA or an 8 MOA dot
        // (burrisoptics.com/reticles/fastfire-3-moa-dot, …/fastfire-8-moa-dot).
        ReticlePreset(
            vendor = "Burris", model = "FastFire 3", version = "3 MOA dot",
            ReticleUnit.MOA, 0.0, 1.5, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Burris", model = "FastFire 3", version = "8 MOA dot",
            ReticleUnit.MOA, 0.0, 4.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        // ── Bushnell ─────────────────────────────────────────────────────────────
        // Bushnell Deploy MOA (Engage) — 1 MOA hash crosshair with wider marks every 5 MOA, no
        // posts. SFP; Bushnell's Engage manuals list the power each model is true at: the top
        // power, except the 6-24x50, which is calibrated at 20× ("indicated in orange on the power
        // change ring"). See drawBushnellDeployMoa(). majorSpacing = wide-mark interval,
        // minorSpacing = mark pitch, postStart = end of the windage scale, holdoverMarks[0] = end
        // of the lower elevation scale; vertExtent is the field of Bushnell's drawing.
        ReticlePreset(
            vendor = "Bushnell", model = "Deploy MOA", version = "MOA, SFP — Engage 3-9x40",
            ReticleUnit.MOA, 5.0, 1.0, 32.0,
            ReticleStyle.BUSHNELL_DEPLOY_MOA,
            holdoverMarks = listOf(30.0),
            postStart     = 20.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Bushnell", model = "Deploy MOA", version = "MOA, SFP — Engage 4-12x40",
            ReticleUnit.MOA, 5.0, 1.0, 32.0,
            ReticleStyle.BUSHNELL_DEPLOY_MOA,
            holdoverMarks = listOf(30.0),
            postStart     = 20.0,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Bushnell", model = "Deploy MOA", version = "MOA, SFP — Engage 4-16x44",
            ReticleUnit.MOA, 5.0, 1.0, 32.0,
            ReticleStyle.BUSHNELL_DEPLOY_MOA,
            holdoverMarks = listOf(30.0),
            postStart     = 20.0,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Bushnell", model = "Deploy MOA", version = "MOA, SFP — Engage 6-24x50",
            ReticleUnit.MOA, 5.0, 1.0, 32.0,
            ReticleStyle.BUSHNELL_DEPLOY_MOA,
            holdoverMarks = listOf(30.0),
            postStart     = 20.0,
            sfpMagnification = 20.0,
            sfpMinMagnification = 6.0
        ),
        // ── EOTech ───────────────────────────────────────────────────────────────
        // The Vudu 3-9×32 SFP ships with three reticles (EOTech sell sheet EOTKC02,
        // 10/2025: VDU3-9SFHC1/PKG1 = HC-1 MOA, VDU3-9SFMR5/PKG2 = MR-5 MRAD,
        // VDU3-9SFMD6/PKG3 = MD-6 MOA). All SFP; the sheet's subtension table gives
        // values at 3× and 9×, and the 9× column is the 1:1 calibration.
        //
        // EOTech VUDU 3-9×32 SFP HC1 — open-center hashmark crosshair, valid at 9×.
        // Sell-sheet table at 9×: 1.2 MOA center dot, 0.4 MOA lines, 2 MOA hash spacing,
        // short/long hashes 2.5/5 MOA long. Layout from the HC1 manual (VD1909 Rev B,
        // drawn for the 3.5-18×50 at 18×: 1 MOA gap, first hash at 2, arms 6, bottom 11)
        // scaled to the 3-9×'s 2 MOA spacing and cross-checked against the 3-9× sheet
        // artwork: arms start 2 MOA from center (no hash at 2), short hashes every 2 MOA,
        // arms end in long bars at 12 MOA (left/right/top) and 22 MOA (bottom), with a
        // long bar at 12 MOA below center as well.
        // majorSpacing = hash spacing, minorSpacing = dot radius, postStart = arm length.
        ReticlePreset(
            vendor = "EOTech", model = "HC1", version = "MOA, SFP",
            ReticleUnit.MOA, 2.0, 0.6, 24.0,
            ReticleStyle.EOTECH_HC1,
            holdoverMarks = listOf(4.0, 6.0, 8.0, 10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0),
            windageMarks  = listOf(4.0, 6.0, 8.0, 10.0, 12.0),
            postStart     = 12.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        // EOTech VUDU MD6 (MOA) — 3-9×32 SFP, valid at 9×. Thin full crosshair, no
        // center dot. Sell-sheet table at 9×: 0.2 MOA lines, 1 MOA between small marks,
        // 5 MOA between large marks, 2.5 MOA between small/large; short/long hashes 1/2
        // MOA long. From the sheet artwork: H arms have short hashes at 2.5/7.5, long at
        // 5/10/15, 1-MOA fine marks at 11-14, then a tapered thick post (0.75 MOA tall)
        // from 15; the bottom arm repeats the pattern to 25, fine marks 26-29, long at
        // 30, then the thick post. Top arm is a plain thin line.
        // majorSpacing = long-hash spacing, minorSpacing = short-hash offset,
        // postStart = H post start (the bottom post starts at 2 × postStart).
        ReticlePreset(
            vendor = "EOTech", model = "MD6", version = "MOA, SFP",
            ReticleUnit.MOA, 5.0, 2.5, 33.0,
            ReticleStyle.EOTECH_MD6,
            postStart = 15.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        // EOTech VUDU MR5 (MRAD) — the same etched reticle ships on the 4-12×36 FFP
        // (accurate at every magnification) and the 3-9×32 SFP (accurate at 9×), so
        // there's one preset per optic. Geometry measured from EOTech's own vector
        // artwork (eotechinc.com/cdn/shop/files/EOTECH-Vudu-Reticle-MR5.svg) and the
        // 3-9×32 sheet: 0.2 MRAD dot, open center, 4-segment speed ring (r 1.9),
        // numbered stadia 2–8 with tapered posts from 8, top stub 1–3 MRAD, dot tree
        // to row 8 that caps at ±4 columns — see EOTECH_MR5_TREE in ChartDrawing.kt.
        ReticlePreset(
            vendor = "EOTech", model = "MR5", version = "MRAD, FFP",
            ReticleUnit.MIL, 1.0, 0.5, 10.0,
            ReticleStyle.EOTECH_MR5_TREE,
            postStart = 8.0
        ),
        ReticlePreset(
            vendor = "EOTech", model = "MR5", version = "MRAD, SFP",
            ReticleUnit.MIL, 1.0, 0.5, 10.0,
            ReticleStyle.EOTECH_MR5_TREE,
            postStart = 8.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        // EOTech holographic weapon sight, "0 reticle" (EXPS / XPS / 512 / 552 families; sold as
        // the -0 and A65 models): "68 MOA ring with 1 MOA dot" with quadrant ticks — the only two
        // sizes EOTech publishes; see drawEotechHws().
        ReticlePreset(
            vendor = "EOTech", model = "HWS", version = "1 MOA dot / 68 MOA ring",
            ReticleUnit.MOA, 34.0, 0.5, 44.0,
            ReticleStyle.EOTECH_HWS
        ),
        // ── Firefield ────────────────────────────────────────────────────────────
        // Firefield RapidStrike 1-6×24 SFP (FF13070K) — "Circle Dot" reticle, valid at 6×.
        // Calibrated for 5.56/.223 55gr FMJ, 100-yd zero. A ring open at the bottom (not a
        // full circle) around a center dot (0–200 yd); the thin post's tip sits in the
        // opening and is the 300-yd hold; three hashes for 400/500/600 yd, each one IPSC
        // shoulder width (18") wide at its range; the post continues below the last hash,
        // then a gap, then a thick bottom post. No horizontal crosshair is drawn in the
        // manual's diagram, although its text mentions a horizontal subtension in 5 MOA steps.
        // All values measured from the manual's vector diagram (pp.11–12) at 2400 dpi, with
        // the scale fixed by the hash widths (4.30/3.44/2.87 MOA) and cross-checked against
        // the ring opening (5.73 MOA = 18" at 300 yd) and the ring's outer diameter (9.5 MOA
        // = the manual's "15 inches at 25 yards at 1×"). The manual calls the dot "1 MOA";
        // it measures 1.38 MOA at this scale, consistent with the 1.34 MOA of the FF13075.
        // majorSpacing = ring centerline radius; minorSpacing = dot radius; holdoverMarks =
        // hash depths; windageMarks = hash half-widths; postStart = top of the thick post.
        // The earlier version of this preset (full circle, ticks at 7/10/13.5/17.5 MOA,
        // four ticks instead of three) was estimated from a product photo and was wrong.
        ReticlePreset(
            vendor = "Firefield", model = "Circle Dot", version = "MOA, SFP",
            ReticleUnit.MOA, 4.375, 0.67, 27.0,
            ReticleStyle.FIREFIELD_CIRCLE_DOT,
            holdoverMarks = listOf(6.56, 10.13, 14.69),
            windageMarks  = listOf(2.15, 1.72, 1.43),
            postStart = 23.1,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // Firefield RapidStrike 1-10×24 SFP (FF13075) — "CR1" reticle, valid at 10×.
        // Calibrated for 5.56/.223 55gr FMJ, 100-yd zero. Same etched design as the 1-6×24's
        // Circle Dot above, with the same MOA values at its own maximum magnification: the
        // FF13075 manual's vector diagram (p.14), scaled by its own three hashes, measures
        // ring radius 4.35, opening 5.65, post tip 2.84, hashes 6.50/10.05/14.56 and dot
        // 1.37 MOA (the manual states 1.34) — all within 1% of the FF13070K measurements,
        // so the two presets deliberately carry identical numbers. The earlier version
        // (2.87 MOA ring radius — that is the opening's half-width, not the radius — and
        // hashes at 6/11/17 MOA estimated from ballistics) was wrong.
        ReticlePreset(
            vendor = "Firefield", model = "CR1", version = "MOA, SFP",
            ReticleUnit.MOA, 4.375, 0.67, 27.0,
            ReticleStyle.FIREFIELD_CIRCLE_DOT,
            holdoverMarks = listOf(6.56, 10.13, 14.69),
            windageMarks  = listOf(2.15, 1.72, 1.43),
            postStart = 23.1,
            sfpMagnification = 10.0,
            sfpMinMagnification = 1.0
        ),
        // ── German/Czech ──────────────────────────────────────────────────────────
        // ZB26/ZB30 anti-aircraft front spider sight (German WWII issue).
        // Iron ring sight: outer ring, 4 crosshair spokes, small center ring,
        // beads on all 4 spokes at ~45% radius, diagonal ticks at 45° on outer ring.
        // Angular values from 7.92mm Mauser physics (775 m/s) for aircraft at
        // 300 km/h: lead_mils = 83.3/775 × 1000 = 107.5 mils ≈ 370 MOA outer ring.
        // Proportions (inner ring ~16%, beads ~45%) from IMA/Aubrey product photos.
        // Exact values unconfirmed — TB/DV for ZB26 AA sight not located.
        // Source: IMA product photos, physics calculation.
        ReticlePreset(
            vendor = OTHER_RETICLE_VENDOR, model = "German ZB26/ZB30 AA Spider Sight", version = "MOA, 1×",
            ReticleUnit.MOA, 370.0, 60.0, 450.0,
            ReticleStyle.SPIDER_SIGHT,
            windageMarks = listOf(165.0)
        ),
        // ── Holosun ──────────────────────────────────────────────────────────────
        // Holosun HS510C — 2 MOA center dot + 65 MOA ring, 1× red dot.
        ReticlePreset(
            vendor = "Holosun", model = "510C", version = "2 MOA dot / 65 MOA ring",
            ReticleUnit.MOA, 32.5, 1.0, 40.0,
            ReticleStyle.HOLOSUN_510C
        ),
        // Holosun HS510C — 65 MOA ring only, no dot.
        ReticlePreset(
            vendor = "Holosun", model = "510C", version = "65 MOA ring only",
            ReticleUnit.MOA, 32.5, 0.0, 40.0,
            ReticleStyle.HOLOSUN_510C
        ),
        // Holosun HS507COMP CRS — 2 MOA dot + 8/20/32 MOA selectable circles, 1× red dot.
        // holdoverMarks = ring radii (half-diameters): 4/10/16 MOA.
        // majorSpacing = outermost ring radius (for vertExtent reference).
        ReticlePreset(
            vendor = "Holosun", model = "507 COMP", version = "2 MOA dot / 8-20-32 MOA rings",
            ReticleUnit.MOA, 16.0, 1.0, 20.0,
            ReticleStyle.HOLOSUN_507COMP,
            holdoverMarks = listOf(4.0, 10.0, 16.0)
        ),
        // Holosun HS507COMP — 32 MOA ring only, no dot.
        ReticlePreset(
            vendor = "Holosun", model = "507 COMP", version = "32 MOA ring only",
            ReticleUnit.MOA, 16.0, 0.0, 20.0,
            ReticleStyle.HOLOSUN_507COMP
        ),
        // Holosun HS507K — 2 MOA center dot + 32 MOA ring, 1× red dot.
        ReticlePreset(
            vendor = "Holosun", model = "507K", version = "2 MOA dot / 32 MOA ring",
            ReticleUnit.MOA, 16.0, 1.0, 20.0,
            ReticleStyle.HOLOSUN_507K
        ),
        // Holosun HS507K — 32 MOA ring only, no dot.
        ReticlePreset(
            vendor = "Holosun", model = "507K", version = "32 MOA ring only",
            ReticleUnit.MOA, 16.0, 0.0, 20.0,
            ReticleStyle.HOLOSUN_507K
        ),
        // ── Kahles ───────────────────────────────────────────────────────────────
        // Kahles SKMR (K525i 5-25x56) — first focal plane, mils: 0.2 mil ticks, a 0.1 mil section
        // between 3 and 4 mil on every arm, heavy bars 16 mil apart. Measured from Kahles'
        // dimensioned drawing — see drawKahlesSkmr(). majorSpacing = whole-mil hashes,
        // minorSpacing = tick pitch, postStart = heavy bars.
        ReticlePreset(
            vendor = "Kahles", model = "SKMR", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 9.0,
            ReticleStyle.KAHLES_SKMR,
            postStart = 8.0
        ),
        // ── Leupold ──────────────────────────────────────────────────────────────
        // Leupold Boone & Crockett — plex posts with two wedge-shaped holdover bars, a tick and the
        // bottom post tip as hold points (Leupold's Ballistic Aiming System). SFP, valid at the
        // highest power; Leupold's reticle page lists it on the VX-3HD 4.5-14x40 CDS-ZL and the
        // VX-5HD 3-15x44 CDS-ZL2. Spec sheet leupold.com/media/manuals/boone_crockett.pdf — see
        // drawLeupoldBooneCrockett(). holdoverMarks = bars, tick, post tip; windageMarks = their
        // half-widths; postStart = side and top post tips (measured, not dimensioned).
        ReticlePreset(
            vendor = "Leupold", model = "Boone & Crockett", version = "MOA, SFP — VX-3HD 4.5-14x40",
            ReticleUnit.MOA, 0.7, 0.2, 11.0,
            ReticleStyle.LEUPOLD_BOONE_CROCKETT,
            holdoverMarks = listOf(2.2, 4.8, 6.3, 7.8),
            windageMarks  = listOf(2.2, 3.0, 0.23),
            postStart     = 2.5,
            sfpMagnification = 14.0,
            sfpMinMagnification = 4.5
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Boone & Crockett", version = "MOA, SFP — VX-5HD 3-15x44",
            ReticleUnit.MOA, 0.7, 0.2, 11.0,
            ReticleStyle.LEUPOLD_BOONE_CROCKETT,
            holdoverMarks = listOf(2.2, 4.8, 6.3, 7.8),
            windageMarks  = listOf(2.2, 3.0, 0.23),
            postStart     = 2.5,
            sfpMagnification = 15.0,
            sfpMinMagnification = 3.0
        ),
        // Leupold Duplex — the plain hunting reticle: a thin crosshair between four posts that
        // taper to it. SFP; Leupold's spec sheet (leupold.com/media/binaryanvil/reticle/Duplex.pdf,
        // ©2021) lists, per scope and at its highest power, a = heavy line, b = thin line and
        // c = the thin opening from post tip to post tip, so there is one preset per scope:
        // majorSpacing = a, minorSpacing = b, postStart = c / 2 (the hold point a post tip gives).
        // The sheet's rows are named by magnification range only ("3-9x"), as the versions are.
        // vertExtent is a close-up, about four times the centre-to-tip distance — the real field
        // is far wider (a 3-9x40 shows about 78 MOA either side of centre at 9×).
        ReticlePreset(
            vendor = "Leupold", model = "Duplex", version = "MOA, SFP — VX-Freedom 2-7x",
            ReticleUnit.MOA, 1.0, 0.3, 15.0,
            ReticleStyle.LEUPOLD_DUPLEX,
            postStart = 7.6 / 2,
            sfpMagnification = 7.0,
            sfpMinMagnification = 2.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Duplex", version = "MOA, SFP — VX-Freedom 3-9x",
            ReticleUnit.MOA, 0.8, 0.3, 12.0,
            ReticleStyle.LEUPOLD_DUPLEX,
            postStart = 5.9 / 2,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Duplex", version = "MOA, SFP — VX-Freedom 4-12x",
            ReticleUnit.MOA, 0.6, 0.2, 9.0,
            ReticleStyle.LEUPOLD_DUPLEX,
            postStart = 4.4 / 2,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Duplex", version = "MOA, SFP — VX-3HD 3.5-10x",
            ReticleUnit.MOA, 0.7, 0.2, 10.0,
            ReticleStyle.LEUPOLD_DUPLEX,
            postStart = 5.1 / 2,
            sfpMagnification = 10.0,
            sfpMinMagnification = 3.5
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Duplex", version = "MOA, SFP — VX-3HD 4.5-14x",
            ReticleUnit.MOA, 0.5, 0.2, 10.0,
            ReticleStyle.LEUPOLD_DUPLEX,
            postStart = 5.3 / 2,
            sfpMagnification = 14.0,
            sfpMinMagnification = 4.5
        ),
        // Leupold Hunt-Plex (VX-Freedom) — wedge posts on the left, right and bottom, a plain thin
        // line to the top. SFP; spec sheet leupold.com/media/binaryanvil/reticle/Hunt-Plex.pdf
        // (©2024), values at the highest power: majorSpacing = a (heavy line), minorSpacing = b
        // (thin line), postStart = c / 2 (c = left post tip to right post tip). The bottom post's
        // tip is not dimensioned; the sheet draws it as far from the centre as the side ones.
        ReticlePreset(
            vendor = "Leupold", model = "Hunt-Plex", version = "MOA, SFP — VX-Freedom 2-7x",
            ReticleUnit.MOA, 2.3, 0.4, 26.0,
            ReticleStyle.LEUPOLD_HUNT_PLEX,
            postStart = 19.8 / 2,
            sfpMagnification = 7.0,
            sfpMinMagnification = 2.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Hunt-Plex", version = "MOA, SFP — VX-Freedom 3-9x",
            ReticleUnit.MOA, 1.7, 0.3, 20.0,
            ReticleStyle.LEUPOLD_HUNT_PLEX,
            postStart = 15.0 / 2,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Hunt-Plex", version = "MOA, SFP — VX-Freedom 4-12x",
            ReticleUnit.MOA, 1.3, 0.3, 15.0,
            ReticleStyle.LEUPOLD_HUNT_PLEX,
            postStart = 11.6 / 2,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        // Leupold VX-Freedom 1.5-4x20 SFP — MOA-Ring reticle.
        // Large 40 MOA diameter ring for fast close-range target acquisition.
        // Thin crosshair with 3.4 MOA center circle; fine BDC ticks at 5 MOA spacing
        // from 5–35 MOA; tapered heavy post begins at 40 MOA (4.5 MOA wide → 8.9 MOA wide).
        // Lead/windage markers at ±6.5 MOA and ±13.0 MOA on H arm.
        // SFP: all subtensions valid at 4× (max) magnification only.
        // Source: Leupold MOA-Ring reticle diagram (leupold.com, 2021).
        ReticlePreset(
            vendor = "Leupold", model = "MOA-Ring", version = "MOA, SFP",
            ReticleUnit.MOA, 20.0, 1.7, 55.0,
            ReticleStyle.RING_BDC,
            holdoverMarks = listOf(5.0, 10.0, 15.0, 20.0, 25.0, 30.0, 35.0),
            windageMarks  = listOf(6.5, 13.0),
            postStart     = 40.0,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.5
        ),
        // Leupold FFP TMR (MK) — Tactical Milling Reticle of the Mark 5HD (3.6-18x44, 5-25x56,
        // 7-35x56, 2-10x30) and Mark 4HD FFP scopes; first focal plane, mils. Measured from the
        // detail drawings of Leupold's spec sheet FFP_TMR_MK_v2.pdf — see drawLeupoldTmr().
        // majorSpacing = whole-mil hashes, minorSpacing = hash pitch. vertExtent shows the fine and
        // medium sections and where the heavy lines begin; the reticle itself runs to 30 mil.
        ReticlePreset(
            vendor = "Leupold", model = "TMR", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.5, 11.0,
            ReticleStyle.LEUPOLD_TMR
        ),
        // Leupold Tri-MOA (VX-Freedom) — 1 MOA hashes to 9 MOA on the left, right and bottom
        // stadia (2 MOA long at 5, 1 MOA otherwise), 1 MOA heavy posts from 10 MOA on all four,
        // 0.2 MOA lines. SFP; the spec sheet (leupold.com/media/binaryanvil/reticle/
        // Tri-MOA_VX-Freedom_174767_1_.pdf) gives one set of MOA values for the 3-9x40, 4-12x40
        // and 6-18x40, each at its own highest power — hence a preset per scope, differing only
        // in calibrated magnification. majorSpacing = long-hash interval, minorSpacing = hash
        // pitch, postStart = start of the heavy posts. vertExtent is a close-up of the sheet's
        // 75 MOA full view.
        ReticlePreset(
            vendor = "Leupold", model = "Tri-MOA", version = "MOA, SFP — VX-Freedom 3-9x40",
            ReticleUnit.MOA, 5.0, 1.0, 13.0,
            ReticleStyle.LEUPOLD_TRI_MOA,
            postStart = 10.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Tri-MOA", version = "MOA, SFP — VX-Freedom 4-12x40",
            ReticleUnit.MOA, 5.0, 1.0, 13.0,
            ReticleStyle.LEUPOLD_TRI_MOA,
            postStart = 10.0,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Tri-MOA", version = "MOA, SFP — VX-Freedom 6-18x40",
            ReticleUnit.MOA, 5.0, 1.0, 13.0,
            ReticleStyle.LEUPOLD_TRI_MOA,
            postStart = 10.0,
            sfpMagnification = 18.0,
            sfpMinMagnification = 6.0
        ),
        // Leupold Wind-Plex — wind hashes on the horizontal stadia only: every 1 MOA out to
        // 10 MOA, 2 MOA tall at 5 and at 10 (where the heavy post begins), 1 MOA otherwise;
        // 1 MOA heavy posts from 10 MOA on all four arms, 0.2 MOA lines. SFP, values at the
        // highest power; spec sheet leupold.com/media/binaryanvil/reticle/
        // Wind-Plex_Reticle_Spec_Sheet.pdf (©2021, headed "VX-5HD, VX-3HD"). Field meanings as
        // for the Tri-MOA.
        ReticlePreset(
            vendor = "Leupold", model = "Wind-Plex", version = "MOA, SFP — VX-3HD 4.5-14x40",
            ReticleUnit.MOA, 5.0, 1.0, 13.0,
            ReticleStyle.LEUPOLD_WIND_PLEX,
            postStart = 10.0,
            sfpMagnification = 14.0,
            sfpMinMagnification = 4.5
        ),
        ReticlePreset(
            vendor = "Leupold", model = "Wind-Plex", version = "MOA, SFP — VX-5HD 3-15x44",
            ReticleUnit.MOA, 5.0, 1.0, 13.0,
            ReticleStyle.LEUPOLD_WIND_PLEX,
            postStart = 10.0,
            sfpMagnification = 15.0,
            sfpMinMagnification = 3.0
        ),
        // ── Nightforce ───────────────────────────────────────────────────────────
        // Nightforce MIL-C (FFP; ATACR 4-16x42 / 4-20x50 / 5-25x56 / 7-35x56 F1, NX8 2.5-20x50 /
        // 4-32x50 F1, NX6 F1) — 0.2 mil hash crosshair numbered at every mil, with a ranging scale
        // below right of centre. Measured from Nightforce's MIL-C reticle sheet (2026) — see
        // drawNightforceMilC(). majorSpacing = numbered interval, minorSpacing = tick pitch,
        // postStart = tips of the side posts. Only line thickness differs between scopes.
        ReticlePreset(
            vendor = "Nightforce", model = "MIL-C", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 9.0,
            ReticleStyle.NIGHTFORCE_MIL_C,
            postStart = 5.2
        ),
        // Nightforce MIL-R — floating 1 mil centre cross and dashed stadia with hashes at whole
        // and half mils, the last mil of each scale in fine ticks, and a ranging scale below right
        // of centre. Measured from Nightforce's MIL-R reticle sheet (2016) — see
        // drawNightforceMilR(). holdoverMarks[0] = length of the lower scale (15 mil on the F1
        // scopes; 5 on the ATACR 5-25x56 SFP and NXS 5.5-22x), windageMarks = whole-mil and
        // half-mil hash lengths (0.8 / 0.4 mil F1, 0.6 / 0.2 SFP), postStart = tips of the side
        // posts. SFP calibration is the highest power (Nightforce's reticle manual: "5.5-22x @
        // 22x"). The NXS 3.5-15x has a 10 mil version the sheet lists but does not draw — no preset.
        ReticlePreset(
            vendor = "Nightforce", model = "MIL-R", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.5, 11.0,
            ReticleStyle.NIGHTFORCE_MIL_R,
            holdoverMarks = listOf(15.0),
            windageMarks  = listOf(0.8, 0.4),
            postStart     = 5.2
        ),
        ReticlePreset(
            vendor = "Nightforce", model = "MIL-R", version = "MIL, SFP — ATACR 5-25x56",
            ReticleUnit.MIL, 1.0, 0.5, 7.2,
            ReticleStyle.NIGHTFORCE_MIL_R,
            holdoverMarks = listOf(5.0),
            windageMarks  = listOf(0.6, 0.2),
            postStart     = 5.2,
            sfpMagnification = 25.0,
            sfpMinMagnification = 5.0
        ),
        ReticlePreset(
            vendor = "Nightforce", model = "MIL-R", version = "MIL, SFP — NXS 5.5-22x",
            ReticleUnit.MIL, 1.0, 0.5, 7.2,
            ReticleStyle.NIGHTFORCE_MIL_R,
            holdoverMarks = listOf(5.0),
            windageMarks  = listOf(0.6, 0.2),
            postStart     = 5.2,
            sfpMagnification = 22.0,
            sfpMinMagnification = 5.5
        ),
        // Nightforce MIL-XT (FFP; ATACR 4-16x42 / 4-20x50 / 5-25x56 / 7-35x56 F1, NX8 2.5-20x50 /
        // 4-32x50 F1, NX6 F1) — the MIL-C's 0.2 mil stadia with a dot tree below it. Measured from
        // Nightforce's MIL-XT reticle sheet (2026) — see drawNightforceMilXt(). majorSpacing =
        // numbered interval, minorSpacing = tick and dot pitch. Only line thickness differs
        // between scopes. vertExtent shows the tree to row 10; the sheet shows it to row 12.
        ReticlePreset(
            vendor = "Nightforce", model = "MIL-XT", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 10.6,
            ReticleStyle.NIGHTFORCE_MIL_XT
        ),
        // Nightforce MOAR — floating 2 × 2 MOA centre cross, 1 MOA hashes numbered at the 10s,
        // 20 MOA of windage scale either side and 30 MOA of elevation scale below (20 MOA on the
        // 5-25x56 ATACR, F1 and SFP); see drawNightforceMoar(). Sources: Nightforce's reticle sheets
        // MOAR-Reticle-Sheet-2026.pdf (SFP: per-model rows named by top power; the 2011 reticle
        // manual states the calibration, "2.5-10x @ 10x, 3.5-15x @ 15x") and NFO_MOAR_F1_20170620.pdf
        // (FFP: 20 MOA scale on the ATACR 5-25x56 F1 and B.E.A.S.T., 30 MOA on the ATACR 4-16x42 F1
        // and SHV 4-14x50 F1). majorSpacing = numbered interval, minorSpacing = hash pitch,
        // postStart = end of the windage scale, holdoverMarks[0] = end of the elevation scale,
        // windageMarks[0] = post thickness (1.72 MOA; 0.75 on the NXS 2.5-10x).
        ReticlePreset(
            vendor = "Nightforce", model = "MOAR", version = "MOA, FFP — 30 MOA scale",
            ReticleUnit.MOA, 10.0, 1.0, 34.0,
            ReticleStyle.NIGHTFORCE_MOAR,
            holdoverMarks = listOf(30.0),
            windageMarks  = listOf(1.72),
            postStart     = 20.0
        ),
        ReticlePreset(
            vendor = "Nightforce", model = "MOAR", version = "MOA, FFP — 20 MOA scale",
            ReticleUnit.MOA, 10.0, 1.0, 26.0,
            ReticleStyle.NIGHTFORCE_MOAR,
            holdoverMarks = listOf(20.0),
            windageMarks  = listOf(1.72),
            postStart     = 20.0
        ),
        ReticlePreset(
            vendor = "Nightforce", model = "MOAR", version = "MOA, SFP — NXS 2.5-10x42",
            ReticleUnit.MOA, 10.0, 1.0, 34.0,
            ReticleStyle.NIGHTFORCE_MOAR,
            holdoverMarks = listOf(30.0),
            windageMarks  = listOf(0.75),
            postStart     = 20.0,
            sfpMagnification = 10.0,
            sfpMinMagnification = 2.5
        ),
        ReticlePreset(
            vendor = "Nightforce", model = "MOAR", version = "MOA, SFP — NXS 3.5-15x50",
            ReticleUnit.MOA, 10.0, 1.0, 34.0,
            ReticleStyle.NIGHTFORCE_MOAR,
            holdoverMarks = listOf(30.0),
            windageMarks  = listOf(1.72),
            postStart     = 20.0,
            sfpMagnification = 15.0,
            sfpMinMagnification = 3.5
        ),
        ReticlePreset(
            vendor = "Nightforce", model = "MOAR", version = "MOA, SFP — ATACR 5-25x56",
            ReticleUnit.MOA, 10.0, 1.0, 26.0,
            ReticleStyle.NIGHTFORCE_MOAR,
            holdoverMarks = listOf(20.0),
            windageMarks  = listOf(1.72),
            postStart     = 20.0,
            sfpMagnification = 25.0,
            sfpMinMagnification = 5.0
        ),
        // ── Nikon ────────────────────────────────────────────────────────────────
        // Nikon's riflescope manuals (download.nikonimglib.com) tabulate each reticle in inches at
        // 100 yd, per scope, at its lowest and highest magnification. The presets take the highest
        // power's column — where Nikon says the BDC distances apply — converted to MOA
        // (1 MOA = 1.047 in at 100 yd).
        //
        // Standard BDC, the open-circle reticle — see drawNikonBdc(). The circles and the bottom
        // post are the same on every scope at its own top power (thin line 0.25 in, circles
        // 1.50 / 2.00 in inside / outside diameter centred 2.00, 4.50, 7.00 and 11.00 in below the
        // crosshair, post tip at 15.00 in, posts 1.00 in wide); only the opening between the side
        // posts differs: 8.00 in on the 3-9x40/50, 6.00 on the 4-12x40, 10.00 on the 2-7x32 and
        // 4.00 on the 4-16x42/50 (Buckmasters II 816C, PROSTAFF P3 881C, P5 883C, PROSTAFF 7 822C).
        // Nikon's loads: about 2800 fps zeroed at 100 yd → circles 200 / 300 / 400 / 500 yd; about
        // 3000 fps zeroed at 200 yd → 300 / 400 / 500 / 600 yd.
        ReticlePreset(      // B 10.00 in
            vendor = "Nikon", model = "BDC", version = "MOA, SFP — 2-7x32",
            ReticleUnit.MOA, 0.955, 0.239, 17.5,
            ReticleStyle.NIKON_BDC,
            holdoverMarks = listOf(1.91, 4.297, 6.684, 10.504, 14.324),
            windageMarks  = listOf(0.716, 0.955),
            postStart     = 4.775,
            sfpMagnification = 7.0,
            sfpMinMagnification = 2.0
        ),
        ReticlePreset(      // B 8.00 in
            vendor = "Nikon", model = "BDC", version = "MOA, SFP — 3-9x40",
            ReticleUnit.MOA, 0.955, 0.239, 17.5,
            ReticleStyle.NIKON_BDC,
            holdoverMarks = listOf(1.91, 4.297, 6.684, 10.504, 14.324),
            windageMarks  = listOf(0.716, 0.955),
            postStart     = 3.82,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(      // B 6.00 in
            vendor = "Nikon", model = "BDC", version = "MOA, SFP — 4-12x40",
            ReticleUnit.MOA, 0.955, 0.239, 17.5,
            ReticleStyle.NIKON_BDC,
            holdoverMarks = listOf(1.91, 4.297, 6.684, 10.504, 14.324),
            windageMarks  = listOf(0.716, 0.955),
            postStart     = 2.865,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(      // B 4.00 in
            vendor = "Nikon", model = "BDC", version = "MOA, SFP — 4-16x42",
            ReticleUnit.MOA, 0.955, 0.239, 17.5,
            ReticleStyle.NIKON_BDC,
            holdoverMarks = listOf(1.91, 4.297, 6.684, 10.504, 14.324),
            windageMarks  = listOf(0.716, 0.955),
            postStart     = 1.91,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        // BDC 600 (P-TACTICAL .223 3-9x40 and 4-12x40 — identical tables, each at its top power;
        // manual 857C pp.6-7): small open circles at 200 / 300 / 400 / 500 / 600 yd (1.50, 3.75,
        // 6.50, 10.25, 14.75 in) and hash marks at the 50 yd steps between them (2.50, 5.00, 8.25,
        // 12.50 in), post tip at 17.00 in, side posts 8.00 in apart. Nikon's load: .223 Rem 55 gr
        // polymer tip at 3240 fps, 100 yd zero. windageMarks = circle inner / outer radius, hash
        // half-width, then the hash depths.
        ReticlePreset(
            vendor = "Nikon", model = "BDC 600", version = "MOA, SFP — P-TACTICAL .223 3-9x40",
            ReticleUnit.MOA, 0.955, 0.239, 19.0,
            ReticleStyle.NIKON_BDC,
            holdoverMarks = listOf(1.432, 3.581, 6.207, 9.788, 14.085, 16.234),
            windageMarks  = listOf(0.239, 0.477, 0.358, 2.387, 4.775, 7.878, 11.937),
            postStart     = 3.82,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Nikon", model = "BDC 600", version = "MOA, SFP — P-TACTICAL .223 4-12x40",
            ReticleUnit.MOA, 0.955, 0.239, 19.0,
            ReticleStyle.NIKON_BDC,
            holdoverMarks = listOf(1.432, 3.581, 6.207, 9.788, 14.085, 16.234),
            windageMarks  = listOf(0.239, 0.477, 0.358, 2.387, 4.775, 7.878, 11.937),
            postStart     = 3.82,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        // Nikoplex (Duplex) — four posts with chamfered tips; A = post, B = thin line, C = opening
        // between the side posts, per scope (PROSTAFF P3 manual 881C p.8). majorSpacing = A,
        // minorSpacing = B, postStart = C / 2; vertExtent is a close-up.
        ReticlePreset(      // A 0.86 in, B 0.22 in, C 7.92 in
            vendor = "Nikon", model = "Nikoplex", version = "MOA, SFP — PROSTAFF P3 3-9x40",
            ReticleUnit.MOA, 0.821, 0.21, 11.5,
            ReticleStyle.NIKON_NIKOPLEX,
            postStart = 3.782,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(      // A 0.65 in, B 0.17 in, C 5.94 in
            vendor = "Nikon", model = "Nikoplex", version = "MOA, SFP — PROSTAFF P3 4-12x40",
            ReticleUnit.MOA, 0.621, 0.162, 8.5,
            ReticleStyle.NIKON_NIKOPLEX,
            postStart = 2.836,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        // ── Primary Arms ─────────────────────────────────────────────────────────
        // Primary Arms GLx 2X Prism (PA-GLX-2XP-ACSS-5.56) — ACSS CQB-M5 5.56/.308/5.45 reticle.
        // Fixed 2× etched prism — subtensions always accurate.
        // Primary Arms publishes no MOA table for this reticle; every value is measured from
        // the vector artwork in the "2X Prism Reticle Manual ACSS-CQB-M5-5.56/.308/5.45x39"
        // (linked from the product page), p.5. Scale: the ranging bars are 18" wide at
        // 300/400/500 yd — all three give the same 3.197 pt/MOA, and the 5'10" (22.28 MOA)
        // bar spacing, the 6"-at-200 yd chevron width and the 6"-at-400/500 yd dot diameters
        // all agree with it to three figures.
        // Zero is the chevron tip (5.56: 50/200 yd). Horseshoe: 12.14 MOA inner / 16.60 MOA
        // outer radius (outer edge = 8.6 mph lead), open over the bottom 90°. Chevron 2.86 MOA
        // wide; leg bottoms (the 300 yd hold) 1.95 MOA below the tip. BDC dots at 5.0 and
        // 8.6 MOA (400/500 yd). Non-illuminated ranging bars at 20.0/25.6/28.9 MOA with the
        // "range upwards from here" base bar at 42.3 MOA — the base bar lies outside the
        // drawn view (vertExtent 31) so the horseshoe and BDC holds stay legible.
        // majorSpacing = horseshoe centerline radius, minorSpacing = chevron half-width,
        // holdoverMarks = BDC dot depths, windageMarks = BDC dot radii (same index).
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS CQB-M5 5.56", version = "MOA, 2×",
            ReticleUnit.MOA, 14.37, 1.43, 31.0,
            ReticleStyle.PA_ACSS_CQB_M5,
            holdoverMarks = listOf(5.0, 8.6),
            windageMarks  = listOf(0.715, 0.573)
        ),
        // Primary Arms SLx 1-6x24 SFP Gen IV — ACSS Nova 5.56/.308 (fibre-dot BDC, yards). SFP, holds
        // true at 6× only. No published subtensions: measured from the reticle manual's vector
        // drawing and scaled by the 18 in ranging stadia — see drawPaAcssNova(). holdoverMarks =
        // the 300 / 400 / 500 / 600 yd stadia (centre dot = 50 / 200 yd zero), windageMarks = their
        // half-widths, postStart = side and top post tips. The Nova on other scopes (1-10x28,
        // 2-12x40, PLxC 1-8x24) has its own manuals and is not assumed to be this etching.
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS Nova 5.56", version = "MOA, SFP — SLx 1-6x24",
            ReticleUnit.MOA, 1.5, 0.63, 22.0,
            ReticleStyle.PA_ACSS_NOVA,
            holdoverMarks = listOf(3.21, 5.97, 9.62, 14.12),
            windageMarks  = listOf(2.865, 2.15, 1.72, 1.43),
            postStart     = 17.13,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // Primary Arms SLx 3x MicroPrism — ACSS Raptor 5.56 / 5.45 / .308, yard version (fixed 3×, so
        // always true). No published subtensions: measured from the vector artwork of Primary
        // Arms' reticle manual and scaled by the 18 in auto-ranging marks — see drawPaAcssRaptor().
        // majorSpacing = horseshoe centreline radius, minorSpacing = chevron base half-width
        // (18 in at 300 yd), holdoverMarks = the 400 / 500 / 600 yd hashes below the chevron tip
        // (the 100 yd zero), windageMarks = their half-widths (18 in at each range). Other scopes'
        // Raptor reticles are different drawings (the 1-6x FFP and the G2 have presets of their own).
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS Raptor 5.56", version = "MOA, 3×",
            ReticleUnit.MOA, 15.39, 2.85, 19.0,
            ReticleStyle.PA_ACSS_RAPTOR,
            holdoverMarks = listOf(5.96, 9.62, 14.15),
            windageMarks  = listOf(2.15, 1.72, 1.43)
        ),
        // The same chevron, stadia and wind dots in the SLx 1-6x24 FFP Gen III (first focal plane),
        // inside a larger, thicker horseshoe — measured from that scope's manual the same way; see
        // drawPaAcssRaptor(). postStart = the horseshoe band's thickness.
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS Raptor 5.56", version = "MOA, FFP — SLx 1-6x24",
            ReticleUnit.MOA, 15.89, 2.88, 20.0,
            ReticleStyle.PA_ACSS_RAPTOR,
            holdoverMarks = listOf(5.96, 9.62, 14.11),
            windageMarks  = listOf(2.15, 1.72, 1.43),
            postStart     = 4.03
        ),
        // Primary Arms SLx 3x MicroPrism — ACSS Griffin X MIL (fixed 3×, mils): chevron, horseshoe
        // and a 10 mil dot grid. No published subtensions: measured from the reticle manual's
        // vector drawing, scaled by its own 1 mil grid — see drawPaAcssGriffinXMil(). majorSpacing
        // = horseshoe centreline radius, minorSpacing = chevron half-width.
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS Griffin X MIL", version = "MIL, 3×",
            ReticleUnit.MIL, 4.95, 0.82, 11.0,
            ReticleStyle.PA_ACSS_GRIFFIN_X_MIL
        ),
        // Primary Arms PLxC 1-8x24 FFP — ACSS Raptor 5.56/.308 Y G2 (first focal plane; a yard BDC to
        // 800 yd on a reticle otherwise laid out in mils). No published subtensions: measured from
        // the vector drawings of the reticle manual and scaled by the 1 mil pitch of its ranging
        // ladders — see drawPaAcssRaptorG2(). majorSpacing = horseshoe centreline radius,
        // minorSpacing = chevron half-width, holdoverMarks = the 400–800 yd hashes below the chevron
        // tip (the 100 yd aiming point), windageMarks = their half-widths (18 in at each range),
        // postStart = inner end of the heavy side bars. vertExtent is a close-up: the 8× field is
        // about 24 mil in radius.
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS Raptor 5.56 G2", version = "MIL, FFP",
            ReticleUnit.MIL, 1.094, 0.185, 12.5,
            ReticleStyle.PA_ACSS_RAPTOR_G2,
            holdoverMarks = listOf(1.74, 2.81, 4.12, 5.56, 7.37),
            windageMarks  = listOf(0.625, 0.5, 0.415, 0.355, 0.31),
            postStart     = 12.0
        ),
        // Primary Arms PLxC 1-8x24 FFP — ACSS Griffin MIL G2 (first focal plane, mils): chevron,
        // horseshoe, mil-scaled stadia with ranging bars and a 14 mil dot grid. Measured from the
        // reticle manual's vector drawings, scaled by the stadia's own half-mil hashes — see
        // drawPaAcssGriffinMilG2(). majorSpacing = horseshoe centreline radius, minorSpacing =
        // chevron half-width, postStart = inner end of the heavy side bars.
        ReticlePreset(
            vendor = "Primary Arms", model = "ACSS Griffin MIL G2", version = "MIL, FFP",
            ReticleUnit.MIL, 1.125, 0.147, 16.2,
            ReticleStyle.PA_ACSS_GRIFFIN_MIL_G2,
            postStart = 10.0
        ),
        // ── Schmidt & Bender ─────────────────────────────────────────────────────
        // Schmidt & Bender P4FL as on the 5-25x56 PM II (and the 5-45x56 PM II High Power, whose
        // sheet is identical) — first focal plane, mrad. From S&B's reticle data sheet — see
        // drawSbP4fl(). S&B publishes a sheet per scope and the P4FL's values differ between
        // them, so the version names the scope. majorSpacing = whole-mrad hashes, minorSpacing =
        // hash pitch, postStart = side and top posts.
        ReticlePreset(
            vendor = "Schmidt & Bender", model = "P4FL", version = "MIL, FFP — PM II 5-25x56",
            ReticleUnit.MIL, 1.0, 0.5, 13.0,
            ReticleStyle.SB_P4FL,
            postStart = 5.0
        ),
        // ── SIG Sauer ────────────────────────────────────────────────────────────
        // SIG Sauer Tango SPR 1-4×24 SFP — BDC1 reticle. SFP, valid at 4× only.
        // Thick H posts at ±10 MOA (2 MOA wide, 1.5 MOA half-height); thin crosshair
        // with 0.25 MOA ticks; holdover marks at 3.75/6.50/9.50/14.50 MOA. Re-verified
        // exact match against the manual diagram.
        // Source: SIG Sauer Tango-SPR owner's manual (25SIG3843_TANGO-SPR_Manual_7405579-01_R11.pdf), p.16.
        ReticlePreset(
            vendor = "SIG Sauer", model = "BDC1", version = "MOA, SFP",
            ReticleUnit.MOA, 0.0, 0.0, 17.0,
            ReticleStyle.BDC,
            holdoverMarks = listOf(3.75, 6.50, 9.50, 14.50),
            windageMarks  = listOf(2.0, 4.0, 6.0, 8.0),
            postStart     = 10.0,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        // SIG Sauer Tango SPR 1-4×24 SFP — FL-4 reticle. SFP, valid at 4× only.
        // Main crosshair is thin; lower BDC stadia are at 2.86/3.44/4.30/5.73 MOA
        // with 0.75 MOA half-widths; horizontal reference triangles are at
        // ±3.13/±5.95 MOA, plain hashes at ±9.37/±13.48 MOA (9.37 was missing from
        // an earlier session's implementation — confirmed present via a 400 DPI
        // re-render of the manual page; re-verify pixel positions if this style is
        // touched again).
        // Lower post is 20.22 MOA tall with a 15° included tip angle.
        // Open outlines in the source diagram are dimensional callouts, not reticle artwork.
        // Source: SIG Sauer Tango-SPR owner's manual (25SIG3843_TANGO-SPR_Manual_7405579-01_R11.pdf), p.17.
        ReticlePreset(
            vendor = "SIG Sauer", model = "FL-4", version = "MOA, SFP",
            ReticleUnit.MOA, 12.24, 6.12, 22.68,
            ReticleStyle.SIG_FL4,
            holdoverMarks = listOf(2.86, 3.44, 4.30, 5.73),
            windageMarks  = listOf(13.48),
            postStart     = 2.20,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        // SIG Sauer Tango-MSR 5-30×56 FFP — MRAD Milling 2.0 reticle. FFP, all mags.
        // Fine ladder crosshair: 0.2 MRAD minor ticks, numbered every 2 MRAD; short
        // top post (4 MRAD); thin vertical drop-lines from each major windage tick down
        // to 14 MRAD (no horizontal rungs); thick outer posts beyond ±14 MRAD.
        // Dedicated SIG_MRAD_MILLING drawing style — see drawReticleSection().
        // Source: SIG Sauer TANGO-MSR Operator's Manual, p.28 (7404914-01 R00).
        ReticlePreset(
            vendor = "SIG Sauer", model = "Milling 2.0", version = "MRAD, FFP",
            ReticleUnit.MIL, 2.0, 0.2, 16.0,
            ReticleStyle.SIG_MRAD_MILLING,
            postStart = 14.0
        ),
        // SIG Sauer Tango-MSR 5-30×56 FFP — MOA Milling 2.0 reticle. FFP, all mags.
        // Plain 4-way ladder/comb crosshair (no drop-lines/mesh, distinct from the MRAD
        // version): 0.5 MOA minor ticks, numbered every 2 MOA; short 10 MOA top post,
        // long 32 MOA bottom post (both hardcoded in the drawing to match the manual
        // diagram); thick outer posts beyond ±30 MOA / 32 MOA below center.
        // Dedicated SIG_MOA_MILLING drawing style — see drawReticleSection().
        // Source: SIG Sauer TANGO-MSR Operator's Manual, p.30 (7404914-01 R00).
        ReticlePreset(
            vendor = "SIG Sauer", model = "Milling 2.0", version = "MOA, FFP",
            ReticleUnit.MOA, 2.0, 0.5, 36.0,
            ReticleStyle.SIG_MOA_MILLING,
            postStart = 30.0
        ),
        // SIG Sauer BDC6 (Tango-MSR 1-6x24) — SFP, "values listed are in MOA at maximum
        // magnification" (6×). Source: TANGO-MSR owner's manual 7402825-01 R10, p.13
        // (sigsauer.com/media/sigsauer/resources/) — see drawSigBdc6(). majorSpacing = horseshoe
        // centreline radius (printed diameter 10.83), minorSpacing = centre dot radius (∅ 1.0),
        // holdoverMarks = the six BDC rows as printed, windageMarks = each row's bar half-width
        // measured from the drawing (18 in at 300, 400 … 800 yd comes to 2.87 / 2.15 / 1.72 /
        // 1.43 / 1.23 / 1.07; the drawn bars are a line's thickness wider). vertExtent shows
        // every row and the three pairs of triangles.
        ReticlePreset(
            vendor = "SIG Sauer", model = "BDC6", version = "MOA, SFP",
            ReticleUnit.MOA, 5.415, 0.5, 33.0,
            ReticleStyle.SIG_BDC6,
            holdoverMarks = listOf(5.04, 8.84, 13.45, 17.28, 22.61, 28.69),
            windageMarks  = listOf(2.9, 2.2, 1.77, 1.475, 1.27, 1.1),
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // SIG Sauer Ballistic Circle Dot (ROMEO8, ROMEO4T-PRO / ROMEO4XT-PRO; 1×). Sizes as the
        // manuals state them: 2 MOA centre dot, 65 MOA circle, 1 MOA holdover dots 5, 9 and
        // 15 MOA below centre (ROMEO4XT-PRO manual 7403547-01 p.12, ROMEO8 manual 7401163).
        ReticlePreset(
            vendor = "SIG Sauer", model = "Ballistic Circle Dot", version = "2 MOA dot / 65 MOA circle",
            ReticleUnit.MOA, 32.5, 1.0, 40.0,
            ReticleStyle.SIG_BALLISTIC_CIRCLE_DOT,
            holdoverMarks = listOf(5.0, 9.0, 15.0),
            windageMarks  = listOf(0.5)
        ),
        // SIG Sauer ROMEO5 — plain 2 MOA dot ("Dot Size 2 MOA", ROMEO5 manual 7400226-01).
        ReticlePreset(
            vendor = "SIG Sauer", model = "ROMEO5", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        // ── Steiner ──────────────────────────────────────────────────────────────
        // Steiner SCR (Special Competition Reticle; T5Xi / M5Xi 5-25x56 and 3-15x50, P4Xi 4-16x56)
        // — first focal plane, mils. Measured from the vector artwork of Steiner's reticle guide —
        // see drawScrMil(). majorSpacing = whole-mil hashes, minorSpacing = windage tick pitch.
        // Only line thickness differs between the 5-25x and 3-15x columns of Steiner's table.
        ReticlePreset(
            vendor = "Steiner", model = "SCR", version = "MIL, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 11.5,
            ReticleStyle.SCR_MIL
        ),
        // ── Trijicon ─────────────────────────────────────────────────────────────
        // Trijicon ACOG TA31 4×32 — Donut BDC reticle (5.56mm/.223 Rem, 100m zero).
        // Fixed 4× — subtensions always accurate. Top of donut ring = POA at 100m.
        // Donut ring radius ≈ 2.0 MOA; center dot radius ≈ 0.3 MOA.
        // BDC stadia below for 400–800m; widths derived from 19" ranging:
        //   ±2.08 / ±1.66 / ±1.39 / ±1.19 / ±1.04 MOA at 400/500/600/700/800m.
        // Holdover depths (MOA below center) from M855 trajectory at 100m zero —
        //   approximate; verify against Trijicon subtension card for exact values.
        // Source: Trijicon ACOG Operator's Manual (BAC models), pp.26–28.
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA31 Donut", version = "MOA, 4×",
            ReticleUnit.MOA, 2.0, 0.3, 35.0,
            ReticleStyle.ACOG_DONUT,
            holdoverMarks = listOf(7.2, 11.8, 17.0, 23.5, 31.0)
        ),
        // Trijicon ACOG 4x32 ".223 Chevron Reticle" (TA31F, TA31F-G/-A, the TA31-D chevron models
        // and the LED TA02-D-100391/393 that Trijicon's sheet lists) — fixed 4×. All values in MOA
        // from Trijicon's dimension sheet (223_Chevron_Reticle_Dimensions4x32.pdf); see
        // drawTrijiconAcogChevron(). The chevron tip is the 100 m zero, its 5.5 MOA base is 19 in
        // at 300 m, and the stadia are 19 in wide at 400–800 m. majorSpacing = chevron base
        // half-width, minorSpacing = tip to base, holdoverMarks = stadia, windageMarks = their
        // half-widths.
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA31F .223 Chevron", version = "MOA, 4×",
            ReticleUnit.MOA, 2.75, 4.1, 40.0,
            ReticleStyle.TRIJICON_ACOG_CHEVRON,
            holdoverMarks = listOf(7.8, 12.6, 18.7, 26.4, 35.8),
            windageMarks  = listOf(2.1, 1.65, 1.4, 1.2, 1.05)
        ),
        // Trijicon ACOG 4x32 ".223 Crosshair Reticle" (TA01NSN, TA31-CH, TA02 and the other crosshair
        // models on Trijicon's dimension sheet) — fixed 4×; see drawTrijiconAcogCrosshair(). Centre
        // = 100 m; stadia = 200 / 300 / 400 / 500 m, each 19 in wide at its range; top of the heavy
        // bottom post = 600 m. majorSpacing = heavy bar thickness, minorSpacing = line thickness,
        // postStart = centre to the side bars, holdoverMarks = stadia then the bottom post,
        // windageMarks = stadia half-widths.
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA01NSN .223 Crosshair", version = "MOA, 4×",
            ReticleUnit.MOA, 2.8, 0.4, 24.0,
            ReticleStyle.TRIJICON_ACOG_CROSSHAIR,
            holdoverMarks = listOf(1.7, 4.6, 8.3, 13.0, 18.9),
            windageMarks  = listOf(4.15, 2.75, 2.05, 1.65),
            postStart     = 18.95
        ),
        // Trijicon ACOG 4x32 ".223 Horseshoe/Dot" (TA31H and the other models on Trijicon's sheet)
        // — fixed 4×; see drawTrijiconAcogHorseshoe(). The dot is the 100 m zero, the top of the
        // post in the horseshoe's 5.5 MOA opening the 300 m hold, the stadia 400–800 m.
        // majorSpacing = inside radius of the horseshoe, minorSpacing = dot radius, holdoverMarks
        // = stadia, windageMarks = their half-widths (19 in at each range), postStart = where the
        // mil scale begins (10 mils).
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA31H .223 Horseshoe/Dot", version = "MOA, 4×",
            ReticleUnit.MOA, 5.5, 1.0, 42.0,
            ReticleStyle.TRIJICON_ACOG_HORSESHOE,
            holdoverMarks = listOf(8.3, 13.1, 19.2, 27.1, 37.2),
            windageMarks  = listOf(2.1, 1.65, 1.4, 1.2, 1.05),
            postStart     = 33.8
        ),
        // Trijicon's other ACOG chevron reticles, each from its own dimension sheet — same fields
        // as the .223 chevron above; what else differs (leg thickness, post, line) is in
        // ACOG_CHEVRONS beside drawTrijiconAcogChevron(). The RCO reticles (USMC) have the mil
        // scale either side, from postStart (10 mils = 33.8 MOA).
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA31RCO-A4 Chevron", version = "MOA, 4×",
            ReticleUnit.MOA, 2.75, 4.6, 38.0,
            ReticleStyle.TRIJICON_ACOG_CHEVRON_RCO_A4,
            holdoverMarks = listOf(7.6, 11.6, 16.7, 23.4, 31.9),
            windageMarks  = listOf(2.1, 1.65, 1.4, 1.2, 1.05),
            postStart     = 33.8
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA31RCO-M4 Chevron", version = "MOA, 4×",
            ReticleUnit.MOA, 2.75, 5.3, 42.0,
            ReticleStyle.TRIJICON_ACOG_CHEVRON_RCO_M4,
            holdoverMarks = listOf(8.9, 13.6, 19.6, 27.5, 37.5),
            windageMarks  = listOf(2.1, 1.65, 1.4, 1.2, 1.05),
            postStart     = 33.8
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA31 M193 Chevron", version = "MOA, 4×",
            ReticleUnit.MOA, 2.75, 4.4, 44.0,
            ReticleStyle.TRIJICON_ACOG_CHEVRON_M193,
            holdoverMarks = listOf(8.4, 13.6, 20.5, 29.3, 39.6),
            windageMarks  = listOf(2.1, 1.65, 1.4, 1.2, 1.05)
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA11E .308 Chevron", version = "MOA, 3.5×",
            ReticleUnit.MOA, 2.75, 4.7, 33.0,
            ReticleStyle.TRIJICON_ACOG_CHEVRON_308,
            holdoverMarks = listOf(8.3, 12.4, 17.0, 22.3, 28.4),
            windageMarks  = listOf(2.1, 1.65, 1.4, 1.2, 1.05)
        ),
        // Trijicon ACOG 4x32 ".308 Crosshair" (TA01B, TA01NSN-308) — the .223 crosshair's layout
        // with its own printed numbers and two openings in the bottom post (700 / 800 m); see
        // drawTrijiconAcogCrosshair(). Same fields as the .223 crosshair.
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA01B .308 Crosshair", version = "MOA, 4×",
            ReticleUnit.MOA, 2.6, 0.4, 30.0,
            ReticleStyle.TRIJICON_ACOG_CROSSHAIR_308,
            holdoverMarks = listOf(1.1, 3.6, 6.6, 10.1, 14.0),
            windageMarks  = listOf(3.95, 2.6, 1.95, 1.55),
            postStart     = 7.85
        ),
        // Trijicon ACOG 3.5x35 .223 reticles — fixed 3.5×; see drawTrijiconAcogTa11Crosshair() and
        // drawTrijiconAcogTa11Horseshoe(). Crosshair (TA11J): centre = 100 m; holdoverMarks =
        // stadia for 300 – 1000 m, then the bottom post; windageMarks = half-widths of the solid
        // ones (300 – 600 m); majorSpacing / minorSpacing = heavy bar / line; postStart = side
        // bars. Horseshoe (TA11H): dot = 100 m, stadia 400 – 1000 m, majorSpacing = horseshoe
        // outer radius, minorSpacing = dot radius, postStart = mil scale. The view stops short
        // of the 900 and 1000 m stadia so that the nearer holds stay legible.
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA11J .223 Crosshair", version = "MOA, 3.5×",
            ReticleUnit.MOA, 2.5, 0.4, 46.0,
            ReticleStyle.TRIJICON_ACOG_TA11_CROSSHAIR,
            holdoverMarks = listOf(5.0, 9.3, 14.8, 21.9, 30.4, 40.9, 52.7, 66.0, 80.5),
            windageMarks  = listOf(2.75, 2.05, 1.65, 1.4),
            postStart     = 18.8
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "ACOG TA11H .223 Horseshoe", version = "MOA, 3.5×",
            ReticleUnit.MOA, 4.15, 1.0, 46.0,
            ReticleStyle.TRIJICON_ACOG_TA11_HORSESHOE,
            holdoverMarks = listOf(9.0, 14.5, 21.6, 30.4, 40.9, 52.7, 66.0),
            windageMarks  = listOf(2.05, 1.65, 1.4, 1.2, 1.05),
            postStart     = 33.8
        ),
        // Trijicon VCOG 1-6x24 "Horseshoe Dot" for .223 / 55 gr (VC16-C-1600002) — first focal
        // plane; see drawTrijiconVcogHorseshoe(). The dot is the 100 m zero; the stadia are 300–800 m,
        // each 19 in wide at its range. majorSpacing = horseshoe outer radius, minorSpacing = dot
        // radius, holdoverMarks / windageMarks = stadia and their half-widths, postStart = post tips.
        ReticlePreset(
            vendor = "Trijicon", model = "VCOG 1-6x24 Horseshoe Dot .223 55 gr", version = "MOA, FFP",
            ReticleUnit.MOA, 16.6, 1.0, 50.0,
            ReticleStyle.TRIJICON_VCOG_HORSESHOE,
            holdoverMarks = listOf(4.1, 8.0, 13.15, 20.05, 29.0, 40.1),
            windageMarks  = listOf(2.78, 2.08, 1.67, 1.4, 1.19, 1.04),
            postStart     = 46.6
        ),
        // Trijicon VCOG 1-6x24 "Crosshair" for .223 / 55 gr (VC16-C-1600000) — first focal plane;
        // see drawTrijiconVcogCrosshair(). The same BDC as the horseshoe dot above. majorSpacing =
        // segments' outer radius, minorSpacing = half the centre bar, postStart = the heavy lines.
        ReticlePreset(
            vendor = "Trijicon", model = "VCOG 1-6x24 Crosshair .223 55 gr", version = "MOA, FFP",
            ReticleUnit.MOA, 34.6, 8.3, 50.0,
            ReticleStyle.TRIJICON_VCOG_CROSSHAIR,
            holdoverMarks = listOf(4.1, 8.0, 13.15, 20.05, 29.0, 40.1),
            windageMarks  = listOf(2.78, 2.08, 1.67, 1.4, 1.19, 1.04),
            postStart     = 46.5
        ),
        // Trijicon "Segmented Circle" reticles for the VCOG and Credo scopes — first focal plane.
        // The name covers two MOA designs, so those name their scopes: the VCOG 1-6x24's has a
        // tree of wind crosses (VC16-C-1600035; drawTrijiconVcog16SegmentedCircle(); majorSpacing
        // = hash and row pitch, minorSpacing = lower hash pitch); the VCOG 1-8x28 (VC18-C-2400001)
        // and Credo HX 1-8x28 share the other. The MRAD one (VC18-C-2400003) is the same on the
        // VCOG 1-8x28, Credo 1-8x28 and Credo 1-6x24 — see drawTrijiconVcogSegmentedCircle(), whose
        // majorSpacing = long-hash interval and minorSpacing = hash pitch. vertExtent keeps the
        // view inside where the scopes' stadia differ in length.
        ReticlePreset(
            vendor = "Trijicon", model = "Segmented Circle", version = "MOA, FFP — VCOG 1-6x24",
            ReticleUnit.MOA, 15.0, 5.0, 50.0,
            ReticleStyle.TRIJICON_VCOG16_SEGMENTED_CIRCLE
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "Segmented Circle", version = "MOA, FFP — VCOG / Credo HX 1-8x28",
            ReticleUnit.MOA, 10.0, 2.0, 40.0,
            ReticleStyle.TRIJICON_VCOG_SEGMENTED_CIRCLE
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "Segmented Circle", version = "MRAD, FFP",
            ReticleUnit.MIL, 5.0, 1.0, 12.0,
            ReticleStyle.TRIJICON_VCOG_SEGMENTED_CIRCLE
        ),
        // Trijicon Credo 1-6x24 "BDC Segmented Circle" for .223 / 55 gr (CR624-C-2900015 / -16) —
        // second focal plane, true at 6×; see drawTrijiconCredoBdcSegmentedCircle(). majorSpacing =
        // segments' outer radius, minorSpacing = dot radius, holdoverMarks / windageMarks = stadia
        // (300 – 800 m) and their half-widths, postStart = the posts.
        ReticlePreset(
            vendor = "Trijicon", model = "Credo 1-6x24 BDC Segmented Circle .223 55 gr", version = "MOA, SFP",
            ReticleUnit.MOA, 9.55, 0.25, 38.0,
            ReticleStyle.TRIJICON_CREDO_BDC_SEGMENTED_CIRCLE,
            holdoverMarks = listOf(3.3, 6.5, 10.7, 16.1, 23.0, 31.7),
            windageMarks  = listOf(3.09, 2.33, 1.88, 1.57, 1.36, 1.19),
            postStart     = 35.0,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // Trijicon AccuPoint (SFP, "measurements shown at highest magnification"), from Trijicon's
        // dimension sheets. BAC Triangle Post: the triangle is 4.2 MOA wide and tall on the TR24
        // 1-4x24 and 2.8 MOA on the TR25 1-6x24 (majorSpacing); its tip is the aiming point.
        ReticlePreset(
            vendor = "Trijicon", model = "AccuPoint Triangle Post", version = "MOA, SFP — TR24 1-4x24",
            ReticleUnit.MOA, 4.2, 0.0, 24.0,
            ReticleStyle.TRIJICON_TRIANGLE_POST,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "AccuPoint Triangle Post", version = "MOA, SFP — TR25 1-6x24",
            ReticleUnit.MOA, 2.8, 0.0, 18.0,
            ReticleStyle.TRIJICON_TRIANGLE_POST,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // AccuPoint TR24 1-4x24 Standard Duplex: 1 MOA crosshair, 0.9 MOA dot, 1.8 MOA posts with
        // tips 18.4 MOA apart. German #4: 1 MOA crosshair, 0.9 MOA dot, 10 MOA posts left, right
        // and bottom, 29 MOA apart. majorSpacing = post, minorSpacing = wire, postStart = centre
        // to post, windageMarks[0] = dot radius.
        ReticlePreset(
            vendor = "Trijicon", model = "AccuPoint Duplex", version = "MOA, SFP — TR24 1-4x24",
            ReticleUnit.MOA, 1.8, 1.0, 24.0,
            ReticleStyle.TRIJICON_ACCUPOINT_DUPLEX,
            windageMarks = listOf(0.45),
            postStart    = 9.2,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "AccuPoint German #4", version = "MOA, SFP — TR24 1-4x24",
            ReticleUnit.MOA, 10.0, 1.0, 36.0,
            ReticleStyle.TRIJICON_ACCUPOINT_GERMAN4,
            windageMarks = listOf(0.45),
            postStart    = 14.5,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        // Trijicon reflex sights — plain dots; sizes from Trijicon's "Miniature Red Dot Reticle
        // Comparison" sheet (PML5014: RMR 1.0 / 3.25 / 6.5 MOA, SRO 1.0 / 2.5 / 5.0 MOA) and the
        // MRO spec sheet (PML4066-1: 2.0 MOA).
        ReticlePreset(
            vendor = "Trijicon", model = "RMR", version = "1 MOA dot",
            ReticleUnit.MOA, 0.0, 0.5, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "RMR", version = "3.25 MOA dot",
            ReticleUnit.MOA, 0.0, 1.625, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "RMR", version = "6.5 MOA dot",
            ReticleUnit.MOA, 0.0, 3.25, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "SRO", version = "2.5 MOA dot",
            ReticleUnit.MOA, 0.0, 1.25, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "SRO", version = "5 MOA dot",
            ReticleUnit.MOA, 0.0, 2.5, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Trijicon", model = "MRO", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        // ── U.S. Army ─────────────────────────────────────────────────────────────
        // U.S. 2.36" Bazooka (M9/M9A1) — D7161556 Reflecting Sight Assembly, 1×.
        // Reticle: thin crosshair + 4 concentric lead rings for 10/20/30/40 mph crossing targets.
        // Ring radii derived from rocket muzzle velocity (265 ft/s):
        //   lead_mils = V_mph × 1.4667 / 265 × 1000 = V_mph × 5.536 mils (range-independent).
        //   Converted to MOA (×3.4377): rings at ~190/380/570/760 MOA.
        // Note: exact values from TB 9-294-9 not available; these are physics estimates.
        // Source: TM 9-294, SARCO D7161556 product description, physics calculation.
        ReticlePreset(
            vendor = OTHER_RETICLE_VENDOR, model = "U.S. 2.36\" Bazooka D7161556", version = "MOA, 1×",
            ReticleUnit.MOA, 10.0, 0.0, 840.0,
            ReticleStyle.LEAD_RINGS,
            holdoverMarks = listOf(190.0, 380.0, 570.0, 760.0)
        ),
        // ── UUQ ──────────────────────────────────────────────────────────────────
        // UUQ Ranger ER 3×32 Tri-Color Fiber Prism Scope — Arrow/Chevron BDC reticle.
        // Fixed 3× prism — subtensions always accurate.
        // Center: red upward-pointing arrow/chevron above the BDC stem.
        // Horizontal arms: separated side stadia with endpoint/interior ticks.
        // BDC post below arrow: 1 MOA ticks from 4–11 MOA, labeled 4 / 6 / 8 / 10.
        // Calibrated for .22LR / .223 Rem / .308 Win (nominal 100 yd zero).
        // Source: UUQ product page reticle diagram.
        ReticlePreset(
            vendor = "UUQ", model = "Ranger ER Arrow BDC", version = "MOA, 3×",
            ReticleUnit.MOA, 0.8, 1.2, 12.0,
            ReticleStyle.CHEVRON_BDC,
            holdoverMarks = listOf(4.0, 6.0, 8.0, 10.0),
            windageMarks  = listOf(5.0, 7.5, 10.0, 13.0)
        ),
        // ── Viridian ─────────────────────────────────────────────────────────────
        // Viridian MDS25 — BRC reticle, 1×. Positions estimated from HOB physics.
        ReticlePreset(
            vendor = "Viridian", model = "MDS25 BRC", version = "MOA, 1×",
            ReticleUnit.MOA, 0.0, 1.5, 40.0,
            ReticleStyle.BRC,
            holdoverMarks = listOf(7.0, 25.0)
        ),
        // ── Vortex ───────────────────────────────────────────────────────────────
        // Vortex Dead-Hold BDC — SFP, valid at each scope's highest power. Vortex's per-scope
        // subtension sheets print the same positions for every scope: BDC hashes 1.5 / 4.5 / 7.5 MOA
        // and the tip of the bottom post at 11 MOA (holdoverMarks), windage hashes every 2 MOA to 6
        // and the side and top posts from 8 MOA (postStart) — the same reticle the reticle manual
        // M-00240-1 describes. What differs is the calibrated power and the line / post / hash
        // sizes (minorSpacing / majorSpacing / windageMarks[0]), so there is a preset per scope;
        // through v2.29 one preset stood for all of them at 12×, which put the holdover dots in the
        // wrong place on a 3-9× or 6-18× scope. Sheets: VTX_CF2-31007, -31015, -31033 (Crossfire
        // II), VTX_DBK-01-BDC, -04-BDC (Diamondback), VTX_VHS-4305 (Viper HS).
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold BDC", version = "MOA, SFP — Crossfire II 3-9x40",
            ReticleUnit.MOA, 0.8, 0.3, 13.0,
            ReticleStyle.VORTEX_DEADHOLD_BDC,
            holdoverMarks = listOf(1.5, 4.5, 7.5, 11.0),
            windageMarks  = listOf(1.1, 2.0, 4.0, 6.0),
            postStart     = 8.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold BDC", version = "MOA, SFP — Crossfire II 4-12x44",
            ReticleUnit.MOA, 0.8, 0.3, 13.0,
            ReticleStyle.VORTEX_DEADHOLD_BDC,
            holdoverMarks = listOf(1.5, 4.5, 7.5, 11.0),
            windageMarks  = listOf(1.1, 2.0, 4.0, 6.0),
            postStart     = 8.0,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold BDC", version = "MOA, SFP — Crossfire II 6-18x44",
            ReticleUnit.MOA, 0.4, 0.1, 13.0,
            ReticleStyle.VORTEX_DEADHOLD_BDC,
            holdoverMarks = listOf(1.5, 4.5, 7.5, 11.0),
            windageMarks  = listOf(0.8, 2.0, 4.0, 6.0),
            postStart     = 8.0,
            sfpMagnification = 18.0,
            sfpMinMagnification = 6.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold BDC", version = "MOA, SFP — Diamondback 3-9x40",
            ReticleUnit.MOA, 0.8, 0.2, 13.0,
            ReticleStyle.VORTEX_DEADHOLD_BDC,
            holdoverMarks = listOf(1.5, 4.5, 7.5, 11.0),
            windageMarks  = listOf(1.25, 2.0, 4.0, 6.0),
            postStart     = 8.0,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold BDC", version = "MOA, SFP — Diamondback 4-12x40",
            ReticleUnit.MOA, 0.6, 0.15, 13.0,
            ReticleStyle.VORTEX_DEADHOLD_BDC,
            holdoverMarks = listOf(1.5, 4.5, 7.5, 11.0),
            windageMarks  = listOf(1.0, 2.0, 4.0, 6.0),
            postStart     = 8.0,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold BDC", version = "MOA, SFP — Viper HS 4-16x44",
            ReticleUnit.MOA, 0.469, 0.156, 13.0,
            ReticleStyle.VORTEX_DEADHOLD_BDC,
            holdoverMarks = listOf(1.5, 4.5, 7.5, 11.0),
            windageMarks  = listOf(0.625, 2.0, 4.0, 6.0),
            postStart     = 8.0,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        // Vortex Illuminated Dead-Hold 2A BDC (MOA) — Crossfire HD 1-4×24, SFP, valid at 4×.
        // A different etching from the Dead-Hold BDC above (Vortex's manual M-00397 gives
        // separate subtensions for the Crossfire HD 1-4×24 / 1.5-5.5×32 vs "all other
        // riflescopes"): 2 MOA (Ø) illuminated center dot, open center — every thin arm
        // starts 2 MOA out (the top of the bottom thin post is the first aiming point),
        // BDC hashes at 4.6 / 7.9 MOA, bottom thick post from 11.4 MOA, left/right/top
        // thick posts from 12 MOA; windage hashes at ±4 / ±8 MOA (positions measured from
        // the sheet artwork against the printed 12 and 4 dimensions), 1.9 MOA tall.
        // Lines 0.5 MOA, posts 1.5 MOA. BDC hash width (~2 MOA) measured, not printed.
        // Source: subtension sheet VTX_CFR-1401i_ILLUM-DEAD-HOLD-2A-BDC_MOA_1-4x24_RS_I_RI_ST
        // and reticle manual M-00397. The 1.5-5.5×32 shares the etching but is calibrated
        // at 5.5×, so this preset is for the 1-4×24.
        // majorSpacing = open-center gap, minorSpacing = dot radius, postStart = H/top
        // post start; the last holdoverMarks entry is the bottom post's top edge.
        ReticlePreset(
            vendor = "Vortex", model = "Dead-Hold 2A BDC", version = "MOA, SFP",
            ReticleUnit.MOA, 2.0, 1.0, 16.0,
            ReticleStyle.VORTEX_DEADHOLD_2A,
            holdoverMarks = listOf(4.6, 7.9, 11.4),
            windageMarks  = listOf(4.0, 8.0),
            postStart     = 12.0,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        // Vortex EBR-7C — FFP dot-tree reticle, MOA and MRAD. Measured from the vector artwork
        // in Vortex's own reticle manuals; every dimension lands on a round number that
        // matches the printed subtension diagram. Center dot in an open center; left/right
        // arms with a coarse inner scale (to 12 MOA / 4 MRAD, heavy bars under the line) and a
        // fine outer one (0.5 MOA / 0.1 MRAD); top arm to 32 MOA / 10 MRAD, then a plain thin
        // line; bottom arm to 36 MOA / 10 MRAD; tree rows every 4 MOA / 1 MRAD made of small
        // wind dots every 1 MOA / 0.2 MRAD (big every 4 MOA / 1 MRAD), widening in steps to
        // ±24 MOA / ±6 MRAD; thick bottom post from 38 MOA / 11 MRAD. All of that is fixed in
        // drawEbr7c() (ChartDrawing.kt). The same center, vertical stadia and tree are etched
        // on every scope checked, but the horizontal stadia and side posts differ by scope,
        // so those come from the preset:
        //   windageMarks[0]   end of the graduated horizontal stadia
        //   postStart         inner end of the thick left/right posts
        //   windageMarks[1..] thin cross ticks on those posts
        //   holdoverMarks[0]  where the plain thin line above the top stadia begins
        // majorSpacing = tree row spacing, minorSpacing = wind-dot pitch; vertExtent is the
        // field of view of the manual's own diagram, which also fits the row numbers.
        // The v2.26-and-earlier drawing (a pyramid of big dots widening every row, a ring at the
        // center of the MRAD one, posts at 32 MOA / 7.6 MRAD) matched no manual.
        //
        // The two presets carry the Venom 5-25×56 / Strike Eagle 5-25×56 values — manuals
        // M-00287-0 / M-00270-0 (MOA) and M-00286-0 / M-00271-0 (MRAD), identical to each other.
        // The Razor HD Gen II (M-00247-0 MOA, M-00248-0 MRAD) differs only out there: stadia to
        // 32 MOA / 10 MRAD, posts from 32.5 / 10.1, a cross tick at 48 MOA. No holdover or wind
        // dot reaches that far, so it has no preset of its own (it had one in v2.27–v2.29; see
        // RETIRED_RETICLE_NAMES) — one EBR-7C per unit covers all three scopes.
        ReticlePreset(
            vendor = "Vortex", model = "EBR-7C", version = "MOA, FFP",
            ReticleUnit.MOA, 4.0, 1.0, 49.0,
            ReticleStyle.VORTEX_EBR7C_MOA_TREE,
            holdoverMarks = listOf(33.5),
            windageMarks  = listOf(26.0, 30.0, 46.0),
            postStart     = 30.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "EBR-7C", version = "MRAD, FFP",
            ReticleUnit.MIL, 1.0, 0.2, 12.7,
            ReticleStyle.VORTEX_EBR7C_MRAD_TREE,
            holdoverMarks = listOf(10.5),
            windageMarks  = listOf(8.0, 10.0),
            postStart     = 9.0
        ),
        // Vortex EBR-2C MOA — Diamondback Tactical 4-16x44 FFP. Its own design, not a
        // rescale of the EBR-7C (dedicated style per project policy): open center (.25 MOA
        // gap), horizontal major ticks numbered at 2x the vertical spacing (8 MOA vs 4 MOA —
        // the EBR-7C numbers both axes every 4 MOA), its own tick tiers, tree and post
        // positions; thick posts on left/right/bottom only (no top post). majorSpacing = vertical
        // numbered-tick AND dot-tree row spacing (4 MOA, same value for both — confirmed
        // from the diagram, unlike the MRAD variant below); minorSpacing = horizontal
        // numbered-tick spacing (8 MOA); postStart = left/right half-width AND bottom-post
        // start depth (37 MOA, same value for both per the diagram). Fine two-tier tick
        // lengths (.75/2 MOA) and the dense fine-tick cluster near the posts are simplified
        // to a single tick style; dot pitch within each tree row is simplified to one
        // constant (0.3 MOA — the manual gives .2 and .3 MOA depending on row, not resolvable
        // to more precision from the diagram) since these are cosmetic, not load-bearing.
        // Source: Vortex EBR-2C MOA reticle manual (M-00209-1).
        ReticlePreset(
            vendor = "Vortex", model = "EBR-2C", version = "MOA, FFP",
            ReticleUnit.MOA, 4.0, 8.0, 42.0,
            ReticleStyle.VORTEX_EBR2C_MOA_TREE,
            postStart = 37.0
        ),
        // Vortex EBR-2C MRAD — same Diamondback Tactical FFP scope, mil reticle. Unlike the
        // MOA version, here the dot-tree rows (every 1 mil, majorSpacing) are TWICE as dense
        // as the numbered ticks (every 2 mil, minorSpacing — used for BOTH axes here, since
        // horizontal and vertical numbering match at 2 mil, another asymmetry vs the MOA
        // version where horizontal was double vertical) — confirmed from the MRAD manual's
        // own diagram, not assumed from the MOA version. postStart = 9.1 mil (left/right
        // half-width AND bottom-post depth). Open center gap .06 mil; dot pitch simplified
        // to .075 mil (splitting the manual's .06/.09 mil row-dependent values).
        // Source: Vortex EBR-2C MRAD reticle manual (M-00210-0).
        ReticlePreset(
            vendor = "Vortex", model = "EBR-2C", version = "MRAD, FFP",
            ReticleUnit.MIL, 1.0, 2.0, 12.0,
            ReticleStyle.VORTEX_EBR2C_MRAD_TREE,
            postStart = 9.1
        ),
        // Vortex Spitfire AR 1× Prism — DRT (Dual Ring Tactical). Always accurate.
        ReticlePreset(
            vendor = "Vortex", model = "Spitfire AR DRT", version = "MOA, 1×",
            ReticleUnit.MOA, 25.0, 1.5, 85.0,
            ReticleStyle.DRT,
            postStart = 71.5
        ),
        // Vortex Strike Eagle 1-8×24 — AR-BDC3 horseshoe BDC. SFP, valid at 8× only.
        // Measured from the vector artwork in Vortex reticle manual M-00281-0 (p.2, rendered
        // at 1200 dpi); the dot rows match the manual's 5.56 drop table (7.5/23.5/50/92" at
        // 300-600 yd = 2.39/5.61/9.55/14.64 MOA) to 0.3%, which sets the scale. The pre-v2.25
        // drawing (dense 1-MOA dot rows, continuous vertical, no ladder/posts) was a guess.
        // majorSpacing = horseshoe band centerline radius, minorSpacing = center dot radius,
        // holdoverMarks = BDC hash/dot-row depths. Every other dimension (hash widths, wind
        // dots, ranging ladder, posts) is an AR_BDC3_* constant in ChartDrawing.kt.
        // vertExtent 25 frames the BDC; the ranging ladder (30-37 MOA up) and the edge posts
        // (from 32.7 MOA) are drawn but sit outside that view, as through the scope at 8×.
        ReticlePreset(
            vendor = "Vortex", model = "AR-BDC3", version = "MOA, SFP",
            ReticleUnit.MOA, 8.40, 0.5, 25.0,
            ReticleStyle.AR_BDC3,
            holdoverMarks = listOf(2.41, 5.62, 9.54, 14.66),
            sfpMagnification = 8.0,
            sfpMinMagnification = 1.0
        ),
        // Vortex VMR-3 MOA — Viper HD 3-15x44 (VPR-31502), SFP, valid at 15× (product manual
        // M-00360: "you would need to be on the highest magnification (2-10x and 3-15x)").
        // Measured from the vector artwork of Vortex's subtension sheet for this scope
        // (VTX_VPR-31502_VMR-3_MOA_RS_I_RI_ST, linked from the product page), scaled by its
        // printed 18 MOA dimension; every edge lands on the printed values. Continuous thin
        // crosshair (0.3 MOA), hashes every 2 MOA on the left, right and bottom arms — 1.5 MOA
        // long at every 4 MOA, 0.7 MOA long between — to 16 MOA sideways and 28 MOA down;
        // 1.7 MOA thick posts on the left and right from 18 MOA and at the bottom from 30 MOA;
        // plain top line; 0.13 MOA illuminated center dot. Reticle manual M-00356 shows the
        // same numbers. vertExtent is the sheet's own field of view.
        // majorSpacing = long-hash pitch, minorSpacing = hash pitch, postStart = side posts,
        // holdoverMarks[0] = bottom post. The Viper HD 5-25x50's VMR-3 has its own sheet and
        // is calibrated at 20× — it is not this preset.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-3", version = "MOA, SFP — Viper HD 3-15x44",
            ReticleUnit.MOA, 4.0, 2.0, 31.3,
            ReticleStyle.VORTEX_VMR3,
            holdoverMarks = listOf(30.0),
            postStart     = 18.0,
            sfpMagnification = 15.0,
            sfpMinMagnification = 3.0
        ),
        // The same etching on the Viper HD 5-25x50: Vortex's sheets for it (VTX_VPR-52503 MOA,
        // VTX_VPR-52504 MRAD) print the same positions, valid at 20× — not the scope's top power.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-3", version = "MOA, SFP — Viper HD 5-25x50",
            ReticleUnit.MOA, 4.0, 2.0, 31.3,
            ReticleStyle.VORTEX_VMR3,
            holdoverMarks = listOf(30.0),
            postStart     = 18.0,
            sfpMagnification = 20.0,
            sfpMinMagnification = 5.0
        ),
        // Vortex VMR-3 MRAD — Viper HD 3-15x44 (VPR-31503), SFP, valid at 15×. The same layout
        // as the MOA reticle above with its own round MRAD values (not a conversion), measured
        // the same way from Vortex's sheet VTX_VPR-31503_VMR-3_MRAD_RS_I_RI_ST, scaled by its
        // printed 5 MRAD dimension: 0.09 MRAD lines, hashes every 0.5 MRAD — 0.4 MRAD long at
        // every whole MRAD, 0.2 MRAD long between — to 4.5 MRAD sideways and 8.5 MRAD down;
        // 0.5 MRAD thick posts on the left and right from 5 MRAD and at the bottom from 9 MRAD;
        // 0.04 MRAD illuminated center dot. vertExtent is the sheet's own field of view.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-3", version = "MRAD, SFP — Viper HD 3-15x44",
            ReticleUnit.MIL, 1.0, 0.5, 9.3,
            ReticleStyle.VORTEX_VMR3,
            holdoverMarks = listOf(9.0),
            postStart     = 5.0,
            sfpMagnification = 15.0,
            sfpMinMagnification = 3.0
        ),
        // The same etching on the Viper HD 5-25x50: Vortex's sheets for it (VTX_VPR-52503 MOA,
        // VTX_VPR-52504 MRAD) print the same positions, valid at 20× — not the scope's top power.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-3", version = "MRAD, SFP — Viper HD 5-25x50",
            ReticleUnit.MIL, 1.0, 0.5, 9.3,
            ReticleStyle.VORTEX_VMR3,
            holdoverMarks = listOf(9.0),
            postStart     = 5.0,
            sfpMagnification = 20.0,
            sfpMinMagnification = 5.0
        ),
        // Vortex VMR-4 — Viper HD 5-25x50 FFP. CORRECTED (was previously implemented as a
        // dot-grid Christmas tree, copying the EBR-7C assumption — wrong design). The real
        // reticle is a ladder crosshair with dotted windage drop-lines hanging from each
        // major tick (dots grow with distance). Numbered stadia 4/8/12/16/20/24 MOA (4 MOA
        // major / 1 MOA minor); thick posts begin right after 24 MOA. Top arm length (8 MOA)
        // is an estimate — not clearly legible in the source scan; everything else is exact.
        // Source: Vortex Reticle Manual M-00358-0 (VMR-4 MOA), pp.2-3.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-4", version = "MOA, FFP",
            ReticleUnit.MOA, 4.0, 1.0, 26.0,
            ReticleStyle.VORTEX_VMR4_MOA_TREE,
            postStart = 24.0
        ),
        // Vortex VMR-4 MRAD — same corrected design as the MOA version, mil-graduated:
        // 1 MRAD major / 0.5 MRAD minor hashmarks, thick posts begin right after 6 MRAD.
        // Top arm length (4 MRAD) is an estimate. Source: Vortex Reticle Manual M-00359-0
        // (VMR-4 MRAD), pp.2-3.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-4", version = "MRAD, FFP",
            ReticleUnit.MIL, 1.0, 0.5, 8.0,
            ReticleStyle.VORTEX_VMR4_MRAD_TREE,
            postStart = 6.0
        ),
        // Vortex AR-BDC4 (Spitfire HD Gen II 3× and 5× prism scopes; fixed power, so always true).
        // Vortex's sheets for the two (VTX_SPR-300_SPR-500_… and VTX_SPR-500_AR-BDC4_MOA_RD_I_RI_ST)
        // print the same values — see drawVortexArBdc4(). majorSpacing = horseshoe centreline
        // radius (18.85 across), minorSpacing = centre dot radius, holdoverMarks = BDC hashes,
        // windageMarks = their half-widths.
        ReticlePreset(
            vendor = "Vortex", model = "AR-BDC4", version = "MOA, prism 3× / 5×",
            ReticleUnit.MOA, 9.425, 0.5, 20.0,
            ReticleStyle.VORTEX_AR_BDC4,
            holdoverMarks = listOf(2.0, 5.2, 9.4, 14.6),
            windageMarks  = listOf(1.4, 1.05, 0.85, 0.7)
        ),
        // Vortex EBR-4, MOA, SFP — hash-mark crosshair with wind rungs on the lower arm; valid at
        // each scope's highest power. Two layouts: scales to 32 MOA (posts from 34 / 36) on the Viper
        // PST Gen II 3-15x44 and Strike Eagle 3-18x44, and to 20 MOA (posts from 20.5 / 22) on the
        // Viper PST Gen II 5-25x50 and Strike Eagle 4-24x50. Measured from Vortex's subtension
        // sheets VTX_PST-3151 and VTX_PST-5251 — see drawVortexEbr4(); the Strike Eagle sheets
        // (VTX_SE-1626, -1627) print the same numbers. majorSpacing = numbered interval,
        // minorSpacing = hash pitch, postStart = side posts, holdoverMarks[0] = bottom post,
        // windageMarks = end of the scales, bottom post thickness, where the top line resumes.
        // Not included: the FFP EBR-4 of the 2-10x32 (other values) and the MRAD versions.
        ReticlePreset(
            vendor = "Vortex", model = "EBR-4", version = "MOA, SFP — Viper PST Gen II 3-15x44",
            ReticleUnit.MOA, 4.0, 1.0, 37.0,
            ReticleStyle.VORTEX_EBR4,
            holdoverMarks = listOf(36.0),
            windageMarks  = listOf(32.0, 1.5, 36.0),
            postStart     = 34.0,
            sfpMagnification = 15.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "EBR-4", version = "MOA, SFP — Strike Eagle 3-18x44",
            ReticleUnit.MOA, 4.0, 1.0, 37.0,
            ReticleStyle.VORTEX_EBR4,
            holdoverMarks = listOf(36.0),
            windageMarks  = listOf(32.0, 1.5, 36.0),
            postStart     = 34.0,
            sfpMagnification = 18.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "EBR-4", version = "MOA, SFP — Viper PST Gen II 5-25x50",
            ReticleUnit.MOA, 4.0, 1.0, 23.5,
            ReticleStyle.VORTEX_EBR4,
            holdoverMarks = listOf(22.0),
            windageMarks  = listOf(20.0, 3.0, 21.0),
            postStart     = 20.5,
            sfpMagnification = 25.0,
            sfpMinMagnification = 5.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "EBR-4", version = "MOA, SFP — Strike Eagle 4-24x50",
            ReticleUnit.MOA, 4.0, 1.0, 23.5,
            ReticleStyle.VORTEX_EBR4,
            holdoverMarks = listOf(22.0),
            windageMarks  = listOf(20.0, 3.0, 21.0),
            postStart     = 20.5,
            sfpMagnification = 24.0,
            sfpMinMagnification = 4.0
        ),
        // Vortex EBR-8 BDC, MOA (Strike Eagle 1-8x24 FFP and 1-10x24 FFP) — FFP, true at every
        // power. Sheet VTX_SE-1801_EBR-8_MOA_RS_I_RI_ST — see drawVortexEbr8(). majorSpacing =
        // horseshoe centreline radius (12 MOA across, 2 thick), minorSpacing = centre dot radius,
        // holdoverMarks = BDC hashes, windageMarks = their half-widths, postStart = bottom post.
        ReticlePreset(
            vendor = "Vortex", model = "EBR-8 BDC", version = "MOA, FFP",
            ReticleUnit.MOA, 5.0, 0.375, 22.0,
            ReticleStyle.VORTEX_EBR8,
            holdoverMarks = listOf(2.4, 5.6, 9.5, 14.6),
            windageMarks  = listOf(2.0, 1.5, 1.2, 1.0),
            postStart     = 19.0
        ),
        // Vortex JM-1 BDC (Razor HD Gen II / Gen II-E 1-6x24) — SFP, MOA valid at 6×. Every value
        // is printed on Vortex's subtension sheet VTX_RZR-16008_JM-1-BDC_MOA_RS_I_RI_ST
        // (vortexoptics.widen.net): BDC hashes 2.4 / 5.6 / 9.5 / 14.6 MOA below centre
        // (holdoverMarks) with full widths 2.865 / 2.15 / 1.7 / 1.435 (windageMarks = half of
        // each), 1.5 MOA side posts from 15 (postStart), bottom post from 35, 0.5 MOA lines and
        // centre dot. vertExtent is the sheet's own field of view.
        ReticlePreset(
            vendor = "Vortex", model = "JM-1 BDC", version = "MOA, SFP",
            ReticleUnit.MOA, 0.0, 0.25, 39.4,
            ReticleStyle.VORTEX_JM1_BDC,
            holdoverMarks = listOf(2.4, 5.6, 9.5, 14.6),
            windageMarks  = listOf(1.4325, 1.075, 0.85, 0.7175),
            postStart     = 15.0,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // Vortex VMR-1 — hash-mark crosshair with four posts; one etching per unit, shared by
        // the Diamondback Tactical and Viper HS-T, each calibrated at its own power (the
        // HS-T 6-24x50 at 18×, the others at their highest) — hence a preset per scope.
        // Measured from Vortex's per-scope subtension sheets (VTX_DBK-10025, VTX_VHS-4309,
        // -4325, -4308, -4310; vortexoptics.widen.net) — see drawVortexVmr1(). majorSpacing /
        // minorSpacing = long-hash interval / hash pitch, postStart = side and top posts,
        // holdoverMarks[0] = bottom post; vertExtent is the sheets' own field of view.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-1", version = "MOA, SFP — Diamondback Tactical 4-12x40",
            ReticleUnit.MOA, 4.0, 2.0, 34.3,
            ReticleStyle.VORTEX_VMR1,
            holdoverMarks = listOf(30.0),
            postStart     = 18.0,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "VMR-1", version = "MOA, SFP — Viper HS-T 4-16x44",
            ReticleUnit.MOA, 4.0, 2.0, 34.3,
            ReticleStyle.VORTEX_VMR1,
            holdoverMarks = listOf(30.0),
            postStart     = 18.0,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "VMR-1", version = "MOA, SFP — Viper HS-T 6-24x50",
            ReticleUnit.MOA, 4.0, 2.0, 34.3,
            ReticleStyle.VORTEX_VMR1,
            holdoverMarks = listOf(30.0),
            postStart     = 18.0,
            sfpMagnification = 18.0,
            sfpMinMagnification = 6.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "VMR-1", version = "MRAD, SFP — Viper HS-T 4-16x44",
            ReticleUnit.MIL, 1.0, 0.5, 9.5,
            ReticleStyle.VORTEX_VMR1,
            holdoverMarks = listOf(9.0),
            postStart     = 5.0,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "VMR-1", version = "MRAD, SFP — Viper HS-T 6-24x50",
            ReticleUnit.MIL, 1.0, 0.5, 9.5,
            ReticleStyle.VORTEX_VMR1,
            holdoverMarks = listOf(9.0),
            postStart     = 5.0,
            sfpMagnification = 18.0,
            sfpMinMagnification = 6.0
        ),
        // Vortex VMR-2 (Viper PST Gen II 1-6x24; the Razor HD Gen II-E 1-6x24 manuals show the
        // same reticle) — SFP, valid at 6×. Measured from Vortex's subtension sheets
        // VTX_PST-1605 (MOA) and VTX_PST-1607 (MRAD) — see drawVortexVmr2(). majorSpacing /
        // minorSpacing = long-hash interval / hash pitch, postStart = side posts,
        // holdoverMarks[0] = bottom post; vertExtent is the sheets' own field of view.
        ReticlePreset(
            vendor = "Vortex", model = "VMR-2", version = "MOA, SFP",
            ReticleUnit.MOA, 8.0, 4.0, 48.9,
            ReticleStyle.VORTEX_VMR2,
            holdoverMarks = listOf(45.0),
            postStart     = 35.0,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "VMR-2", version = "MRAD, SFP",
            ReticleUnit.MIL, 2.0, 1.0, 11.9,
            ReticleStyle.VORTEX_VMR2,
            holdoverMarks = listOf(11.0),
            postStart     = 11.0,
            sfpMagnification = 6.0,
            sfpMinMagnification = 1.0
        ),
        // Vortex red dots — plain dots; sizes from Vortex's own subtension sheets
        // (vortexoptics.widen.net: VTX_CF2-RD2_2MOA, VTX_SPC-AR1_2MOA, VTX_SF-BR-504_4MOA,
        // VTX_VMD-3103_3MOA / -3106_6MOA, VTX_VRD-6_6MOA … _RD_I_RI_ST.pdf).
        ReticlePreset(
            vendor = "Vortex", model = "Crossfire Red Dot", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Vortex", model = "SPARC", version = "2 MOA dot",
            ReticleUnit.MOA, 0.0, 1.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Vortex", model = "StrikeFire II", version = "4 MOA dot",
            ReticleUnit.MOA, 0.0, 2.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Venom", version = "3 MOA dot",
            ReticleUnit.MOA, 0.0, 1.5, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Venom", version = "6 MOA dot",
            ReticleUnit.MOA, 0.0, 3.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        ReticlePreset(
            vendor = "Vortex", model = "Viper Red Dot", version = "6 MOA dot",
            ReticleUnit.MOA, 0.0, 3.0, 30.0,
            ReticleStyle.RED_DOT
        ),
        // Vortex V-Plex — the plain hunting reticle: a thin crosshair between four square posts
        // with chamfered tips. SFP; Vortex prints its three dimensions (fine line, post, centre
        // to post tip — MOA at the highest power) on each scope's subtension sheet
        // (vortexoptics.widen.net, VTX_<SKU>_V-PLEX_MOA_RS_I_RI_ST.pdf), and they differ between
        // scope lines, so there is a preset per scope: majorSpacing = post, minorSpacing = line,
        // postStart = centre to post. Sheets: CF2-31005 (Crossfire II 3-9x40), CF2-31013
        // (4-12x44), CFR-3902 (Crossfire HD 3-9x40), DBK-M-01P (Diamondback 3-9x40), DBK-M-04P
        // (4-12x40). vertExtent is a close-up, about three times the centre-to-post distance.
        ReticlePreset(
            vendor = "Vortex", model = "V-Plex", version = "MOA, SFP — Crossfire II 3-9x40",
            ReticleUnit.MOA, 0.8, 0.3, 8.5,
            ReticleStyle.VORTEX_V_PLEX,
            postStart = 2.85,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "V-Plex", version = "MOA, SFP — Crossfire II 4-12x44",
            ReticleUnit.MOA, 0.8, 0.3, 8.5,
            ReticleStyle.VORTEX_V_PLEX,
            postStart = 2.85,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "V-Plex", version = "MOA, SFP — Crossfire HD 3-9x40",
            ReticleUnit.MOA, 0.87, 0.29, 14.0,
            ReticleStyle.VORTEX_V_PLEX,
            postStart = 4.8,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "V-Plex", version = "MOA, SFP — Diamondback 3-9x40",
            ReticleUnit.MOA, 1.0, 0.2, 14.0,
            ReticleStyle.VORTEX_V_PLEX,
            postStart = 4.8,
            sfpMagnification = 9.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(
            vendor = "Vortex", model = "V-Plex", version = "MOA, SFP — Diamondback 4-12x40",
            ReticleUnit.MOA, 0.7, 0.2, 11.0,
            ReticleStyle.VORTEX_V_PLEX,
            postStart = 3.6,
            sfpMagnification = 12.0,
            sfpMinMagnification = 4.0
        ),
        // ── Zeiss ────────────────────────────────────────────────────────────────
        // Zeiss publishes its SFP reticles' sizes per magnification, in cm at 100 m, in datasheets
        // linked from the Conquest V4 product page (zeiss.com/content/dam/pno/downloads/riflescopes/
        // datasheets/). The presets take the column of the scope's highest (or reference) power and
        // convert it: 1 cm at 100 m = 0.3438 MOA. The sheets' "inch / 100 yds" rows are the same
        // centimetres turned into inches without allowing for the shorter distance, so the cm rows
        // are used.
        //
        // Z-Plex, reticle #20 (non-illuminated; Conquest V4 3-12x44, 3-12x56, 4-16x44): four bars
        // with arrow-shaped tips. A = line (minorSpacing), B = bar (majorSpacing), D = bar opening
        // (postStart = D / 2). vertExtent is a close-up, about 2.4 times the centre-to-bar distance.
        ReticlePreset(      // A 0.5 cm, B 2.8 cm, D 48 cm at 100 m
            vendor = "Zeiss", model = "Z-Plex (#20)", version = "MOA, SFP — Conquest V4 3-12x",
            ReticleUnit.MOA, 0.963, 0.172, 20.0,
            ReticleStyle.ZEISS_Z_PLEX,
            postStart = 8.251,
            sfpMagnification = 12.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(      // A 0.4 cm, B 2.1 cm, D 36 cm at 100 m
            vendor = "Zeiss", model = "Z-Plex (#20)", version = "MOA, SFP — Conquest V4 4-16x44",
            ReticleUnit.MOA, 0.722, 0.138, 15.0,
            ReticleStyle.ZEISS_Z_PLEX,
            postStart = 6.188,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        // Reticle #60, "Plex-Style with Dot" (illuminated): square bars left, right and bottom,
        // fine line to the top, illuminated dot. A = line (minorSpacing), B = bar (majorSpacing),
        // C = dot (windageMarks[0] = its radius), D = bar opening (postStart = D / 2).
        ReticlePreset(      // A 2.5 cm, B 12.5 cm, C 1.8 cm, D 350 cm at 100 m
            vendor = "Zeiss", model = "Plex with Dot (#60)", version = "MOA, SFP — Conquest V4 1-4x24",
            ReticleUnit.MOA, 4.297, 0.859, 72.0,
            ReticleStyle.ZEISS_60,
            windageMarks  = listOf(0.309),
            postStart     = 60.161,
            sfpMagnification = 4.0,
            sfpMinMagnification = 1.0
        ),
        ReticlePreset(      // A 0.8 cm, B 4.2 cm, C 0.6 cm, D 117 cm at 100 m
            vendor = "Zeiss", model = "Plex with Dot (#60)", version = "MOA, SFP — Conquest V4 3-12x56",
            ReticleUnit.MOA, 1.444, 0.275, 26.0,
            ReticleStyle.ZEISS_60,
            windageMarks  = listOf(0.103),
            postStart     = 20.111,
            sfpMagnification = 12.0,
            sfpMinMagnification = 3.0
        ),
        ReticlePreset(      // A 0.6 cm, B 3.1 cm, C 0.4 cm, D 88 cm at 100 m
            vendor = "Zeiss", model = "Plex with Dot (#60)", version = "MOA, SFP — Conquest V4 4-16x44",
            ReticleUnit.MOA, 1.066, 0.206, 20.0,
            ReticleStyle.ZEISS_60,
            windageMarks  = listOf(0.069),
            postStart     = 15.126,
            sfpMagnification = 16.0,
            sfpMinMagnification = 4.0
        ),
        // ZMOA-1, reticle #93 — MOA hash crosshair of the Conquest V4 6-24x50 and V6 5-30x50; 1 MOA
        // between ticks at the reference magnification, which the sheet's tables put at 24× and
        // at 25× (not the V6's 30×). See drawZeissZmoa1(). majorSpacing = stop-line interval,
        // minorSpacing = tick spacing, postStart = start of the bars; vertExtent is the field of
        // the sheet's picture.
        ReticlePreset(
            vendor = "Zeiss", model = "ZMOA-1 (#93)", version = "MOA, SFP — Conquest V4 6-24x50",
            ReticleUnit.MOA, 5.0, 1.0, 26.3,
            ReticleStyle.ZEISS_ZMOA1,
            postStart = 20.0,
            sfpMagnification = 24.0,
            sfpMinMagnification = 6.0
        ),
        ReticlePreset(
            vendor = "Zeiss", model = "ZMOA-1 (#93)", version = "MOA, SFP — Conquest V6 5-30x50",
            ReticleUnit.MOA, 5.0, 1.0, 26.3,
            ReticleStyle.ZEISS_ZMOA1,
            postStart = 20.0,
            sfpMagnification = 25.0,
            sfpMinMagnification = 5.0
        )
    )

    /** The reticle picker's Vendor step: makers in list order, [OTHER_RETICLE_VENDOR] last. */
    val RETICLE_VENDORS: List<String> =
        RETICLE_PRESETS.map { it.vendor }.distinct().sortedBy { it == OTHER_RETICLE_VENDOR }

    /**
     * Names that saved sessions may still carry, mapped to the preset to load instead.
     */
    private val RETIRED_RETICLE_NAMES = mapOf(
        // Through v2.29 a preset's name was written by hand and often named the scope line or
        // model; since then it is built from vendor, model and version (ReticlePreset.name).
        "Burris Fullfield Plex (MOA, SFP)"                 to "Burris Plex (MOA, SFP)",
        "Burris Fullfield Ballistic E3 (MOA, SFP)"         to "Burris Ballistic E3 (MOA, SFP)",
        "Burris RT-3 Ballistic 3X (MOA, 3x)"               to "Burris RT-3 Ballistic 3X (MOA, 3×)",
        "Burris RT-6 Ballistic AR (MIL, SFP)"              to "Burris Ballistic AR (MIL, SFP)",
        "EOTech VUDU HC1 (MOA, SFP)"                       to "EOTech HC1 (MOA, SFP)",
        "EOTech VUDU MD6 (MOA, SFP)"                       to "EOTech MD6 (MOA, SFP)",
        "EOTech VUDU MR5 (MRAD, FFP)"                      to "EOTech MR5 (MRAD, FFP)",
        "EOTech VUDU 3-9×32 MR5 (MRAD, SFP)"               to "EOTech MR5 (MRAD, SFP)",
        "Firefield RapidStrike Circle Dot (MOA, SFP)"      to "Firefield Circle Dot (MOA, SFP)",
        "Firefield RapidStrike CR1 1-10x24 (MOA, SFP)"     to "Firefield CR1 (MOA, SFP)",
        "Holosun 510C (2 MOA / 65 MOA)"                    to "Holosun 510C (2 MOA dot / 65 MOA ring)",
        "Holosun 507 COMP (2 MOA / 8-20-32 MOA CRS)"       to "Holosun 507 COMP (2 MOA dot / 8-20-32 MOA rings)",
        "Holosun 507K (2 MOA / 32 MOA)"                    to "Holosun 507K (2 MOA dot / 32 MOA ring)",
        "Leupold VX-Freedom MOA-Ring 1.5-4x20 (MOA, SFP)"  to "Leupold MOA-Ring (MOA, SFP)",
        "Primary Arms GLx 2X ACSS CQB-M5 5.56 (MOA, 2×)"   to "Primary Arms ACSS CQB-M5 5.56 (MOA, 2×)",
        "SIG Sauer Tango SPR BDC1 (MOA, SFP)"              to "SIG Sauer BDC1 (MOA, SFP)",
        "SIG Sauer Tango SPR FL-4 (MOA, SFP)"              to "SIG Sauer FL-4 (MOA, SFP)",
        "SIG Sauer Tango-MSR MRAD Milling 2.0 (MRAD, FFP)" to "SIG Sauer Milling 2.0 (MRAD, FFP)",
        "SIG Sauer Tango-MSR MOA Milling 2.0 (MOA, FFP)"   to "SIG Sauer Milling 2.0 (MOA, FFP)",
        "Vortex Dead-Hold 2A BDC 1-4x24 (MOA, SFP)"        to "Vortex Dead-Hold 2A BDC (MOA, SFP)",
        "Vortex Strike Eagle AR-BDC3 (MOA, SFP)"           to "Vortex AR-BDC3 (MOA, SFP)",
        "Vortex VMR-3 Viper HD 3-15x44 (MOA, SFP)"         to "Vortex VMR-3 (MOA, SFP — Viper HD 3-15x44)",
        "Vortex VMR-3 Viper HD 3-15x44 (MRAD, SFP)"        to "Vortex VMR-3 (MRAD, SFP — Viper HD 3-15x44)",
        // v2.30 names, before the Viper HD 5-25x50 (calibrated at 20×) got presets of its own.
        "Vortex VMR-3 (MOA, SFP)"  to "Vortex VMR-3 (MOA, SFP — Viper HD 3-15x44)",
        "Vortex VMR-3 (MRAD, SFP)" to "Vortex VMR-3 (MRAD, SFP — Viper HD 3-15x44)",
        // Split by scope in v2.30; the single preset was calibrated at 12× like this one.
        "Vortex Dead-Hold BDC (MOA, SFP)" to "Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 4-12x44)",
        // Removed in v2.30: the same EBR-7C with a longer horizontal stadia.
        "Vortex EBR-7C Razor HD Gen II (MOA, FFP)"  to "Vortex EBR-7C (MOA, FFP)",
        "Vortex EBR-7C Razor HD Gen II (MRAD, FFP)" to "Vortex EBR-7C (MRAD, FFP)"
    )

    /** The reticle a saved name refers to; null for no reticle or a name that isn't known. */
    fun reticlePreset(name: String?): ReticlePreset? {
        val current = RETIRED_RETICLE_NAMES[name] ?: name
        return RETICLE_PRESETS.find { it.name == current }
    }

    /**
     * Common factory ammunition presets. BCs and MVs are nominal factory
     * averages — actual values vary by manufacturer, lot, barrel length, and
     * conditions. Treat these as starting points; users can edit any field
     * after loading a preset, which switches the selector back to Custom.
     */
    data class AmmoPreset(
        val name: String,
        val muzzleVelocityFps: Double,
        val ballisticCoeff: Double,
        val bulletWeightGr: Double,
        val sightHeightIn: Double,
        val vitalZoneIn: Double,
        val dragModel: DragModel = DragModel.G1,
        val category: AmmoCategory = AmmoCategory.RIFLE,
        val caliber: String = ""
    )

    val PRESETS: List<AmmoPreset> = listOf(
        // ── Rifle ─────────────────────────────────────────────────────────────────
        // .22 cal
        AmmoPreset("5.45×39 7N6 53gr",            2900.0, 0.351,  53.0, 2.6, 6.0, caliber = "5.45×39"),
        AmmoPreset("5.45×39 7N10 56gr",           2900.0, 0.351,  56.0, 2.6, 6.0, caliber = "5.45×39"),
        AmmoPreset("5.45×39 60gr FMJ (Tula)",     2936.0, 0.329,  60.0, 2.6, 6.0, caliber = "5.45×39"),
        AmmoPreset("5.45×39 60gr V-MAX",          2810.0, 0.285,  60.0, 2.6, 6.0, caliber = "5.45×39"),
        // .204 Ruger
        AmmoPreset("204 Ruger 32gr V-MAX",        4225.0, 0.210,  32.0, 2.6, 6.0, caliber = "204 Ruger"),
        AmmoPreset("204 Ruger 40gr V-MAX",        3900.0, 0.275,  40.0, 2.6, 6.0, caliber = "204 Ruger"),
        AmmoPreset("204 Ruger 45gr SP",           3625.0, 0.225,  45.0, 2.6, 6.0, caliber = "204 Ruger"),
        AmmoPreset("223 Rem 55gr FMJ",            3215.0, 0.202,  55.0, 2.6, 6.0, caliber = "223 Rem/5.56"),
        AmmoPreset("223 Rem 62gr FMJ BT",         3100.0, 0.265,  62.0, 2.6, 6.0, caliber = "223 Rem/5.56"),
        AmmoPreset("223 Rem 77gr SMK",            2700.0, 0.185,  77.0, 2.6, 6.0, DragModel.G7, caliber = "223 Rem/5.56"),
        AmmoPreset("223 Rem 55gr HP",             3240.0, 0.235,  55.0, 2.6, 6.0, caliber = "223 Rem/5.56"),
        AmmoPreset("223 Rem 69gr SMK",            2950.0, 0.191,  69.0, 2.6, 6.0, DragModel.G7, caliber = "223 Rem/5.56"),
        AmmoPreset("223 Rem 75gr BTHP",           2790.0, 0.220,  75.0, 2.6, 6.0, DragModel.G7, caliber = "223 Rem/5.56"),
        AmmoPreset("223 Rem 77gr HPBT (SBR)",    2750.0, 0.372,  77.0, 1.5, 6.0, caliber = "223 Rem/5.56"),
        AmmoPreset("224 Valkyrie 60gr V-MAX",     3200.0, 0.265,  60.0, 2.6, 6.0, caliber = "224 Valkyrie"),
        AmmoPreset("224 Valkyrie 75gr ELD-M",     3000.0, 0.240,  75.0, 2.6, 6.0, DragModel.G7, caliber = "224 Valkyrie"),
        AmmoPreset("224 Valkyrie 90gr SMK",       2700.0, 0.285,  90.0, 2.6, 6.0, DragModel.G7, caliber = "224 Valkyrie"),
        // 22 ARC — Hornady #81542/81539/81541/81544/81543 (24" test barrel) and Federal AE22ARC1/F22ARCFS3.
        // Muzzle velocities from each maker's product page. BCs: Hornady's published G1 values (62/75/88 gr:
        // .395/.467/.545; 80 gr ELD-X .485) and Federal's printed BCs, each reproducing that page's own
        // 100–500 yd velocity table within 1 fps in this solver. Hornady prints no BC for the 70 gr CX;
        // .393 is the G1 value that reproduces its velocity table (3125 → 2008 fps at 500 yd) within 1 fps.
        AmmoPreset("22 ARC 62gr ELD-VT V-Match",     3300.0, 0.395,  62.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("22 ARC 70gr CX Superformance",   3125.0, 0.393,  70.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("22 ARC 75gr ELD-M Black",        3075.0, 0.467,  75.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("22 ARC 75gr TMJ American Eagle", 2975.0, 0.400,  75.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("22 ARC 80gr ELD-X",              3010.0, 0.485,  80.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("22 ARC 88gr ELD-M",              2820.0, 0.545,  88.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("22 ARC 90gr Fusion",             2700.0, 0.424,  90.0, 2.6, 6.0, caliber = "22 ARC"),
        AmmoPreset("M193 (5.56×45)",              3250.0, 0.243,  55.0, 2.6, 6.0, caliber = "223 Rem/5.56"),
        AmmoPreset("M855 (5.56×45)",              3025.0, 0.304,  62.0, 2.6, 6.0, caliber = "223 Rem/5.56"),
        AmmoPreset("M855A1 EPR (5.56×45)",        3150.0, 0.152,  62.0, 2.6, 6.0, DragModel.G7, caliber = "223 Rem/5.56"),
        AmmoPreset("Mk262 Mod1 77gr OTM",         2848.0, 0.185,  77.0, 2.6, 6.0, DragModel.G7, caliber = "223 Rem/5.56"),
        // .243/6mm
        AmmoPreset("243 Win 55gr BT",             3850.0, 0.230,  55.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 80gr SP",             3330.0, 0.365,  80.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 95gr BT",             3100.0, 0.400,  95.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 100gr PP",            2960.0, 0.356, 100.0, 2.6, 6.0, caliber = "243 Win"),
        // 243 Win factory loads (added December 2026), muzzle velocity and G1 BC from each maker's own page:
        // Winchester (Varmint X 55 LF/58, Deer Season XP, Power Max Bonded; Super-X 80 PSP shares 3350/.255
        // with Remington's 80 PSP), Remington (AccuTip-V, Core-Lokt Copper/Tipped/PSP, Scirocco), Federal
        // (Trophy Copper, Fusion, Berger Hybrid Hunter — BCs reproduce Federal's velocity tables within 1 fps)
        // and Hornady (#83433, #80462, #80463, #8047 — Hornady's pages print no BC, so these are the G1
        // values that reproduce each page's 100–500 yd velocities within 2 fps). The same check corrected
        // two older entries: 80gr SP is Federal Power-Shok 243AS (.365, was .325) and 100gr PP is
        // Winchester Power-Point (.356, was .380).
        AmmoPreset("243 Win 55gr Varmint X Lead Free",3910.0, 0.195,  55.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 58gr Varmint X",         3850.0, 0.250,  58.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 75gr V-MAX Superformance",3580.0, 0.330,  75.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 75gr AccuTip-V",         3375.0, 0.330,  75.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 80gr PSP",               3350.0, 0.255,  80.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 85gr Trophy Copper",     3200.0, 0.391,  85.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 85gr Core-Lokt Copper",  3200.0, 0.233,  85.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 90gr ELD-X",             3150.0, 0.410,  90.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 90gr Scirocco",          3120.0, 0.390,  90.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 95gr SST Superformance", 3185.0, 0.355,  95.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 95gr Core-Lokt Tipped",  3140.0, 0.355,  95.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 95gr Deer Season XP",    3100.0, 0.363,  95.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 95gr Berger Hybrid Hunter",3050.0, 0.434,  95.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 95gr Fusion",            2980.0, 0.376,  95.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 100gr Core-Lokt PSP",    2960.0, 0.356, 100.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 100gr Power Max Bonded", 2960.0, 0.372, 100.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("243 Win 100gr InterLock BTSP",   2960.0, 0.405, 100.0, 2.6, 6.0, caliber = "243 Win"),
        AmmoPreset("6mm ARC 103gr ELD-X",         2800.0, 0.258, 103.0, 2.6, 6.0, DragModel.G7, caliber = "6mm ARC"),
        AmmoPreset("6mm ARC 105gr BTHP",          2750.0, 0.253, 105.0, 2.6, 6.0, DragModel.G7, caliber = "6mm ARC"),
        AmmoPreset("6mm ARC 105gr FMJ Frontier",  2700.0, 0.530, 105.0, 2.6, 6.0, caliber = "6mm ARC"),
        AmmoPreset("6mm ARC 106gr TAP ELD-M",       2610.0, 0.580, 106.0, 2.6, 6.0, caliber = "6mm ARC"),
        AmmoPreset("6mm ARC 108gr ELD-M",         2750.0, 0.270, 108.0, 2.6, 6.0, DragModel.G7, caliber = "6mm ARC"),
        AmmoPreset("6mm CM 103gr ELD-X",          3050.0, 0.258, 103.0, 2.6, 6.0, DragModel.G7, caliber = "6mm CM"),
        AmmoPreset("6mm CM 108gr ELD-M",          2960.0, 0.270, 108.0, 2.6, 6.0, DragModel.G7, caliber = "6mm CM"),
        // 6mm Rem
        AmmoPreset("6mm Rem 80gr SP",             3470.0, 0.340,  80.0, 2.6, 6.0, caliber = "6mm Rem"),
        AmmoPreset("6mm Rem 100gr PSP",           3100.0, 0.414, 100.0, 2.6, 6.0, caliber = "6mm Rem"),
        AmmoPreset("6mm Rem 105gr BT",            3100.0, 0.430, 105.0, 2.6, 6.0, caliber = "6mm Rem"),
        // .257/25 cal
        // .257 Roberts
        AmmoPreset("257 Roberts 100gr SP",        2900.0, 0.360, 100.0, 2.6, 6.0, caliber = "257 Roberts"),
        AmmoPreset("257 Roberts 117gr SP",        2780.0, 0.370, 117.0, 2.6, 6.0, caliber = "257 Roberts"),
        AmmoPreset("257 Roberts +P 120gr",        2980.0, 0.391, 120.0, 2.6, 6.0, caliber = "257 Roberts"),
        AmmoPreset("25-06 Rem 87gr V-MAX",        3440.0, 0.400,  87.0, 2.6, 6.0, caliber = "25-06 Rem"),
        AmmoPreset("25-06 Rem 100gr BT",          3210.0, 0.418, 100.0, 2.6, 6.0, caliber = "25-06 Rem"),
        AmmoPreset("25-06 Rem 117gr SST",         2990.0, 0.370, 117.0, 2.6, 6.0, caliber = "25-06 Rem"),
        // .260/6.5mm
        AmmoPreset("6.5 Grendel 90gr TNT HP",     2880.0, 0.270,  90.0, 2.6, 6.0, caliber = "6.5 Grendel"),
        AmmoPreset("6.5 Grendel 123gr ELD-M",     2580.0, 0.263, 123.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 Grendel"),
        AmmoPreset("6.5 Grendel 130gr Hybrid",    2500.0, 0.284, 130.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 Grendel"),
        // 6.5×55 Swedish
        AmmoPreset("6.5×55 120gr SP",             2780.0, 0.416, 120.0, 2.6, 6.0, caliber = "6.5×55"),
        AmmoPreset("6.5×55 140gr BTSP",           2625.0, 0.435, 140.0, 2.6, 6.0, caliber = "6.5×55"),
        AmmoPreset("6.5×55 156gr RN",             2430.0, 0.375, 156.0, 2.6, 6.0, caliber = "6.5×55"),
        AmmoPreset("260 Rem 120gr AccuTip",       2890.0, 0.480, 120.0, 2.6, 6.0, caliber = "260 Rem"),
        AmmoPreset("260 Rem 130gr ELD-M",         2875.0, 0.554, 130.0, 2.6, 6.0, caliber = "260 Rem"),
        AmmoPreset("260 Rem 140gr Core-Lokt",     2750.0, 0.435, 140.0, 2.6, 6.0, caliber = "260 Rem"),
        AmmoPreset("6.5 CM 120gr ELD-M",          2910.0, 0.245, 120.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 CM"),
        AmmoPreset("6.5 CM 129gr SST",            2810.0, 0.485, 129.0, 2.6, 6.0, caliber = "6.5 CM"),
        AmmoPreset("6.5 CM 130gr Berger Hybrid",  2875.0, 0.287, 130.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 CM"),
        AmmoPreset("6.5 CM 140gr ELD-M",          2710.0, 0.326, 140.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 CM"),
        AmmoPreset("6.5 CM 143gr ELD-X",          2700.0, 0.315, 143.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 CM"),
        AmmoPreset("6.5 CM 147gr ELD-M",          2695.0, 0.351, 147.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 CM"),
        AmmoPreset("6.5 PRC 143gr ELD-X",         2960.0, 0.315, 143.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 PRC"),
        AmmoPreset("6.5 PRC 147gr ELD-M",         2910.0, 0.352, 147.0, 2.6, 6.0, DragModel.G7, caliber = "6.5 PRC"),
        // .270/6.8mm
        AmmoPreset("270 Win 130gr BT",            3060.0, 0.337, 130.0, 2.6, 6.0, caliber = "270 Win"),
        AmmoPreset("270 Win 140gr AccuBond",      3100.0, 0.206, 140.0, 2.6, 6.0, DragModel.G7, caliber = "270 Win"),
        AmmoPreset("270 Win 150gr SP",            2800.0, 0.205, 150.0, 2.6, 6.0, DragModel.G7, caliber = "270 Win"),
        AmmoPreset("270 WSM 130gr BT",            3300.0, 0.433, 130.0, 2.6, 6.0, caliber = "270 WSM"),
        AmmoPreset("270 WSM 140gr AccuBond",      3100.0, 0.496, 140.0, 2.6, 6.0, caliber = "270 WSM"),
        AmmoPreset("270 WSM 150gr Silvertip",     3120.0, 0.496, 150.0, 2.6, 6.0, caliber = "270 WSM"),
        AmmoPreset("6.8 Western 165gr AccuBond LR", 2970.0, 0.344, 165.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 Western"),
        AmmoPreset("6.8 Western 170gr BST",       2920.0, 0.327, 170.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 Western"),
        AmmoPreset("6.8 Western 175gr SGK",       2835.0, 0.361, 175.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 Western"),
        AmmoPreset("6.8 SPC 100gr GMX",           2700.0, 0.138, 100.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 SPC"),
        AmmoPreset("6.8 SPC 110gr V-MAX",         2600.0, 0.186, 110.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 SPC"),
        AmmoPreset("6.8 SPC 115gr SMK OTM",       2625.0, 0.162, 115.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 SPC"),
        AmmoPreset("6.8 SPC 120gr SST",           2600.0, 0.202, 120.0, 2.6, 6.0, DragModel.G7, caliber = "6.8 SPC"),
        // .277 Fury / 6.8x51 — SIG's hybrid-case cartridge, developed for the Army's NGSW
        // program (XM7 rifle). Same .277" bore as 6.8 SPC/6.8 Western above, grouped together
        // like the 223/5.56 and 308/7.62x51 caliber pairs. All five loads are SIG's full
        // current commercial lineup, including the 113gr Hybrid Ball — the civilian-sold
        // solid-copper load derived from the military general-purpose round.
        AmmoPreset("277 Fury 130gr Venari SP",    2710.0, 0.409, 130.0, 2.6, 6.0, caliber = "277 Fury/6.8x51"),
        AmmoPreset("277 Fury 135gr Elite FMJ",    3000.0, 0.475, 135.0, 2.6, 6.0, caliber = "277 Fury/6.8x51"),
        AmmoPreset("277 Fury 150gr Elite AccuBond", 3120.0, 0.500, 150.0, 2.6, 6.0, caliber = "277 Fury/6.8x51"),
        AmmoPreset("277 Fury 155gr Hybrid Match",  3000.0, 0.549, 155.0, 2.6, 6.0, caliber = "277 Fury/6.8x51"),
        AmmoPreset("277 Fury 113gr Hybrid Ball",   3200.0, 0.330, 113.0, 2.6, 6.0, caliber = "277 Fury/6.8x51"),
        // .280/7mm-class
        // 280 Rem
        AmmoPreset("280 Rem 140gr BT",            3000.0, 0.269, 140.0, 2.6, 6.0, DragModel.G7, caliber = "280 Rem"),
        AmmoPreset("280 Rem 160gr AccuBond",      2840.0, 0.255, 160.0, 2.6, 6.0, DragModel.G7, caliber = "280 Rem"),
        AmmoPreset("280 Rem 175gr PP",            2645.0, 0.391, 175.0, 2.6, 6.0, caliber = "280 Rem"),
        // 280 Ackley Improved
        AmmoPreset("280 AI 140gr BT",             3150.0, 0.269, 140.0, 2.6, 6.0, DragModel.G7, caliber = "280 AI"),
        AmmoPreset("280 AI 162gr ELD-X",          2970.0, 0.336, 162.0, 2.6, 6.0, DragModel.G7, caliber = "280 AI"),
        AmmoPreset("280 AI 175gr PP",             2850.0, 0.456, 175.0, 2.6, 6.0, caliber = "280 AI"),
        // .284/7mm
        AmmoPreset("7mm Rem Mag 139gr",           3150.0, 0.235, 139.0, 2.6, 6.0, DragModel.G7, caliber = "7mm Rem Mag"),
        AmmoPreset("7mm Rem Mag 150gr BT",        3100.0, 0.250, 150.0, 2.6, 6.0, DragModel.G7, caliber = "7mm Rem Mag"),
        AmmoPreset("7mm Rem Mag 162gr ELD-X",     3084.0, 0.295, 162.0, 2.6, 6.0, DragModel.G7, caliber = "7mm Rem Mag"),
        AmmoPreset("7mm Rem Mag 175gr SP",        2860.0, 0.475, 175.0, 2.6, 6.0, caliber = "7mm Rem Mag"),
        AmmoPreset("7mm PRC 160gr CX",            2925.0, 0.315, 160.0, 2.6, 6.0, DragModel.G7, caliber = "7mm PRC"),
        AmmoPreset("7mm PRC 175gr ELD-X",         2860.0, 0.343, 175.0, 2.6, 6.0, DragModel.G7, caliber = "7mm PRC"),
        AmmoPreset("7mm PRC 180gr ELD-M",         2800.0, 0.352, 180.0, 2.6, 6.0, DragModel.G7, caliber = "7mm PRC"),
        // 7×57 Mauser
        AmmoPreset("7×57 Mauser 140gr SP",        2660.0, 0.330, 140.0, 2.6, 6.0, caliber = "7×57 Mauser"),
        AmmoPreset("7×57 Mauser 154gr SP",        2690.0, 0.356, 154.0, 2.6, 6.0, caliber = "7×57 Mauser"),
        AmmoPreset("7×57 Mauser 175gr PP",        2490.0, 0.347, 175.0, 2.6, 6.0, caliber = "7×57 Mauser"),
        AmmoPreset("7mm-08 139gr SST",            2950.0, 0.486, 139.0, 2.6, 6.0, caliber = "7mm-08"),
        AmmoPreset("7mm-08 140gr BT",             2825.0, 0.319, 140.0, 2.6, 6.0, DragModel.G7, caliber = "7mm-08"),
        AmmoPreset("7mm-08 140gr Fusion",         2850.0, 0.390, 140.0, 2.6, 6.0, caliber = "7mm-08"),
        AmmoPreset("7mm-08 150gr JSP",            2650.0, 0.408, 150.0, 2.6, 6.0, caliber = "7mm-08"),
        // .308/30-cal
        // 7.62×54R
        AmmoPreset("7.62×54R 148gr FMJ 7N1",     2838.0, 0.390, 148.0, 2.6, 6.0, caliber = "7.62×54R"),
        AmmoPreset("7.62×54R 150gr SP",           2900.0, 0.398, 150.0, 2.6, 6.0, caliber = "7.62×54R"),
        AmmoPreset("7.62×54R 174gr FMJ",          2600.0, 0.490, 174.0, 2.6, 6.0, caliber = "7.62×54R"),
        AmmoPreset("7.62×39 122gr FMJ",           2418.0, 0.257, 122.0, 2.6, 6.0, caliber = "7.62×39"),
        AmmoPreset("7.62×39 123gr HP",            2350.0, 0.270, 123.0, 2.6, 6.0, caliber = "7.62×39"),
        // Prvi Partizan (PPU) Subsonic, TRZ load PPS739, 182gr FMJBT. MV 1033 fps and BC .220
        // (unlabeled; treated as G1 — matches PPU's 945 fps @ 100 yd) from ppu-usa.com.
        AmmoPreset("7.62×39 182gr PPU FMJBT (subsonic)", 1033.0, 0.220, 182.0, 2.6, 6.0, caliber = "7.62×39"),
        AmmoPreset("30 Carbine 110gr FMJ",        1990.0, 0.166, 110.0, 2.6, 6.0, caliber = "30 Carbine"),
        AmmoPreset("30 Carbine 110gr FTX",        2000.0, 0.166, 110.0, 2.6, 6.0, caliber = "30 Carbine"),
        AmmoPreset("30 Carbine 125gr HC",         1950.0, 0.126, 125.0, 2.6, 6.0, caliber = "30 Carbine"),
        AmmoPreset("30-30 Win 150gr FP",          2390.0, 0.186, 150.0, 2.6, 6.0, caliber = "30-30 Win"),
        AmmoPreset("30-30 Win 160gr FTX",         2400.0, 0.330, 160.0, 2.6, 6.0, caliber = "30-30 Win"),
        AmmoPreset("30-30 Win 170gr FP",          2200.0, 0.227, 170.0, 2.6, 6.0, caliber = "30-30 Win"),
        // 300 Savage
        AmmoPreset("300 Savage 150gr PP",         2630.0, 0.330, 150.0, 2.6, 6.0, caliber = "300 Savage"),
        AmmoPreset("300 Savage 180gr SP",         2350.0, 0.383, 180.0, 2.6, 6.0, caliber = "300 Savage"),
        AmmoPreset("30-06 150gr SP",              2910.0, 0.310, 150.0, 2.6, 6.0, caliber = "30-06"),
        AmmoPreset("30-06 165gr BT",              2800.0, 0.225, 165.0, 2.6, 6.0, DragModel.G7, caliber = "30-06"),
        AmmoPreset("30-06 165gr SST",             2800.0, 0.420, 165.0, 2.6, 6.0, caliber = "30-06"),
        AmmoPreset("30-06 180gr SP",              2700.0, 0.205, 180.0, 2.6, 6.0, DragModel.G7, caliber = "30-06"),
        AmmoPreset("30-06 220gr RN",              2410.0, 0.300, 220.0, 2.6, 6.0, caliber = "30-06"),
        AmmoPreset("300 BLK 110gr V-MAX",         2375.0, 0.290, 110.0, 2.6, 6.0, caliber = "300 BLK"),
        AmmoPreset("300 BLK 125gr PPU",           2329.0, 0.325, 125.0, 2.6, 6.0, caliber = "300 BLK"),
        AmmoPreset("300 BLK 125gr SST (SBR)",    2200.0, 0.305, 125.0, 1.5, 6.0, caliber = "300 BLK"),
        AmmoPreset("300 BLK 147gr FMJ",           1920.0, 0.398, 147.0, 2.6, 6.0, caliber = "300 BLK"),
        AmmoPreset("300 BLK 200gr (subsonic)",    1050.0, 0.540, 200.0, 2.6, 6.0, caliber = "300 BLK"),
        AmmoPreset("300 BLK 220gr (subsonic)",    1045.0, 0.608, 220.0, 2.6, 6.0, caliber = "300 BLK"),
        AmmoPreset("300 BLK 220gr BT sub (SBR)", 1075.0, 0.472, 220.0, 1.5, 6.0, caliber = "300 BLK"),
        // .338/8.6mm BLK
        AmmoPreset("8.6 BLK 135gr CX",             2650.0, 0.193, 135.0, 2.6, 6.0, DragModel.G7, caliber = "8.6 BLK"),
        AmmoPreset("8.6 BLK 210gr Barnes TSX",      2000.0, 0.430, 210.0, 2.6, 6.0, caliber = "8.6 BLK"),
        AmmoPreset("8.6 BLK 250gr Sub-X (subsonic)",1050.0, 0.540, 250.0, 2.6, 6.0, caliber = "8.6 BLK"),
        AmmoPreset("8.6 BLK 300gr SMK (subsonic)",  1050.0, 0.750, 300.0, 2.6, 6.0, caliber = "8.6 BLK"),
        AmmoPreset("300 PRC 212gr ELD-X",         2860.0, 0.334, 212.0, 2.6, 6.0, DragModel.G7, caliber = "300 PRC"),
        AmmoPreset("300 PRC 225gr ELD-M",         2810.0, 0.391, 225.0, 2.6, 6.0, DragModel.G7, caliber = "300 PRC"),
        AmmoPreset("300 PRC 245gr Elite Hunter",  2720.0, 0.413, 245.0, 2.6, 6.0, DragModel.G7, caliber = "300 PRC"),
        AmmoPreset("300 PRC 250gr A-Tip",         2800.0, 0.442, 250.0, 2.6, 6.0, DragModel.G7, caliber = "300 PRC"),
        AmmoPreset("300 Win Mag 150gr PP",        3290.0, 0.310, 150.0, 2.6, 6.0, caliber = "300 Win Mag"),
        // Hornady American Whitetail #8204, 150gr InterLock SP. MV/BC both cross-verified
        // between Hornady's own fps product page (3275 fps) and their metric ballistics
        // chart (998 m/s = 3274 fps) and hornady.com/bc (G1 .338).
        AmmoPreset("300 Win Mag 150gr InterLock",  3275.0, 0.338, 150.0, 2.6, 6.0, caliber = "300 Win Mag"),
        // Prvi Partizan (PPU) item PP3002, 165gr PSPBT (pointed soft point boat tail —
        // "SPBT" on US retail listings, PPU's own site just calls the bullet type "SP").
        // MV 3051 fps and BC 0.228 G7 confirmed from LuckyGunner's product page (24" test
        // barrel); PPU's own site doesn't publish BC for this load.
        AmmoPreset("300 Win Mag 165gr PPU SPBT",   3051.0, 0.228, 165.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Hornady Superformance #820264, 165gr CX. MV cross-verified between Hornady's own
        // fps product page (3260 fps) and metric chart (994 m/s = 3261 fps); BC from
        // hornady.com/bc (G1 .440).
        AmmoPreset("300 Win Mag 165gr CX",         3260.0, 0.440, 165.0, 2.6, 6.0, caliber = "300 Win Mag"),
        // Hornady American Whitetail TIPPED #82024, 165gr SST (a 2026 "NEW!" product line
        // per hornady.com/bc — not to be confused with the plain, non-tipped 165gr SST loads
        // sold under other Hornady product lines). MV 3150 fps confirmed on Hornady's own
        // product page and independently by a retailer (ableammo.com); a couple of other
        // retailers list 3250 fps instead, but that figure doesn't trace to Hornady's own
        // site, so 3150 is treated as authoritative. BC from hornady.com/bc (G1 .447).
        AmmoPreset("300 Win Mag 165gr SST Tipped", 3150.0, 0.447, 165.0, 2.6, 6.0, caliber = "300 Win Mag"),
        AmmoPreset("300 Win Mag 168gr SMK",       3000.0, 0.235, 168.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Hornady Match #82043 (300 Win Mag 178gr ELD Match). MV from Hornady's own product
        // page (24" test barrel). BC is the bullet's own published G7 value (Hornady's #30178
        // 178gr ELD Match bullet, hornady.com/bc, Mach 2.25 / 2512 fps reference) since the
        // loaded-ammo page itself doesn't list a BC.
        AmmoPreset("300 Win Mag 178gr ELD Match",  2960.0, 0.275, 178.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Hornady Precision Hunter #82041, 178gr ELD-X. MV from Hornady's metric ballistics
        // chart (902 m/s = 2959 fps, item 82041); BC from hornady.com/bc (G1 .552 / G7 .278).
        AmmoPreset("300 Win Mag 178gr ELD-X",      2959.0, 0.278, 178.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Prvi Partizan (PPU) item PP3003, 180gr SPBT (US retail naming; PPU's own site
        // lists the bullet type plainly as "SP"). MV 2903 fps confirmed independently on
        // PPU's own site (885 m/s) and by multiple US retailers (LuckyGunner, Target Sports
        // USA). BC 0.413 (G1 — not explicitly labeled by PPU, but consistent with published
        // third-party ballistics tables for this load; PPU doesn't publish a G7 figure).
        AmmoPreset("300 Win Mag 180gr PPU SPBT",   2903.0, 0.413, 180.0, 2.6, 6.0, caliber = "300 Win Mag"),
        AmmoPreset("300 Win Mag 180gr AccuBond",  2950.0, 0.250, 180.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Hornady American Whitetail #82044, 180gr InterLock SP. MV from Hornady's metric
        // ballistics chart (902 m/s = 2959 fps); BC from hornady.com/bc (G1 .452).
        AmmoPreset("300 Win Mag 180gr InterLock",  2959.0, 0.452, 180.0, 2.6, 6.0, caliber = "300 Win Mag"),
        // Hornady Custom International #8206, same 180gr InterLock SP bullet as the American
        // Whitetail load above (identical MV/BC per Hornady's own metric chart — Custom
        // International is a separately catalogued export-market product line, not a
        // duplicate entry) — a distinct item number for the international market.
        AmmoPreset("300 Win Mag 180gr InterLock (Custom Intl)", 2959.0, 0.452, 180.0, 2.6, 6.0, caliber = "300 Win Mag"),
        // Hornady Superformance #82193, 180gr SST. MV from Hornady's metric ballistics chart
        // (954 m/s = 3131 fps); BC from hornady.com/bc (G1 .480).
        AmmoPreset("300 Win Mag 180gr SST",        3131.0, 0.480, 180.0, 2.6, 6.0, caliber = "300 Win Mag"),
        // Hornady Outfitter #821974, 180gr CX. MV from Hornady's metric ballistics chart
        // (902 m/s = 2959 fps); BC from hornady.com/bc (G1 .469).
        AmmoPreset("300 Win Mag 180gr CX",         2959.0, 0.469, 180.0, 2.6, 6.0, caliber = "300 Win Mag"),
        AmmoPreset("300 Win Mag 190gr SMK",       2950.0, 0.290, 190.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Hornady Match #82180 (300 Win Mag 195gr ELD Match). MV from Hornady's own product
        // page (24" test barrel). BC G7 corrected to 0.292 (was 0.294, an earlier misread) —
        // confirmed against Hornady's own hornady.com/bc table (G1 .584 / G7 .292).
        AmmoPreset("300 Win Mag 195gr ELD Match",  2930.0, 0.292, 195.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        AmmoPreset("300 Win Mag 200gr Partition", 2930.0, 0.245, 200.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        // Hornady Precision Hunter #82002, 200gr ELD-X. MV from Hornady's metric ballistics
        // chart (872 m/s = 2861 fps); BC from hornady.com/bc (G1 .597 / G7 .301).
        AmmoPreset("300 Win Mag 200gr ELD-X",      2861.0, 0.301, 200.0, 2.6, 6.0, DragModel.G7, caliber = "300 Win Mag"),
        AmmoPreset("300 WSM 150gr BT",            3300.0, 0.435, 150.0, 2.6, 6.0, caliber = "300 WSM"),
        AmmoPreset("300 WSM 180gr AccuBond",      2970.0, 0.250, 180.0, 2.6, 6.0, DragModel.G7, caliber = "300 WSM"),
        AmmoPreset("300 WSM 180gr Power Point",   2970.0, 0.474, 180.0, 2.6, 6.0, caliber = "300 WSM"),
        // .303 British
        AmmoPreset("303 British 150gr FMJ",       2700.0, 0.330, 150.0, 2.6, 6.0, caliber = "303 British"),
        AmmoPreset("303 British 174gr FMJ",       2540.0, 0.384, 174.0, 2.6, 6.0, caliber = "303 British"),
        AmmoPreset("303 British 180gr SP",        2460.0, 0.396, 180.0, 2.6, 6.0, caliber = "303 British"),
        AmmoPreset("M80 (7.62×51 NATO)",          2750.0, 0.398, 147.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 125gr SST (SBR)",     3250.0, 0.305, 125.0, 1.5, 6.0, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 150gr FMJ",           2820.0, 0.409, 150.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 155gr Palma",         2940.0, 0.219, 155.0, 2.6, 6.0, DragModel.G7, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 165gr BT",            2700.0, 0.450, 165.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 168gr SMK",           2650.0, 0.224, 168.0, 2.6, 6.0, DragModel.G7, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 175gr SMK",           2600.0, 0.250, 175.0, 2.6, 6.0, DragModel.G7, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 180gr SP",            2600.0, 0.383, 180.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 190gr Fusion (subsonic)", 1000.0, 0.494, 190.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        AmmoPreset("308 Win 200gr FMJBT (subsonic)",  1066.0, 0.235, 200.0, 2.6, 6.0, DragModel.G7, caliber = "308 Win/7.62x51"),
        // Prvi Partizan (PPU) 7.62×51 Subsonic, TRZ load PPS762, 200gr FMJBT. MV 1050 fps and BC
        // .429 (unlabeled; treated as G1 — matches PPU's 997 fps @ 100 yd) from ppu-usa.com.
        AmmoPreset("308 Win 200gr PPU FMJBT (subsonic)", 1050.0, 0.429, 200.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        // Remington Subsonic Rifle #27746 (29-27746), 205gr HP. MV 1050 fps and G1 BC .480
        // from remington.com product page.
        AmmoPreset("308 Win 205gr HP (subsonic)",     1050.0, 0.480, 205.0, 2.6, 6.0, caliber = "308 Win/7.62x51"),
        // .338
        // 338 ARC — Hornady's full factory lineup (hornady.com/338arc): BLACK #82273/#82271/#82274, Frontier #FR430, Subsonic #82272. MVs from
        // Hornady's product pages (16" test barrel; 24" for the Frontier FMJ). Hornady's
        // pages omit BCs — the G1 values are the retailer-listed figures, each checked
        // against Hornady's own 100–500 yd velocity table. Hornady publishes no BC for the
        // 285gr FMJ; .657 is LuckyGunner's figure derived from that table.
        AmmoPreset("338 ARC 170gr MonoFlex",      2075.0, 0.314, 170.0, 2.6, 6.0, caliber = "338 ARC"),
        AmmoPreset("338 ARC 175gr HP Match",      2075.0, 0.385, 175.0, 2.6, 6.0, caliber = "338 ARC"),
        AmmoPreset("338 ARC 215gr FTX",           1900.0, 0.376, 215.0, 2.6, 6.0, caliber = "338 ARC"),
        AmmoPreset("338 ARC 285gr FMJ Frontier (subsonic)", 1050.0, 0.657, 285.0, 2.6, 6.0, caliber = "338 ARC"),
        AmmoPreset("338 ARC 307gr Sub-X (subsonic)", 1050.0, 0.375, 307.0, 2.6, 6.0, caliber = "338 ARC"),
        // AAC (America's Ammunition Company) 338 ARC, Hornady-made bullets: 175gr OTM
        // AAC338ARCOTM1-20 and 300gr HPBT Match AAC338ARCHPBT1-20. MV and BC from AAC's
        // listed specs (BC unlabeled; treated as G1 — the 175gr's .385 matches Hornady's
        // own 175gr HP Match). No barrel length or velocity table published to cross-check.
        AmmoPreset("338 ARC 175gr AAC OTM",       2050.0, 0.385, 175.0, 2.6, 6.0, caliber = "338 ARC"),
        AmmoPreset("338 ARC 300gr AAC HPBT (subsonic)", 1000.0, 0.716, 300.0, 2.6, 6.0, caliber = "338 ARC"),
        // Federal Subsonic 338ARCSUB3, 325gr HP (a Fusion-derived bullet) — Federal's only
        // 338 ARC load as of 2026-11 (the "200-grain Fusion" on Federal's 338 ARC category
        // page has no listing; every 200gr Fusion SKU is 338 Federal). MV 1000 fps is
        // Federal's stated design velocity per retailer listings; Federal publishes no BC,
        // barrel length or velocity table. G1 .400 is an ESTIMATE (between Hornady's 307gr
        // Sub-X .375 and the 325gr's sectional density .406) — replace when published.
        AmmoPreset("338 ARC 325gr Federal HP (subsonic)", 1000.0, 0.400, 325.0, 2.6, 6.0, caliber = "338 ARC"),
        AmmoPreset("338 Win Mag 200gr AccuBond",  2960.0, 0.225, 200.0, 2.6, 6.0, DragModel.G7, caliber = "338 Win Mag"),
        AmmoPreset("338 Win Mag 225gr AccuBond",  2785.0, 0.249, 225.0, 2.6, 6.0, DragModel.G7, caliber = "338 Win Mag"),
        AmmoPreset("338 Win Mag 250gr Partition", 2650.0, 0.473, 250.0, 2.6, 6.0, caliber = "338 Win Mag"),
        AmmoPreset("338 Lapua 250gr SMK",         2950.0, 0.340, 250.0, 2.6, 6.0, DragModel.G7, caliber = "338 Lapua"),
        AmmoPreset("338 Lapua 285gr ELD-M",       2900.0, 0.405, 285.0, 2.6, 6.0, DragModel.G7, caliber = "338 Lapua"),
        AmmoPreset("338 Lapua 300gr SMK",         2650.0, 0.390, 300.0, 2.6, 6.0, DragModel.G7, caliber = "338 Lapua"),
        // .375
        AmmoPreset("375 H&H 250gr BT",            2900.0, 0.385, 250.0, 2.6, 6.0, caliber = "375 H&H"),
        AmmoPreset("375 H&H 270gr SP",            2690.0, 0.366, 270.0, 2.6, 6.0, caliber = "375 H&H"),
        AmmoPreset("375 H&H 300gr FMJ",           2530.0, 0.338, 300.0, 2.6, 6.0, caliber = "375 H&H"),
        // .35 cal
        // 35 Rem
        AmmoPreset("35 Rem 150gr FP",             2300.0, 0.186, 150.0, 2.6, 6.0, caliber = "35 Rem"),
        AmmoPreset("35 Rem 200gr SP",             2080.0, 0.200, 200.0, 2.6, 6.0, caliber = "35 Rem"),
        // 35 Whelen
        AmmoPreset("35 Whelen 200gr SP",          2910.0, 0.306, 200.0, 2.6, 6.0, caliber = "35 Whelen"),
        AmmoPreset("35 Whelen 225gr AccuBond",    2700.0, 0.430, 225.0, 2.6, 6.0, caliber = "35 Whelen"),
        AmmoPreset("35 Whelen 250gr Partition",   2400.0, 0.446, 250.0, 2.6, 6.0, caliber = "35 Whelen"),
        AmmoPreset("350 Legend 150gr",            2325.0, 0.223, 150.0, 2.6, 6.0, caliber = "350 Legend"),
        AmmoPreset("350 Legend 180gr",            2100.0, 0.200, 180.0, 2.6, 6.0, caliber = "350 Legend"),
        // 400 Legend — straight-wall hunting cartridge, Winchester's full current lineup.
        AmmoPreset("400 Legend 190gr Deer Season XP", 2400.0, 0.198, 190.0, 2.6, 6.0, caliber = "400 Legend"),
        AmmoPreset("400 Legend 215gr Power-Point", 2250.0, 0.206, 215.0, 2.6, 6.0, caliber = "400 Legend"),
        AmmoPreset("400 Legend 300gr Super Suppressed (subsonic)", 1060.0, 0.318, 300.0, 2.6, 6.0, caliber = "400 Legend"),
        // .45 cal rifle
        // 444 Marlin
        AmmoPreset("444 Marlin 240gr FP",         2350.0, 0.175, 240.0, 2.6, 6.0, caliber = "444 Marlin"),
        AmmoPreset("444 Marlin 265gr FP",         2325.0, 0.200, 265.0, 2.6, 6.0, caliber = "444 Marlin"),
        AmmoPreset("444 Marlin 300gr HP",         2050.0, 0.204, 300.0, 2.6, 6.0, caliber = "444 Marlin"),
        // 45-70 Govt
        AmmoPreset("45-70 Govt 300gr JHP",        1880.0, 0.185, 300.0, 2.6, 6.0, caliber = "45-70 Govt"),
        AmmoPreset("45-70 Govt 325gr FTX",        2050.0, 0.230, 325.0, 2.6, 6.0, caliber = "45-70 Govt"),
        AmmoPreset("45-70 Govt 405gr FP",         1330.0, 0.200, 405.0, 2.6, 6.0, caliber = "45-70 Govt"),
        AmmoPreset("45-70 Govt 500gr FP",         1200.0, 0.150, 500.0, 2.6, 6.0, caliber = "45-70 Govt"),
        AmmoPreset("450 Bushmaster 250gr FTX",    2200.0, 0.210, 250.0, 2.6, 6.0, caliber = "450 Bushmaster"),
        AmmoPreset("450 Bushmaster 260gr",        2180.0, 0.144, 260.0, 2.6, 6.0, caliber = "450 Bushmaster"),
        AmmoPreset("458 SOCOM 250gr XD",          2000.0, 0.190, 250.0, 2.6, 6.0, caliber = "458 SOCOM"),
        AmmoPreset("458 SOCOM 300gr BT",          1900.0, 0.250, 300.0, 2.6, 6.0, caliber = "458 SOCOM"),
        AmmoPreset("458 SOCOM 325gr FTX",         1800.0, 0.240, 325.0, 2.6, 6.0, caliber = "458 SOCOM"),
        AmmoPreset("458 SOCOM 350gr FMJ",         1650.0, 0.200, 350.0, 2.6, 6.0, caliber = "458 SOCOM"),
        // .50 Beowulf
        AmmoPreset("50 Beowulf 300gr GD JHP",     1870.0, 0.185, 300.0, 2.6, 6.0, caliber = "50 Beowulf"),
        AmmoPreset("50 Beowulf 325gr JHP",        1800.0, 0.178, 325.0, 2.6, 6.0, caliber = "50 Beowulf"),
        AmmoPreset("50 Beowulf 400gr JFP",        1800.0, 0.193, 400.0, 2.6, 6.0, caliber = "50 Beowulf"),
        // .50 BMG
        AmmoPreset("50 BMG A-MAX 750gr",          2820.0, 1.050, 750.0, 2.0, 6.0, caliber = "50 BMG"),
        AmmoPreset("50 BMG API 649gr",            2800.0, 0.650, 649.0, 2.0, 6.0, caliber = "50 BMG"),
        AmmoPreset("50 BMG CEB MTAC 660gr",       2800.0, 0.390, 660.0, 2.0, 6.0, DragModel.G7, caliber = "50 BMG"),
        AmmoPreset("50 BMG M33 Ball 660gr",       2900.0, 0.701, 660.0, 2.0, 6.0, caliber = "50 BMG"),
        // ── Rimfire ───────────────────────────────────────────────────────────────
        // .17 HMR
        AmmoPreset("17 HMR 17gr A17",             2650.0, 0.128,  17.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "17 HMR"),
        AmmoPreset("17 HMR 17gr TNT HP",          2550.0, 0.126,  17.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "17 HMR"),
        AmmoPreset("17 HMR 17gr V-MAX",           2550.0, 0.128,  17.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "17 HMR"),
        AmmoPreset("17 HMR 20gr XTP",             2375.0, 0.125,  20.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "17 HMR"),
        // .17 WSM
        AmmoPreset("17 WSM 20gr",                 3000.0, 0.185,  20.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "17 WSM"),
        AmmoPreset("17 WSM 25gr",                 2600.0, 0.230,  25.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "17 WSM"),
        // .22 LR — hypervelocity
        AmmoPreset("22 LR 33gr Yellow Jacket",     1500.0, 0.095,  33.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 38gr Super Maximum",     1700.0, 0.107,  38.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 32gr Stinger",           1640.0, 0.103,  32.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Velocitor",         1435.0, 0.125,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        // .22 LR — high velocity
        AmmoPreset("22 LR 36gr HP",                1280.0, 0.112,  36.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 36gr CCI Mini-Mag HP",   1260.0, 0.112,  36.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 38gr HP",                1260.0, 0.118,  38.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr CCI Mini-Mag HP",   1235.0, 0.124,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr CCI Mini-Mag RN",   1235.0, 0.126,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr CCI Gamepoint JSP", 1235.0, 0.122,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Winchester Super-X LRN", 1280.0, 0.126, 40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Winchester Power Point", 1280.0, 0.120, 40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Remington Golden Bullet", 1255.0, 0.118, 40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Federal Champion",  1240.0, 0.120,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        // .22 LR — standard/match
        AmmoPreset("22 LR 40gr Std Velocity",      1070.0, 0.120,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Eley Tenex",        1085.0, 0.140,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Lapua Center-X",    1083.0, 0.135,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr SK Standard Plus",  1083.0, 0.130,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        // .22 LR — subsonic
        AmmoPreset("22 LR 40gr CCI Subsonic Seg",  1050.0, 0.118,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 40gr Quiet (subsonic)",   710.0, 0.120,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        AmmoPreset("22 LR 60gr SSS (subsonic)",     950.0, 0.200,  60.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 LR"),
        // .22 WMR
        AmmoPreset("22 WMR 30gr VNT",              2200.0, 0.116,  30.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 WMR"),
        AmmoPreset("22 WMR 40gr JHP Maxi-Mag",    1875.0, 0.114,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 WMR"),
        AmmoPreset("22 WMR 40gr JHP Super-X",     1910.0, 0.116,  40.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 WMR"),
        AmmoPreset("22 WMR 45gr JHP Super-X",     1550.0, 0.140,  45.0, 2.6, 2.0, category = AmmoCategory.RIMFIRE, caliber = "22 WMR"),
        // ── Pistol ────────────────────────────────────────────────────────────────
        // 5.7×28mm
        AmmoPreset("5.7×28mm 27gr SS195LF",     1965.0, 0.095,  27.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "5.7×28mm"),
        AmmoPreset("5.7×28mm 40gr V-MAX",       1600.0, 0.200,  40.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "5.7×28mm"),
        // .32 cal
        AmmoPreset("32 ACP 60gr JHP",              1000.0, 0.100,  60.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "32 ACP"),
        AmmoPreset("32 ACP 71gr FMJ",               905.0, 0.112,  71.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "32 ACP"),
        AmmoPreset("327 Fed Mag 85gr FTX",          1400.0, 0.195,  85.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "327 Fed Mag"),
        AmmoPreset("327 Fed Mag 100gr JHP",         1400.0, 0.150, 100.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "327 Fed Mag"),
        AmmoPreset("327 Fed Mag 115gr SP",          1200.0, 0.165, 115.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "327 Fed Mag"),
        // .380 ACP
        AmmoPreset("380 ACP 85gr FTX Critical Def", 1000.0, 0.097, 85.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "380 ACP"),
        AmmoPreset("380 ACP 90gr FTX",           990.0, 0.099,  90.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "380 ACP"),
        AmmoPreset("380 ACP 90gr Gold Dot",     1040.0, 0.101,  90.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "380 ACP"),
        AmmoPreset("380 ACP 95gr FMJ",           955.0, 0.100,  95.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "380 ACP"),
        AmmoPreset("380 ACP 99gr HST",          1030.0, 0.110,  99.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "380 ACP"),
        // 9mm
        AmmoPreset("9mm 115 gr",          1180.0, 0.150, 115.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 115gr +P",        1300.0, 0.150, 115.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 115gr Critical Def",  1135.0, 0.129, 115.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 124 gr",          1110.0, 0.165, 124.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 124gr Critical Def", 1110.0, 0.134, 124.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 124gr Gold Dot",      1150.0, 0.134, 124.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 124gr HST",           1150.0, 0.150, 124.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 124gr HST +P",        1200.0, 0.150, 124.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm NATO 124 gr",             1180.0, 0.165, 124.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 135gr Critical Duty", 1160.0, 0.195, 135.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 147 gr (subsonic)",    990.0, 0.190, 147.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        // Prvi Partizan (PPU) 9mm Luger Subsonic, TRZ load PPS9, 158gr FMJ. MV 950 fps and BC
        // .160 (unlabeled; treated as G1) from ppu-usa.com.
        AmmoPreset("9mm 158gr PPU FMJ (subsonic)", 950.0, 0.160, 158.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        AmmoPreset("9mm 147gr HST",           1000.0, 0.200, 147.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "9mm"),
        // .38 Spl / .357
        AmmoPreset("38 Spl 110gr JHP",           990.0, 0.125, 110.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "38 Spl"),
        AmmoPreset("38 Spl 125gr JHP",           950.0, 0.150, 125.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "38 Spl"),
        AmmoPreset("38 Spl 125gr JHP +P",       975.0, 0.150, 125.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "38 Spl"),
        AmmoPreset("38 Spl 158gr LRN",           770.0, 0.165, 158.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "38 Spl"),
        AmmoPreset("38 Spl 158gr LSWCHP +P",     890.0, 0.165, 158.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "38 Spl"),
        AmmoPreset("357 Mag 125gr Gold Dot",   1450.0, 0.141, 125.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 Mag"),
        AmmoPreset("357 Mag 125gr XTP",        1500.0, 0.151, 125.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 Mag"),
        AmmoPreset("357 Mag 158gr JSP",        1235.0, 0.163, 158.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 Mag"),
        AmmoPreset("357 Mag 158gr XTP",        1240.0, 0.206, 158.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 Mag"),
        AmmoPreset("357 Mag 180gr JHP",          1100.0, 0.195, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 Mag"),
        AmmoPreset("357 SIG 125gr Gold Dot",     1350.0, 0.141, 125.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 SIG"),
        AmmoPreset("357 SIG 125gr HST",          1450.0, 0.150, 125.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 SIG"),
        AmmoPreset("357 SIG 135gr FlexLock",     1225.0, 0.153, 135.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "357 SIG"),
        // .40/10mm
        AmmoPreset("40 S&W 155gr JHP",       1205.0, 0.142, 155.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "40 S&W"),
        AmmoPreset("40 S&W 165gr FMJ",       1060.0, 0.155, 165.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "40 S&W"),
        AmmoPreset("40 S&W 165gr JHP",       1150.0, 0.145, 165.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "40 S&W"),
        AmmoPreset("40 S&W 180gr FMJ",       1000.0, 0.165, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "40 S&W"),
        AmmoPreset("40 S&W 180gr JHP",        1010.0, 0.155, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "40 S&W"),
        AmmoPreset("10mm 155gr XTP",          1410.0, 0.137, 155.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "10mm"),
        AmmoPreset("10mm 155gr XTP (full)",   1500.0, 0.137, 155.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "10mm"),
        AmmoPreset("10mm 180gr XTP",          1275.0, 0.164, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "10mm"),
        AmmoPreset("10mm 180gr XTP (full)",   1300.0, 0.164, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "10mm"),
        AmmoPreset("10mm 200gr Hard Cast",     1300.0, 0.194, 200.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "10mm"),
        AmmoPreset("10mm 200gr XTP",          1300.0, 0.199, 200.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "10mm"),
        // .44
        AmmoPreset("44 Spl 180gr XTP",          1000.0, 0.138, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Spl"),
        AmmoPreset("44 Spl 200gr Gold Dot",      875.0, 0.145, 200.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Spl"),
        AmmoPreset("44 Spl 240gr LFN",           750.0, 0.175, 240.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Spl"),
        AmmoPreset("44 Mag 180gr XTP",          1600.0, 0.138, 180.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Mag"),
        AmmoPreset("44 Mag 240gr JSP",          1180.0, 0.185, 240.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Mag"),
        AmmoPreset("44 Mag 240gr XTP",          1230.0, 0.205, 240.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Mag"),
        AmmoPreset("44 Mag 300gr XTP",          1200.0, 0.245, 300.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "44 Mag"),
        // .45
        AmmoPreset("45 ACP 185gr FMJ",        1000.0, 0.130, 185.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 ACP 185gr JHP",       1000.0, 0.130, 185.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 ACP 200gr JHP",       1080.0, 0.140, 200.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 ACP 230gr FMJ",        855.0, 0.162, 230.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 ACP 230gr Gold Dot",   890.0, 0.162, 230.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 ACP 230gr HST",        890.0, 0.162, 230.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 ACP 230gr JHP +P",     950.0, 0.162, 230.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 ACP"),
        AmmoPreset("45 Colt 200gr JHP",         1100.0, 0.130, 200.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 Colt"),
        AmmoPreset("45 Colt 250gr JHP",          780.0, 0.146, 250.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 Colt"),
        AmmoPreset("45 Colt 255gr LRN",         1000.0, 0.155, 255.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "45 Colt"),
        // .454/.500
        AmmoPreset("454 Casull 240gr XTP",         1900.0, 0.150, 240.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "454 Casull"),
        AmmoPreset("454 Casull 300gr XTP",         1650.0, 0.195, 300.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "454 Casull"),
        AmmoPreset("454 Casull 335gr WFN",         1600.0, 0.170, 335.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "454 Casull"),
        AmmoPreset("500 S&W 300gr FTX",            2075.0, 0.200, 300.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "500 S&W"),
        AmmoPreset("500 S&W 350gr XTP",            1912.0, 0.230, 350.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "500 S&W"),
        AmmoPreset("500 S&W 500gr XTP",            1425.0, 0.280, 500.0, 0.7, 4.0, category = AmmoCategory.PISTOL, caliber = "500 S&W"),
        // ── Shotgun ───────────────────────────────────────────────────────────────
        // 12ga slugs — smoothbore (sight height 0.5" bead; vital zone 8" for deer)
        AmmoPreset("12ga Foster 1oz 2¾\"",           1560.0, 0.068, 437.5, 0.5, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga Foster 1oz 3\" Mag",         1760.0, 0.068, 437.5, 0.5, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga TruBall 1oz 2¾\"",           1300.0, 0.068, 437.5, 0.5, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga Brenneke 1oz 2¾\"",          1476.0, 0.086, 437.5, 0.5, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        // 16ga slugs — smoothbore
        AmmoPreset("16ga Foster 1oz 2¾\"",            1600.0, 0.062, 437.5, 0.5, 8.0, category = AmmoCategory.SHOTGUN, caliber = "16ga"),
        // 12ga sabot slugs — rifled barrel (sight height 1.5" scope)
        AmmoPreset("12ga Sabot 300gr SST",            2000.0, 0.200, 300.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga Sabot 300gr Trophy Copper",  1900.0, 0.168, 300.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga Sabot 385gr AccuTip",        1850.0, 0.200, 385.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga Sabot 385gr Partition Gold", 1900.0, 0.190, 385.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        // 20ga slugs
        AmmoPreset("20ga Foster 7/8oz 2¾\"",          1600.0, 0.055, 383.0, 0.5, 8.0, category = AmmoCategory.SHOTGUN, caliber = "20ga"),
        AmmoPreset("20ga Sabot 275gr Trophy Bonded",  1900.0, 0.155, 275.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "20ga"),
        AmmoPreset("20ga Sabot 250gr SST",            1800.0, 0.140, 250.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "20ga"),
        AmmoPreset("20ga Sabot 260gr AccuTip",        1900.0, 0.140, 260.0, 2.6, 8.0, category = AmmoCategory.SHOTGUN, caliber = "20ga"),
        // .410 slug
        AmmoPreset("410 Slug 1/5oz 2½\"",             1830.0, 0.040,  87.5, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "410"),
        AmmoPreset("410 Slug 1/4oz 3\"",              1800.0, 0.042, 109.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "410"),
        AmmoPreset("410 000 Buck (per pellet)",        850.0, 0.083,  68.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "410"),
        AmmoPreset("410 00 Buck (per pellet)",         750.0, 0.078,  54.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "410"),
        // Buckshot — single-pellet ballistics; vital zone 4" (defensive)
        AmmoPreset("12ga 000 Buck (per pellet)",      1325.0, 0.083,  68.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga 00 Buck (per pellet)",       1325.0, 0.078,  54.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga #1 Buck (per pellet)",       1325.0, 0.072,  40.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("12ga #4 Buck (per pellet)",       1325.0, 0.058,  21.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "12ga"),
        AmmoPreset("20ga 00 Buck (per pellet)",       1200.0, 0.078,  54.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "20ga"),
        AmmoPreset("20ga #3 Buck (per pellet)",       1200.0, 0.063,  30.0, 0.5, 4.0, category = AmmoCategory.SHOTGUN, caliber = "20ga")
    )

    /**
     * Standard G1 drag coefficient table — the 79-point Mach 0–5 tabulation of the
     * G1 reference projectile that published G1 BCs are defined against. Do not
     * thin or retune it: BallisticsTest checks the engine against factory velocity
     * tables, which only reproduce with the reference values.
     */
    private val G1 = listOf(
        0.000 to 0.2629, 0.050 to 0.2558, 0.100 to 0.2487, 0.150 to 0.2413,
        0.200 to 0.2344, 0.250 to 0.2278, 0.300 to 0.2214, 0.350 to 0.2155,
        0.400 to 0.2104, 0.450 to 0.2061, 0.500 to 0.2032, 0.550 to 0.2020,
        0.600 to 0.2034, 0.700 to 0.2165, 0.725 to 0.2230, 0.750 to 0.2313,
        0.775 to 0.2417, 0.800 to 0.2546, 0.825 to 0.2706, 0.850 to 0.2901,
        0.875 to 0.3136, 0.900 to 0.3415, 0.925 to 0.3734, 0.950 to 0.4084,
        0.975 to 0.4448, 1.000 to 0.4805, 1.025 to 0.5136, 1.050 to 0.5427,
        1.075 to 0.5677, 1.100 to 0.5883, 1.125 to 0.6053, 1.150 to 0.6191,
        1.200 to 0.6393, 1.250 to 0.6518, 1.300 to 0.6589, 1.350 to 0.6621,
        1.400 to 0.6625, 1.450 to 0.6607, 1.500 to 0.6573, 1.550 to 0.6528,
        1.600 to 0.6474, 1.650 to 0.6413, 1.700 to 0.6347, 1.750 to 0.6280,
        1.800 to 0.6210, 1.850 to 0.6141, 1.900 to 0.6072, 1.950 to 0.6003,
        2.000 to 0.5934, 2.050 to 0.5867, 2.100 to 0.5804, 2.150 to 0.5743,
        2.200 to 0.5685, 2.250 to 0.5630, 2.300 to 0.5577, 2.350 to 0.5527,
        2.400 to 0.5481, 2.450 to 0.5438, 2.500 to 0.5397, 2.600 to 0.5325,
        2.700 to 0.5264, 2.800 to 0.5211, 2.900 to 0.5168, 3.000 to 0.5133,
        3.100 to 0.5105, 3.200 to 0.5084, 3.300 to 0.5067, 3.400 to 0.5054,
        3.500 to 0.5040, 3.600 to 0.5030, 3.700 to 0.5022, 3.800 to 0.5016,
        3.900 to 0.5010, 4.000 to 0.5006, 4.200 to 0.4998, 4.400 to 0.4995,
        4.600 to 0.4992, 4.800 to 0.4990, 5.000 to 0.4988
    )

    /**
     * Standard G7 drag coefficient table (long boat-tail reference projectile) —
     * the 84-point Mach 0–5 tabulation that published G7 BCs are defined against.
     */
    private val G7 = listOf(
        0.000 to 0.1198, 0.050 to 0.1197, 0.100 to 0.1196, 0.150 to 0.1194,
        0.200 to 0.1193, 0.250 to 0.1194, 0.300 to 0.1194, 0.350 to 0.1194,
        0.400 to 0.1193, 0.450 to 0.1193, 0.500 to 0.1194, 0.550 to 0.1193,
        0.600 to 0.1194, 0.650 to 0.1197, 0.700 to 0.1202, 0.725 to 0.1207,
        0.750 to 0.1215, 0.775 to 0.1226, 0.800 to 0.1242, 0.825 to 0.1266,
        0.850 to 0.1306, 0.875 to 0.1368, 0.900 to 0.1464, 0.925 to 0.1660,
        0.950 to 0.2054, 0.975 to 0.2993, 1.000 to 0.3803, 1.025 to 0.4015,
        1.050 to 0.4043, 1.075 to 0.4034, 1.100 to 0.4014, 1.125 to 0.3987,
        1.150 to 0.3955, 1.200 to 0.3884, 1.250 to 0.3810, 1.300 to 0.3732,
        1.350 to 0.3657, 1.400 to 0.3580, 1.500 to 0.3440, 1.550 to 0.3376,
        1.600 to 0.3315, 1.650 to 0.3260, 1.700 to 0.3209, 1.750 to 0.3160,
        1.800 to 0.3117, 1.850 to 0.3078, 1.900 to 0.3042, 1.950 to 0.3010,
        2.000 to 0.2980, 2.050 to 0.2951, 2.100 to 0.2922, 2.150 to 0.2892,
        2.200 to 0.2864, 2.250 to 0.2835, 2.300 to 0.2807, 2.350 to 0.2779,
        2.400 to 0.2752, 2.450 to 0.2725, 2.500 to 0.2697, 2.550 to 0.2670,
        2.600 to 0.2643, 2.650 to 0.2615, 2.700 to 0.2588, 2.750 to 0.2561,
        2.800 to 0.2533, 2.850 to 0.2506, 2.900 to 0.2479, 2.950 to 0.2451,
        3.000 to 0.2424, 3.100 to 0.2368, 3.200 to 0.2313, 3.300 to 0.2258,
        3.400 to 0.2205, 3.500 to 0.2154, 3.600 to 0.2106, 3.700 to 0.2060,
        3.800 to 0.2017, 3.900 to 0.1975, 4.000 to 0.1935, 4.200 to 0.1861,
        4.400 to 0.1793, 4.600 to 0.1730, 4.800 to 0.1672, 5.000 to 0.1618
    )

    // Primitive-array copies of the drag tables: cd() runs once per integrator
    // step (~1M calls per calculateMpbr), so lookups must not box or allocate.
    private val G1_MACH = DoubleArray(G1.size) { G1[it].first }
    private val G1_CD   = DoubleArray(G1.size) { G1[it].second }
    private val G7_MACH = DoubleArray(G7.size) { G7[it].first }
    private val G7_CD   = DoubleArray(G7.size) { G7[it].second }

    // internal (not private) so unit tests can pin the drag-table interpolation.
    internal fun cd(model: DragModel, mach: Double): Double {
        val machs = if (model == DragModel.G1) G1_MACH else G7_MACH
        val cds   = if (model == DragModel.G1) G1_CD   else G7_CD
        val last = machs.size - 1
        if (mach <= machs[0])    return cds[0]
        if (mach >= machs[last]) return cds[last]
        // Binary search for the bracketing pair: machs[lo] <= mach < machs[hi].
        var lo = 0
        var hi = last
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (machs[mid] <= mach) lo = mid else hi = mid
        }
        val t = (mach - machs[lo]) / (machs[hi] - machs[lo])
        return cds[lo] + t * (cds[hi] - cds[lo])
    }

    /**
     * Atmospheric conditions. All defaults match ICAO standard sea level so
     * leaving them untouched reproduces the original behaviour exactly.
     */
    data class Atmosphere(
        val altitudeFt: Double   = 0.0,
        val temperatureF: Double = 59.0,
        val humidityPct: Double  = 0.0
    ) {
        /** Air density / standard sea-level air density. */
        fun densityRatio(): Double {
            // Pressure at altitude (ICAO troposphere model).
            val pInHg = P_STD_INHG * (1.0 - 6.8756e-6 * altitudeFt).pow(5.2559)
            // Water-vapor partial pressure via Magnus saturation formula.
            val tC        = (temperatureF - 32.0) * 5.0 / 9.0
            val pSatHPa   = 6.1078 * exp(17.27 * tC / (tC + 237.3))
            val pSatInHg  = pSatHPa * 0.02953
            val pVapor    = (humidityPct / 100.0) * pSatInHg

            val tR        = temperatureF + 459.67
            val pressureR = pInHg / P_STD_INHG
            val tempR     = T_STD_RANKINE / tR
            // Humid air is less dense than dry air at the same P, T:
            //   ρ_humid / ρ_dry = 1 - 0.378 * (P_vapor / P_total)
            val humidityF = 1.0 - 0.378 * pVapor / pInHg
            return pressureR * tempR * humidityF
        }

        /** Speed of sound in dry air at this temperature (ft/s). */
        fun speedOfSound(): Double {
            val tR = temperatureF + 459.67
            return SPEED_OF_SOUND_STD * sqrt(tR / T_STD_RANKINE)
        }

        companion object { val STANDARD = Atmosphere() }
    }

    data class TrajectoryPoint(
        val rangeYards: Double,
        val heightInches: Double,
        val lateralInches: Double,  // positive = downwind (right for left-to-right wind)
        val velocityFps: Double,
        val timeSeconds: Double
    )

    fun simulate(
        muzzleVelocity: Double,
        ballisticCoeff: Double,
        sightHeightIn: Double,
        launchAngleRad: Double,
        dragModel: DragModel       = DragModel.G1,
        atmosphere: Atmosphere     = Atmosphere.STANDARD,
        windSpeedMph: Double       = 0.0,   // full-value crosswind; positive = left-to-right
        headwindMph: Double        = 0.0,   // positive = headwind (into the shot), negative = tailwind
        maxRangeYards: Double      = 1500.0,
        dt: Double                 = 0.0005
    ): List<TrajectoryPoint> {
        val sightHeightFt = sightHeightIn / 12.0
        val rhoRatio      = atmosphere.densityRatio()
        val ss            = atmosphere.speedOfSound()
        val dragCoef      = DRAG_K * rhoRatio / ballisticCoeff
        val windFps       = windSpeedMph * (5280.0 / 3600.0)
        val headwindFps   = headwindMph * (5280.0 / 3600.0)

        var x  = 0.0
        var y  = -sightHeightFt
        var z  = 0.0            // lateral displacement (ft)
        var vx = muzzleVelocity * cos(launchAngleRad)
        var vy = muzzleVelocity * sin(launchAngleRad)
        var vz = 0.0            // lateral velocity starts at zero
        var t  = 0.0
        val maxX = maxRangeYards * 3.0
        val out  = ArrayList<TrajectoryPoint>(maxRangeYards.toInt() + 4)
        var nextSampleX = 0.0

        while (x < maxX) {
            // Velocity relative to the air mass (crosswind shifts the z component,
            // headwind/tailwind the x component — air moving toward the shooter
            // adds to the bullet's airspeed, so drag rises into a headwind)
            val rx   = vx + headwindFps
            val ry   = vy
            val rz   = vz - windFps
            val vRel = sqrt(rx * rx + ry * ry + rz * rz)
            if (vRel < 100.0) break
            if (vx < 1.0) break     // horizontal velocity exhausted (low-BC rounds at terminal velocity)
            val mach = vRel / ss
            val cdv  = cd(dragModel, mach)
            val aMag = dragCoef * vRel * vRel * cdv
            val ax   = -aMag * (rx / vRel)
            val ay   = -aMag * (ry / vRel) - G
            val az   = -aMag * (rz / vRel)

            vx += ax * dt
            vy += ay * dt
            vz += az * dt
            x  += vx * dt
            y  += vy * dt
            z  += vz * dt
            t  += dt

            if (x >= nextSampleX) {
                // Report ground-frame speed, not vRel: drag needs airspeed, but
                // the velocity/energy a target sees is ground speed — a headwind
                // raises vRel while actually costing the bullet energy.
                val vGround = sqrt(vx * vx + vy * vy + vz * vz)
                out.add(TrajectoryPoint(x / 3.0, y * 12.0, z * 12.0, vGround, t))
                nextSampleX += 3.0
            }
        }
        return out
    }

    data class MpbrResult(
        val nearZeroYards: Double,
        val farZeroYards: Double,
        val maxOrdinateInches: Double,
        val maxOrdinateRangeYards: Double,
        val mpbrYards: Double,
        val boreAngleMoa: Double,
        val energyAtMuzzleFtLb: Double,
        val velocityAtNearZeroFps: Double,
        val energyAtNearZeroFtLb: Double,
        val velocityAtFarZeroFps: Double,
        val energyAtFarZeroFtLb: Double,
        val energyAtMpbrFtLb: Double,
        val trajectoryTable: List<TrajectoryRow>,
        val rawTrajectory: List<TrajectoryPoint>    // on-screen target-distance lookup; not saved/printed
    )

    /** One sampled row of a trajectory table at a clean range step. */
    data class TrajectoryRow(
        val rangeYards: Int,
        val dropInches: Double,         // = -heightInches; positive = below LOS
        val holdoverMoa: Double,        // positive = hold over, negative = hold under
        val holdoverMil: Double,
        val driftInches: Double,        // positive = downwind
        val driftMoa: Double,
        val driftMil: Double,
        val velocityFps: Double,
        val energyFtLb: Double,         // 0 if bullet weight unknown
        val momentumLbFps: Double,      // 0 if bullet weight unknown
        val timeSeconds: Double
    )

    private const val GRAINS_PER_LB = 7000.0

    /** KE = ½ m v² in ft·lb when m is in slugs (lb·s²/ft) and v in ft/s. */
    private fun energyFtLb(weightGr: Double, vFps: Double): Double {
        if (weightGr <= 0.0) return 0.0
        val massSlug = (weightGr / GRAINS_PER_LB) / G   // lb_mass → slug
        return 0.5 * massSlug * vFps * vFps
    }

    /** Linear momentum in lb·ft/s using lb_mass for shooter-friendly units. */
    private fun momentumLbFps(weightGr: Double, vFps: Double): Double {
        if (weightGr <= 0.0) return 0.0
        return (weightGr / GRAINS_PER_LB) * vFps
    }

    /**
     * Sample a simulated trajectory at every `stepYards` and return clean rows.
     * Values between the underlying yard-sampled points are linearly interpolated
     * so the output rows fall exactly on the requested ranges.
     */
    fun trajectoryTable(
        traj: List<TrajectoryPoint>,
        bulletWeightGr: Double,
        stepYards: Int = 50,
        maxYards: Int  = 500,
        minYards: Int  = 0
    ): List<TrajectoryRow> {
        if (traj.isEmpty()) return emptyList()
        val rows = ArrayList<TrajectoryRow>(maxYards / stepYards + 1)
        var i = 0
        var target = stepYards
        while (target < minYards) target += stepYards   // skip rows before minYards
        while (target <= maxYards && i < traj.size - 1) {
            while (i < traj.size - 1 && traj[i + 1].rangeYards < target) i++
            if (i >= traj.size - 1) break
            val a = traj[i]
            val b = traj[i + 1]
            val span = b.rangeYards - a.rangeYards
            val t = if (span > 0) (target - a.rangeYards) / span else 0.0
            val height   = a.heightInches   + t * (b.heightInches   - a.heightInches)
            val lateral  = a.lateralInches  + t * (b.lateralInches  - a.lateralInches)
            val velocity = a.velocityFps    + t * (b.velocityFps    - a.velocityFps)
            val time     = a.timeSeconds    + t * (b.timeSeconds    - a.timeSeconds)
            val drop     = -height
            // 1 MOA = 1.0472" per 100 yd; 1 mil = range_yd * 0.036"
            val moa      = drop    * 100.0 / (target * 1.0472)
            val mil      = drop    / (target * 0.036)
            val driftMoa = lateral * 100.0 / (target * 1.0472)
            val driftMil = lateral / (target * 0.036)
            rows.add(
                TrajectoryRow(
                    rangeYards    = target,
                    dropInches    = drop,
                    holdoverMoa   = moa,
                    holdoverMil   = mil,
                    driftInches   = lateral,
                    driftMoa      = driftMoa,
                    driftMil      = driftMil,
                    velocityFps   = velocity,
                    energyFtLb    = energyFtLb(bulletWeightGr, velocity),
                    momentumLbFps = momentumLbFps(bulletWeightGr, velocity),
                    timeSeconds   = time
                )
            )
            target += stepYards
        }
        return rows
    }

    fun calculateMpbr(
        muzzleVelocity: Double,
        ballisticCoeff: Double,
        sightHeightIn: Double,
        vitalZoneDiameterIn: Double,
        bulletWeightGr: Double     = 0.0,
        dragModel: DragModel       = DragModel.G1,
        atmosphere: Atmosphere     = Atmosphere.STANDARD,
        windSpeedMph: Double       = 0.0,
        headwindMph: Double        = 0.0,
        tableStepYards: Int        = 50,
        tableMaxYards: Int         = 500,
        tableMinYards: Int         = 0
    ): MpbrResult {
        require(muzzleVelocity      > 0)  { "muzzle velocity must be positive" }
        require(ballisticCoeff      > 0)  { "BC must be positive" }
        require(sightHeightIn       >= 0) { "sight height must be ≥ 0" }
        require(vitalZoneDiameterIn > 0)  { "vital zone must be positive" }
        require(bulletWeightGr      >= 0) { "bullet weight must be ≥ 0" }
        // Below this the bullet spends most of its flight decelerating toward — then
        // riding — its drag-limited terminal fall speed (typically ~300 ft/s) rather than
        // flying flat: horizontal velocity bleeds off far faster than vertical velocity
        // builds, so total speed can *increase* with range and drop/holdover values blow
        // up to thousands of MOA well inside any normal table range. The point-blank-range
        // model assumes a flat-fire trajectory throughout, which no longer holds — even the
        // slowest cataloged subsonic loads run 700+ fps, so 400 fps leaves generous margin
        // without accepting inputs no real firearm produces.
        require(muzzleVelocity      >= 400.0) {
            "Muzzle velocity is unrealistically low for a flat-fire trajectory (minimum 400 fps)."
        }

        val rIn = vitalZoneDiameterIn / 2.0

        var lo = 0.0
        var hi = 0.05

        repeat(50) {
            val mid  = (lo + hi) / 2.0
            // Headwind changes drag and therefore the vertical arc, so the
            // bore-angle search must see it; crosswind stays omitted here
            // (its vertical effect in a point-mass model is nil).
            val traj = simulate(muzzleVelocity, ballisticCoeff, sightHeightIn, mid,
                                dragModel, atmosphere, headwindMph = headwindMph)
            val peak = traj.maxOfOrNull { it.heightInches } ?: 0.0
            if (peak > rIn) hi = mid else lo = mid
        }
        val angle = (lo + hi) / 2.0

        val traj = simulate(
            muzzleVelocity, ballisticCoeff, sightHeightIn, angle,
            dragModel, atmosphere, windSpeedMph, headwindMph,
            maxRangeYards = 2000.0, dt = 0.0002
        )

        var nearZero      = 0.0
        var farZero       = 0.0
        var peakHt        = Double.NEGATIVE_INFINITY
        var peakRng       = 0.0
        var mpbr          = 0.0
        var velAtNearZero = 0.0
        var velAtFarZero  = 0.0
        var velAtMpbr     = 0.0
        var foundNear     = false
        var foundFar      = false

        for (i in 1 until traj.size) {
            val a = traj[i - 1]
            val b = traj[i]
            if (b.heightInches > peakHt) { peakHt = b.heightInches; peakRng = b.rangeYards }

            if (!foundNear && a.heightInches <= 0.0 && b.heightInches > 0.0) {
                nearZero = lerp(a.rangeYards, b.rangeYards, a.heightInches, b.heightInches, 0.0)
                val span = b.rangeYards - a.rangeYards
                val f    = if (span > 0) (nearZero - a.rangeYards) / span else 0.0
                velAtNearZero = a.velocityFps + f * (b.velocityFps - a.velocityFps)
                foundNear = true
            }
            if (foundNear && !foundFar && a.heightInches >= 0.0 && b.heightInches < 0.0) {
                farZero = lerp(a.rangeYards, b.rangeYards, a.heightInches, b.heightInches, 0.0)
                val span = b.rangeYards - a.rangeYards
                val f    = if (span > 0) (farZero - a.rangeYards) / span else 0.0
                velAtFarZero = a.velocityFps + f * (b.velocityFps - a.velocityFps)
                foundFar = true
            }
            if (foundFar && a.heightInches >= -rIn && b.heightInches < -rIn) {
                mpbr = lerp(a.rangeYards, b.rangeYards, a.heightInches, b.heightInches, -rIn)
                val span = b.rangeYards - a.rangeYards
                val f    = if (span > 0) (mpbr - a.rangeYards) / span else 0.0
                velAtMpbr = a.velocityFps + f * (b.velocityFps - a.velocityFps)
                break
            }
        }

        // At very low muzzle velocity / BC combinations the bullet decelerates below the
        // simulator's terminal-velocity cutoff (see `vRel < 100.0` in simulate()) within a
        // few yards, so it never climbs back through the line of sight. Near/far zero, MPBR,
        // and everything derived from them would otherwise silently come back as 0 or other
        // meaningless values instead of failing loudly.
        require(foundFar) {
            "No usable trajectory: at this muzzle velocity and BC, the bullet never reaches " +
                "a far zero for the given sight height and vital zone. Try a more realistic " +
                "muzzle velocity."
        }

        val table = trajectoryTable(traj, bulletWeightGr, tableStepYards, tableMaxYards, tableMinYards)

        return MpbrResult(
            nearZeroYards         = nearZero,
            farZeroYards          = farZero,
            maxOrdinateInches     = peakHt,
            maxOrdinateRangeYards = peakRng,
            mpbrYards             = mpbr,
            boreAngleMoa          = angle * (180.0 / PI) * 60.0,
            energyAtMuzzleFtLb    = energyFtLb(bulletWeightGr, muzzleVelocity),
            velocityAtNearZeroFps = velAtNearZero,
            energyAtNearZeroFtLb  = energyFtLb(bulletWeightGr, velAtNearZero),
            velocityAtFarZeroFps  = velAtFarZero,
            energyAtFarZeroFtLb   = energyFtLb(bulletWeightGr, velAtFarZero),
            energyAtMpbrFtLb      = energyFtLb(bulletWeightGr, velAtMpbr),
            trajectoryTable       = table,
            rawTrajectory         = traj
        )
    }

    /** Interpolate the high-res trajectory at an arbitrary range for on-screen display. */
    fun trajectoryAt(
        traj: List<TrajectoryPoint>,
        rangeYards: Int,
        bulletWeightGr: Double = 0.0
    ): TrajectoryRow? {
        if (traj.isEmpty() || rangeYards <= 0) return null
        var i = 0
        while (i < traj.size - 1 && traj[i + 1].rangeYards < rangeYards) i++
        if (i >= traj.size - 1) return null
        val a    = traj[i]; val b = traj[i + 1]
        val span = b.rangeYards - a.rangeYards
        val f    = if (span > 0) (rangeYards - a.rangeYards) / span else 0.0
        val height   = a.heightInches   + f * (b.heightInches   - a.heightInches)
        val lateral  = a.lateralInches  + f * (b.lateralInches  - a.lateralInches)
        val velocity = a.velocityFps    + f * (b.velocityFps    - a.velocityFps)
        val time     = a.timeSeconds    + f * (b.timeSeconds     - a.timeSeconds)
        val drop     = -height
        val moa      = drop    * 100.0 / (rangeYards * 1.0472)
        val mil      = drop    / (rangeYards * 0.036)
        val driftMoa = lateral * 100.0 / (rangeYards * 1.0472)
        val driftMil = lateral / (rangeYards * 0.036)
        return TrajectoryRow(rangeYards, drop, moa, mil, lateral, driftMoa, driftMil,
            velocity, energyFtLb(bulletWeightGr, velocity),
            momentumLbFps(bulletWeightGr, velocity), time)
    }

    private fun lerp(x0: Double, x1: Double, y0: Double, y1: Double, yTarget: Double): Double {
        if (y1 == y0) return x0
        val t = (yTarget - y0) / (y1 - y0)
        return x0 + t * (x1 - x0)
    }
}
