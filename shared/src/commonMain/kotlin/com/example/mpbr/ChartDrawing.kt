package com.example.mpbr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Reticle illustration and DOPE chart drawing, shared by Android and iOS.
 * Moved verbatim from MainActivity.kt (Phase 2 of the iOS port): the only edits were
 * mechanical API renames from android.graphics to the ChartCanvas layer
 * (ChartCanvas.kt) and String.format(Locale.US, …) → String.fmt(…) (Fmt.kt).
 * All reticle geometry conventions documented in CLAUDE.md apply here unchanged.
 */

/** Unit conversions used by the UI and the metric DOPE chart. */
object Units {
    const val YD_TO_M    = 0.9144
    const val IN_TO_CM   = 2.54
    const val IN_TO_MM   = 25.4
    const val FT_TO_M    = 0.3048   // also fps → m/s
    const val FTLB_TO_J  = 1.35582
    const val MPH_TO_KMH = 1.60934
}

// Firefield RapidStrike Circle Dot / CR1 — dimensions in MOA at the calibrated (maximum)
// magnification, measured from the FF13070K manual's vector diagram (see the FIREFIELD_CIRCLE_DOT drawing branch).
private const val FF_CIRCLE_DOT_GAP_HW   = 2.865   // half of the ring opening (18" at 300 yd)
private const val FF_CIRCLE_DOT_LINE     = 0.76f   // ring, post and hash line thickness
private const val FF_CIRCLE_DOT_POST_TIP = 2.88f   // top of the thin post = 300 yd hold
private const val FF_CIRCLE_DOT_POST_END = 21.3f   // bottom of the thin post
private const val FF_CIRCLE_DOT_THICK_HW = 1.2f    // half-width of the thick bottom post

// Primary Arms ACSS CQB-M5 5.56 (GLx 2X Prism) — MOA, measured from the reticle manual's
// vector artwork (see the PA_ACSS_CQB_M5 drawing branch and the preset comment).
private const val PA_CQB_M5_RING_THICK   = 4.46f   // horseshoe band thickness (12.14 → 16.60 MOA)
private const val PA_CQB_M5_CHEV_LEG     = 1.954f  // chevron leg bottoms below the tip (300 yd hold)
private const val PA_CQB_M5_CHEV_LEG_HW  = 0.906f  // half-width at the leg bottoms' inner corners
private const val PA_CQB_M5_CHEV_NOTCH   = 1.05f   // inner apex below the tip
private const val PA_CQB_M5_BAR_THICK    = 1.0f    // ranging bar thickness
// Ranging bars: depth below the chevron tip to half-width (18" at 300/400/500 yd; base bar = 300 yd width).
private val PA_CQB_M5_BARS = listOf(20.0f to 2.865f, 25.57f to 2.149f, 28.91f to 1.719f, 42.28f to 2.865f)

// Vortex AR-BDC3 (Strike Eagle 1-8×24, MOA at 8×) — measured from the vector artwork in
// Vortex reticle manual M-00281-0 p.2 at 1200 dpi. Scale: the four dot rows sit at the
// manual's 5.56 drop-table holds (2.39/5.61/9.55/14.64 MOA) to within 0.3% at 37.33 px/MOA.
private const val AR_BDC3_BAND           = 1.26f   // horseshoe band thickness (7.77 → 9.03 MOA)
private const val AR_BDC3_LINE           = 0.24f   // stadia, hash and ranging-bar thickness
private const val AR_BDC3_STADIA_TOP     = 2.29f   // vertical stadia starts at the 300 yd hash (open center)
private const val AR_BDC3_STADIA_BOTTOM  = 17.29f
private val AR_BDC3_HASH_HW  = listOf(1.41f, 1.06f, 0.85f, 0.70f)          // per holdoverMarks row
private val AR_BDC3_TICKS    = listOf(3.91f, 7.44f, 11.86f, 17.17f)        // short ticks between rows
private const val AR_BDC3_TICK_HW        = 0.37f
// 5/10/15 mph full-value wind dots per row, MOA each side (the 300 yd row has 10 and 15 only).
private val AR_BDC3_WIND_DOTS = listOf(
    listOf(3.31f, 5.02f), listOf(2.41f, 4.82f, 7.13f), listOf(3.21f, 6.43f, 9.64f), listOf(4.12f, 8.14f, 12.35f)
)
private val AR_BDC3_ROW_LABELS = listOf(null, "4" to 9.30f, "5" to 11.80f, "6" to 14.67f)  // label, x MOA
// Ranging ladder above center: (bar center MOA above center, half-width, label, label x).
// Bar widths are an 18" shoulder at 300/400/500/600 yd.
private val AR_BDC3_RANGE_BARS = listOf(
    Triple(36.86f, 2.855f, "3" to 4.45f), Triple(33.65f, 2.10f, "4" to -3.57f),
    Triple(31.74f, 1.70f, "5" to 3.27f), Triple(30.43f, 1.405f, "6" to -2.87f)
)
private const val AR_BDC3_DASH           = 24.12f  // short bar above center, half-width 1 MOA
private const val AR_BDC3_POST_TIP       = 32.7f   // left/right/bottom tapered posts start here
private const val AR_BDC3_POST_SLOPE     = 0.0775f // post half-height gained per MOA outward

// Range-callout palette. Colors are assigned per range across the whole printout (see
// dopeChartRangeColors), so a range is the same color on every panel and page.
// Tableau 10 hues (designed to stay distinguishable from each other), darkened where needed
// so the callout text reads on white paper.
private val CALLOUT_COLORS = intArrayOf(
    ChartColor.rgb(214,  39,  40),   // red
    ChartColor.rgb( 31, 119, 180),   // blue
    ChartColor.rgb( 44, 150,  44),   // green
    ChartColor.rgb(230, 110,   0),   // orange
    ChartColor.rgb(148, 103, 189),   // purple
    ChartColor.rgb(140,  86,  75),   // brown
    ChartColor.rgb(200,  60, 150),   // pink
    ChartColor.rgb(  0, 150, 170),   // cyan
    ChartColor.rgb(140, 140,   0),   // olive
    ChartColor.rgb(100, 100, 100)    // gray
)

// Reticle-section geometry of each place a reticle is drawn (section height, line scale,
// base text size). Shared with dopeChartRangeColors, which must see the same callouts.
private class ReticleGeometry(val sectionH: Int, val s: Int, val bsz: Float) { val r get() = (sectionH * 0.40f).toInt() }
private val SCREEN_RETICLE = ReticleGeometry(560, 2, 24f)   // renderReticle (on-screen card)
private val DOPE_RETICLE   = ReticleGeometry(640, 3, 36f)   // renderDopeChart page 1
private val SFP_PANEL      = ReticleGeometry(260, 2, 24f)   // renderSfpMagnificationPage panels

/**
 * The trajectory rows that get a callout dot: inside the scope circle (2D, at the
 * [magFactor]-scaled position) and at least one label height below the previous one.
 * Returns each row with its pixel offset from the reticle center.
 */
private fun visibleCallouts(
    result: Ballistics.MpbrResult, reticle: Ballistics.ReticlePreset, g: ReticleGeometry,
    magFactor: Double, targetOnlyRow: Ballistics.TrajectoryRow? = null
): List<Triple<Ballistics.TrajectoryRow, Float, Float>> {
    val r = g.r
    val ppu = r / reticle.vertExtent.toFloat()
    val margin = r - g.s * 4f
    val out = mutableListOf<Triple<Ballistics.TrajectoryRow, Float, Float>>()
    for (row in targetOnlyRow?.let { listOf(it) } ?: result.trajectoryTable) {
        val hold  = if (reticle.unit == Ballistics.ReticleUnit.MIL) row.holdoverMil else row.holdoverMoa
        val drift = if (reticle.unit == Ballistics.ReticleUnit.MIL) row.driftMil    else row.driftMoa
        // magFactor maps the actual holdover/drift onto the fixed-size etched reticle: below
        // the SFP calibrated magnification a physical mark subtends more real-world angle, so
        // a given true value lands closer to center. Labels still show the true value.
        val dx = (drift * magFactor).toFloat() * ppu
        val dy = (hold  * magFactor).toFloat() * ppu
        if (dx * dx + dy * dy > margin * margin) continue
        // A label needs its own line. Compare with every callout kept so far, not only the
        // last one: the bullet crosses the same hold twice (rising, then falling), so two
        // ranges that are not neighbours in the table can land on the same line.
        if (out.any { abs(dy - it.third) < g.bsz * 0.82f }) continue
        out += Triple(row, dx, dy)
    }
    return out
}

/**
 * One color per range such that ranges sharing any of [views] (the sets of ranges drawn
 * together in one reticle) never share a color. Greedy in range order: each range takes the
 * least-used color no co-displayed range has (or, if that ever clashes, the first free one).
 */
internal fun rangeColorIndices(views: List<Set<Int>>): Map<Int, Int> {
    fun assign(spread: Boolean): Map<Int, Int> {
        val out = mutableMapOf<Int, Int>()
        for (yd in views.flatten().distinct().sorted()) {
            val taken = views.filter { yd in it }.flatten().mapNotNull { out[it] }.toSet()
            val free = (0 until CALLOUT_COLORS.size).filter { it !in taken }
            val uses = out.values.groupingBy { it }.eachCount()
            out[yd] = (if (spread) free.minByOrNull { uses[it] ?: 0 } else free.firstOrNull())
                ?: (out.size % CALLOUT_COLORS.size)
        }
        return out
    }
    fun clashes(m: Map<Int, Int>) = views.count { v -> v.map { m.getValue(it) }.toSet().size < v.size }
    // Prefer spreading colors (least-used first, so a color repeats on the printout only once
    // all 10 are in use); fall back to first-fit when spreading would put a color twice in a view.
    val spread = assign(spread = true)
    if (clashes(spread) == 0) return spread
    val firstFit = assign(spread = false)
    return if (clashes(firstFit) < clashes(spread)) firstFit else spread
}

private fun rangeColorMap(views: List<Set<Int>>): Map<Int, Int> =
    rangeColorIndices(views).mapValues { CALLOUT_COLORS[it.value] }

/**
 * Callout color for every range that gets a dot anywhere this load + reticle is drawn: the
 * on-screen card and DOPE card at [magFactor], plus every panel of the SFP magnification
 * page. Ranges drawn in the same reticle always get different colors (see
 * [rangeColorIndices]). Pass the same map to every renderer so a range keeps its color.
 */
fun dopeChartRangeColors(
    result: Ballistics.MpbrResult, reticle: Ballistics.ReticlePreset, magFactor: Double = 1.0
): Map<Int, Int> {
    fun view(g: ReticleGeometry, mf: Double) = visibleCallouts(result, reticle, g, mf).map { it.first.rangeYards }.toSet()
    val views = mutableListOf(view(SCREEN_RETICLE, magFactor), view(DOPE_RETICLE, magFactor))
    if (reticle.sfpMagnification > 0.0 && reticle.sfpMinMagnification > 0.0)
        for (mag in sfpMagnificationSteps(reticle.sfpMinMagnification, reticle.sfpMagnification))
            views += view(SFP_PANEL, mag / reticle.sfpMagnification)
    return rangeColorMap(views)
}

private data class ReticleCallout(val x: Float, val y: Float, val color: Int, val label: String)

/** Half-width of EBR-7C tree row [row] (1 = first row below center), in the reticle's unit. */
internal fun ebr7cRowHalfWidth(mil: Boolean, row: Int): Float =
    if (mil) 2f + (row - 1) / 2     // MRAD rows 1-2: ±2, 3-4: ±3, 5-6: ±4, 7-8: ±5, 9-10: ±6
    else 4f * (2 + row / 2)         // MOA row 4: ±8, 8-12: ±12, 16-20: ±16, 24-28: ±20, 32-36: ±24

/**
 * Vortex EBR-7C, MRAD and MOA: one design in two units, drawn inside the scope-circle clip.
 * Every number is read off the vector artwork in Vortex's reticle manuals — MRAD: M-00248-0
 * (Razor HD Gen II), M-00286-0 (Venom), M-00271-0 (Strike Eagle); MOA: M-00247-0, M-00287-0,
 * M-00270-0 — where each lands on a round value that agrees with the printed subtension
 * diagram. The three scopes share the center, the vertical stadia and the tree; only the
 * length of the horizontal stadia and the side posts differ, so the preset carries those:
 * windageMarks[0] = end of the graduated horizontal stadia, postStart = inner end of the thick
 * side posts, windageMarks[1..] = thin cross ticks on those posts, holdoverMarks[0] = where
 * the thin line above the top stadia begins.
 *
 * Layout: center dot in an open center; left/right arms with a coarse inner scale (ticks above
 * the line, heavy bars hanging below it) and a fine outer scale; a top arm with the same
 * coarse/fine split; a bottom arm crossed at every tree row; a dot tree whose rows are dotted
 * lines (small dots every 0.2 MRAD / 1 MOA, big ones every 1 MRAD / 4 MOA) that widen in
 * steps ([ebr7cRowHalfWidth]) and are numbered at both ends; thick left/right/bottom posts.
 * At this scale the etched lines are under a pixel wide, so strokes and dots have pixel
 * minimums and the numbers are larger than etched; positions are exact.
 */
private fun drawEbr7c(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val mil = reticle.unit == Ballistics.ReticleUnit.MIL
    fun u(mrad: Float, moa: Float) = if (mil) mrad else moa

    val line       = u(0.03f, 0.11f)   // stadia and tick thickness
    val centerDot  = u(0.04f, 0.14f)   // diameter
    val gap        = u(0.1f, 0.5f)     // open center: all four arms start here
    val innerEnd   = u(4f, 12f)        // coarse scale out to here, fine scale beyond (left/right/top)
    val innerStep  = u(0.1f, 1f)       // grid of the inner horizontal scale
    val coarseStep = u(0.5f, 1f)       // coarse vertical scale (top arm to innerEnd, whole bottom arm)
    val fineStep   = u(0.1f, 0.5f)
    val topEnd     = u(10f, 32f)       // top arm ends in a tick
    val treeEnd    = u(10f, 36f)       // bottom arm ends at the last tree row
    val bottomPost = u(11f, 38f)
    val postThick  = u(0.5f, 2f)
    val postTick   = u(0.5f, 1.5f)     // half-length of the thin cross ticks on the side posts
    val barWidth   = u(0.05f, 0.22f)   // heavy bars under the inner horizontal scale
    val barTop     = u(0.1f, 0.3f)     //   start this far below the line, on a thin stem
    val rowStep    = u(1f, 4f)         // tree rows, numbered marks and big wind dots
    val dotStep    = u(0.2f, 1f)       // wind dots along a row
    val dotStart   = u(0.4f, 2f)       //   first one (the bottom arm's cross tick comes before it)
    val smallDot   = u(0.06f, 0.2f)    // diameters
    val bigDot     = u(0.09f, 0.3f)
    val hEnd       = (reticle.windageMarks.firstOrNull() ?: reticle.postStart).toFloat()
    val hPost      = reticle.postStart.toFloat()
    val topLine    = (reticle.holdoverMarks.firstOrNull() ?: reticle.postStart).toFloat()

    // Inner horizontal scale, n in innerStep units: tick height above the line to the bottom
    // of the heavy bar below it (0 = none). MRAD: whole, half, 0.2. MOA: fours, evens, odds.
    fun innerTick(n: Int): Pair<Float, Float> = if (mil) when {
        n % 10 == 0 -> 0.5f to 0.5f
        n % 10 == 5 -> 0f to 0.3f
        n % 2 == 0  -> 0.25f to 0f
        else        -> 0f to 0f
    } else when {
        n % 4 == 0  -> 1.5f to 2.0f
        n % 2 == 0  -> 1.5f to 1.25f
        else        -> 0.75f to 0f
    }
    // Fine scale, k in fineStep units from center: tick half-length
    fun fineHalf(k: Int, horizontal: Boolean): Float = if (mil) when {
        k % 10 == 0 -> 0.25f
        k % 5 == 0  -> 0.15f
        else        -> 0.1f
    } else when {
        k % 8 == 0  -> 1.0f
        k % 4 == 0  -> if (horizontal) 0.625f else 0.5f
        else        -> if (horizontal) 0.375f else 0.325f
    }
    // Coarse vertical scale, n in coarseStep units from center: tick half-length
    fun coarseHalf(n: Int, top: Boolean): Float = if (mil) when {
        n % 2 == 0  -> if (top) 0.25f else 0.2f
        else        -> if (top) 0.15f else 0.1f
    } else when {
        n % 4 == 0  -> 1.0f
        n % 2 == 0  -> 0.5f
        else        -> 0.325f
    }

    val lineW = (line * ppu).coerceAtLeast(s * 0.5f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    // The fine scale's pitch is about 2 px here: keep its strokes under half of that
    val pFine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = minOf(lineW, fineStep * ppu * 0.45f) }
    val pBar  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (barWidth * ppu).coerceAtLeast(lineW * 2f) }
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val rowPx = rowStep * ppu
    val numSz = (rowPx * 0.5f).coerceAtLeast(s * 4.5f)
    fun numPaint(align: TextAlign) = ChartPaint().apply {
        color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = align
    }
    val pNum  = numPaint(TextAlign.CENTER)
    val pNumL = numPaint(TextAlign.LEFT)
    val pNumR = numPaint(TextAlign.RIGHT)
    val pad   = s * 1.5f
    val edge  = r + s * 4f
    val postHalf = postThick / 2f * ppu

    val centerR = (centerDot / 2f * ppu).coerceAtLeast(s * 0.6f)
    cv.drawCircle(cx, cy, centerR, pFill)
    val gapPx = (gap * ppu).coerceAtLeast(centerR + s * 0.6f)

    // Left and right arms
    val innerN = (minOf(innerEnd, hEnd) / innerStep).roundToInt()
    for (sign in listOf(1f, -1f)) {
        fun x(v: Float) = cx + sign * v * ppu
        cv.drawLine(cx + sign * gapPx, cy, x(hEnd), cy, pLine)
        for (n in 1..innerN) {
            val (up, bar) = innerTick(n)
            val tx = x(n * innerStep)
            if (up > 0f) cv.drawLine(tx, cy - up * ppu, tx, cy, pLine)
            if (bar > 0f) {
                cv.drawLine(tx, cy, tx, cy + barTop * ppu, pLine)
                cv.drawLine(tx, cy + barTop * ppu, tx, cy + bar * ppu, pBar)
            }
        }
        for (k in (innerEnd / fineStep).roundToInt() + 1..(hEnd / fineStep).roundToInt()) {
            val h = fineHalf(k, horizontal = true) * ppu
            cv.drawLine(x(k * fineStep), cy - h, x(k * fineStep), cy + h, pFine)
        }
        // Numbers: every row step on the inner scale; beyond it every 2 MRAD / 4 MOA
        for (m in 1..(hEnd / rowStep + 0.001f).toInt()) {
            val v = m * rowStep
            val inner = v <= innerEnd + 0.001f
            if (!inner && mil && m % 2 != 0) continue
            val up = if (inner) innerTick((v / innerStep).roundToInt()).first
                     else fineHalf((v / fineStep).roundToInt(), horizontal = true)
            cv.drawText(v.roundToInt().toString(), x(v), cy - up * ppu - pad, pNum)
        }
        // Thick post with its thin cross ticks
        cv.drawRect(minOf(x(hPost), cx + sign * edge), cy - postHalf, maxOf(x(hPost), cx + sign * edge), cy + postHalf, pFill)
        for (t in reticle.windageMarks.drop(1))
            cv.drawLine(x(t.toFloat()), cy - postTick * ppu, x(t.toFloat()), cy + postTick * ppu, pLine)
    }

    // Top arm: coarse to innerEnd, fine to topEnd, then (after a gap) a plain thin line to the edge
    cv.drawLine(cx, cy - gapPx, cx, cy - topEnd * ppu, pLine)
    cv.drawLine(cx, cy - topLine * ppu, cx, cy - edge, pLine)
    for (n in 1 until (innerEnd / coarseStep).roundToInt()) {
        val h = coarseHalf(n, top = true) * ppu
        cv.drawLine(cx - h, cy - n * coarseStep * ppu, cx + h, cy - n * coarseStep * ppu, pLine)
    }
    for (k in (innerEnd / fineStep).roundToInt()..(topEnd / fineStep).roundToInt()) {
        val h = fineHalf(k, horizontal = false) * ppu
        cv.drawLine(cx - h, cy - k * fineStep * ppu, cx + h, cy - k * fineStep * ppu, pFine)
    }
    val topLabelStep = u(2f, 4f)
    for (m in 1..(topEnd / topLabelStep).roundToInt()) {
        val v = m * topLabelStep
        val h = fineHalf((v / fineStep).roundToInt(), horizontal = false) * ppu
        cv.drawText(v.roundToInt().toString(), cx + h + pad, cy - v * ppu + numSz * 0.35f, pNumL)
    }

    // Bottom arm, crossed at every tree row, then the thick bottom post
    cv.drawLine(cx, cy + gapPx, cx, cy + treeEnd * ppu, pLine)
    for (n in 1..(treeEnd / coarseStep).roundToInt()) {
        val h = coarseHalf(n, top = false) * ppu
        cv.drawLine(cx - h, cy + n * coarseStep * ppu, cx + h, cy + n * coarseStep * ppu, pLine)
    }
    cv.drawRect(cx - postHalf, cy + bottomPost * ppu, cx + postHalf, cy + edge, pFill)

    // Dot tree
    val rSmall   = (smallDot / 2f * ppu).coerceAtLeast(s * 0.4f)
    val rBig     = (bigDot / 2f * ppu).coerceAtLeast(s * 0.65f)
    val bigEvery = (rowStep / dotStep).roundToInt()
    for (row in 1..(treeEnd / rowStep).roundToInt()) {
        val y  = cy + row * rowPx
        val hw = ebr7cRowHalfWidth(mil, row)
        for (n in (dotStart / dotStep).roundToInt()..(hw / dotStep).roundToInt()) {
            val dx  = n * dotStep * ppu
            val rad = if (n % bigEvery == 0) rBig else rSmall
            cv.drawCircle(cx + dx, y, rad, pFill)
            cv.drawCircle(cx - dx, y, rad, pFill)
        }
        val label = (row * rowStep).roundToInt().toString()
        val lx = hw * ppu + rBig + pad
        cv.drawText(label, cx + lx, y + numSz * 0.35f, pNumL)
        cv.drawText(label, cx - lx, y + numSz * 0.35f, pNumR)
    }
}

/**
 * Half-width of EBR-2C tree row [row] (1 = first row below center), in the reticle's unit.
 * Measured from the EBR-2C's own sheets; the steps turn out to be the EBR-7C's.
 */
internal fun ebr2cRowHalfWidth(mil: Boolean, row: Int): Float =
    if (mil) 2f + (row - 1) / 2     // MRAD rows 1-2: ±2, 3-4: ±3, 5-6: ±4, 7-8: ±5, 9-10: ±6
    else 4f * (2 + row / 2)         // MOA row 4: ±8, 8-12: ±12, 16-20: ±16, 24-28: ±20, 32-36: ±24

/** EBR-2C tree rows that carry their number beside the vertical stadia: MRAD 1-9 of 10, MOA 4-36 (all nine). */
private const val EBR2C_NUMBERED_ROWS = 9

/**
 * Vortex EBR-2C (Diamondback Tactical FFP), MRAD and MOA: one design in two units, drawn
 * inside the scope-circle clip. Every number is read off the vector artwork of Vortex's
 * subtension sheets — MOA: VTX_DBK-10026 (4-16x44) and VTX_DBK-10028 (6-24x50), MRAD:
 * VTX_DBK-10027 and VTX_DBK-10029; the two scopes' sheets are the same drawing, coordinate
 * for coordinate — scaled by the printed side-post distance (37 MOA / 9.1 MRAD), where each
 * lands on a round value that agrees with the other printed dimensions. Reticle manuals
 * M-00209-1 / M-00210-0 show the same artwork.
 *
 * Layout: an open center with no dot; four arms that start at its edge, ticked every
 * 2 MOA / 0.5 MRAD with every second tick long; a fine scale over the outer part of the left,
 * right and top arms; a gap, then thick left/right/bottom posts each crossed by one thin tick,
 * and a plain thin line above the top arm; a dot tree whose rows are dotted lines (small dots
 * every 1 MOA / 0.2 MRAD, big ones every 4 MOA / 1 MRAD) that widen in steps
 * ([ebr2cRowHalfWidth]). Each numbered row has its number just right of the vertical stadia,
 * in place of that side's first dot. postStart = inner end of the side posts and start of the
 * thin top line. At this scale the etched lines are under a pixel wide, so strokes and dots
 * have pixel minimums and the numbers are larger than etched; positions are exact.
 */
private fun drawEbr2c(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val mil = reticle.unit == Ballistics.ReticleUnit.MIL
    fun u(mrad: Float, moa: Float) = if (mil) mrad else moa

    val line       = u(0.03f, 0.12f)    // stadia and tick thickness
    val gap        = u(0.03f, 0.125f)   // open center: all four arms start here
    val scaleEnd   = u(9f, 36f)         // left, right and top arms end in a long tick
    val treeEnd    = u(10f, 36f)        // bottom arm ends at the last tree row
    val tickStep   = u(0.5f, 2f)        // ticks on all four arms; every second one is long
    val longHalf   = u(0.3f, 1f)        // tick half-lengths on the left, right and top arms
    val shortHalf  = u(0.2f, 0.375f)
    val downLong   = u(0.2f, 1f)        //   and on the bottom arm
    val downShort  = u(0.1f, 0.375f)
    val fineStart  = u(5f, 24f)         // fine scale from here to scaleEnd (left, right, top)
    val fineStep   = u(0.1f, 0.5f)
    val fineHalf   = u(0.1f, 0.375f)
    val bottomPost = u(11f, 38f)
    val postThick  = u(0.6f, 2f)
    val sideTick   = u(10f, 40f)        // thin cross tick on each side post
    val bottomTick = u(12f, 40f)        //   and on the bottom post
    val postTick   = u(0.5f, 2f)        // its half-length
    val rowStep    = u(1f, 4f)          // tree rows and big wind dots
    val dotStep    = u(0.2f, 1f)        // wind dots along a row
    val dotStart   = u(0.4f, 2f)        //   first one; right of a numbered row the number replaces it
    val smallDot   = u(0.06f, 0.2f)     // diameters
    val bigDot     = u(0.09f, 0.3f)
    val topLabels  = u(2f, 4f)          // numbers beside the top arm
    val sideLabels = u(2f, 8f)          //   and above the left and right arms
    val labelOff   = u(0.39f, 1.37f)    // numbers start this far from the stadia they belong to
    val hPost      = reticle.postStart.toFloat()

    val lineW = (line * ppu).coerceAtLeast(s * 0.5f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    // The fine scale's pitch is about 2 px here: keep its strokes under half of that
    val pFine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = minOf(lineW, fineStep * ppu * 0.45f) }
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val rowPx = rowStep * ppu
    val numSz = (rowPx * 0.5f).coerceAtLeast(s * 4.5f)
    fun numPaint(align: TextAlign) = ChartPaint().apply {
        color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = align
    }
    val pNum  = numPaint(TextAlign.CENTER)
    val pNumL = numPaint(TextAlign.LEFT)
    val pad   = s * 0.5f
    val edge  = r + s * 4f
    val postHalf = postThick / 2f * ppu
    val gapPx = (gap * ppu).coerceAtLeast(s * 0.75f)
    fun half(v: Float) = (v * ppu).coerceAtLeast(lineW / 2f + s * 0.6f)

    // A scale along the arm with unit vector (ux, uy): ticks every tickStep out to [end],
    // every second one long; with [fine], the fine scale between fineStart and scaleEnd too.
    fun scale(ux: Float, uy: Float, end: Float, long: Float, short: Float, fine: Boolean) {
        fun tick(d: Float, h: Float, p: ChartPaint) {
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            cv.drawLine(x - uy * h, y - ux * h, x + uy * h, y + ux * h, p)
        }
        cv.drawLine(cx + ux * gapPx, cy + uy * gapPx, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        for (n in 1..(end / tickStep).roundToInt()) tick(n * tickStep, half(if (n % 2 == 0) long else short), pLine)
        if (!fine) return
        val perTick = (tickStep / fineStep).roundToInt()
        for (k in (fineStart / fineStep).roundToInt() + 1 until (scaleEnd / fineStep).roundToInt())
            if (k % perTick != 0) tick(k * fineStep, half(fineHalf), pFine)
    }
    scale(1f, 0f, scaleEnd, longHalf, shortHalf, fine = true)
    scale(-1f, 0f, scaleEnd, longHalf, shortHalf, fine = true)
    scale(0f, -1f, scaleEnd, longHalf, shortHalf, fine = true)
    scale(0f, 1f, treeEnd, downLong, downShort, fine = false)

    // Numbers: above the left and right arms, and to the right of the top arm
    val labelPx = maxOf(labelOff * ppu, half(longHalf) + pad)
    for (m in 1..(scaleEnd / sideLabels + 0.001f).toInt()) {
        val label = (m * sideLabels).roundToInt().toString()
        cv.drawText(label, cx + m * sideLabels * ppu, cy - labelPx, pNum)
        cv.drawText(label, cx - m * sideLabels * ppu, cy - labelPx, pNum)
    }
    for (m in 1..(scaleEnd / topLabels + 0.001f).toInt())
        cv.drawText((m * topLabels).roundToInt().toString(), cx + labelPx, cy - m * topLabels * ppu + numSz * 0.35f, pNumL)

    // Thick posts, each crossed by one thin tick; above the top arm only a thin line
    for (sign in listOf(1f, -1f)) {
        val x0 = cx + sign * hPost * ppu; val x1 = cx + sign * edge
        cv.drawRect(minOf(x0, x1), cy - postHalf, maxOf(x0, x1), cy + postHalf, pFill)
        val tx = cx + sign * sideTick * ppu
        cv.drawLine(tx, cy - postTick * ppu, tx, cy + postTick * ppu, pLine)
    }
    cv.drawRect(cx - postHalf, cy + bottomPost * ppu, cx + postHalf, cy + edge, pFill)
    cv.drawLine(cx - postTick * ppu, cy + bottomTick * ppu, cx + postTick * ppu, cy + bottomTick * ppu, pLine)
    cv.drawLine(cx, cy - hPost * ppu, cx, cy - edge, pLine)

    // Dot tree. A row's number sits between the bottom arm's tick and the first dot to its
    // right; the etching leaves room for a number 0.8 MOA / 0.25 MRAD tall there, so shrink
    // ours until the widest one fits.
    val rSmall   = (smallDot / 2f * ppu).coerceAtLeast(s * 0.4f)
    val rBig     = (bigDot / 2f * ppu).coerceAtLeast(s * 0.65f)
    val bigEvery = (rowStep / dotStep).roundToInt()
    val firstDot = (dotStart / dotStep).roundToInt()
    val rows     = (treeEnd / rowStep).roundToInt()
    val room     = (firstDot + 1) * dotStep * ppu - rSmall - half(downLong) - 2f * pad
    val widest   = (minOf(rows, EBR2C_NUMBERED_ROWS) * rowStep).roundToInt().toString()
    var rowNumSz = numSz
    val pRowNum  = numPaint(TextAlign.CENTER)
    repeat(12) {
        if (cv.measureText(widest, pRowNum) > room && rowNumSz > s * 2.5f) {
            rowNumSz *= 0.92f
            pRowNum.textSize = rowNumSz
        }
    }
    val numX = (half(downLong) + (firstDot + 1) * dotStep * ppu - rSmall) / 2f
    for (row in 1..rows) {
        val y  = cy + row * rowPx
        val numbered = row <= EBR2C_NUMBERED_ROWS
        for (n in firstDot..(ebr2cRowHalfWidth(mil, row) / dotStep).roundToInt()) {
            val dx  = n * dotStep * ppu
            val rad = if (n % bigEvery == 0) rBig else rSmall
            cv.drawCircle(cx - dx, y, rad, pFill)
            if (n > firstDot || !numbered) cv.drawCircle(cx + dx, y, rad, pFill)
        }
        if (numbered) cv.drawText((row * rowStep).roundToInt().toString(), cx + numX, y + rowNumSz * 0.35f, pRowNum)
    }
}

/**
 * Vortex VMR-3 as etched on the Viper HD 3-15x44 (SFP, values at 15x), MOA and MRAD: one
 * layout in two units, drawn inside the scope-circle clip. Each unit's numbers are read off
 * the vector artwork of Vortex's own subtension sheet for that scope — MOA:
 * VTX_VPR-31502_VMR-3_MOA_RS_I_RI_ST, MRAD: VTX_VPR-31503_VMR-3_MRAD_RS_I_RI_ST. The reticle
 * is one outline whose coordinates, scaled by the printed side-post dimension (18 MOA /
 * 5 MRAD), land on the other printed values — 0.3 MOA / 0.09 MRAD lines, 1.7 MOA / 0.5 MRAD
 * posts, hashes 0.7 and 1.5 MOA / 0.2 and 0.4 MRAD long, bottom post at 30 MOA / 9 MRAD.
 * The MRAD reticle is not the MOA one converted: its posts and pitch are round MRAD values.
 *
 * Layout: a continuous thin crosshair; hashes every minorSpacing along the left, right and
 * bottom arms, long at every majorSpacing and short between, the last one a full step short
 * of the post; square-ended thick posts on the left and right from postStart and at the
 * bottom from holdoverMarks[0]; the top arm is a plain line to the edge. Nothing is numbered.
 * The illuminated center dot is 0.13 MOA / 0.04 MRAD across — smaller than the line it sits
 * on — so it isn't drawn (the sheets enlarge it to show where it is).
 */
private fun drawVmr3(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val mil = reticle.unit == Ballistics.ReticleUnit.MIL
    fun u(mrad: Float, moa: Float) = if (mil) mrad else moa

    val line      = u(0.09f, 0.3f)    // crosshair and hash thickness
    val postThick = u(0.5f, 1.7f)
    val longHalf  = u(0.2f, 0.75f)    // half-length of the hashes at every majorSpacing
    val shortHalf = u(0.1f, 0.35f)    //   and of the ones between

    val minor = reticle.minorSpacing.toFloat()
    val perMajor = if (minor > 0f) (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1) else 1
    val hPost = reticle.postStart.toFloat() * ppu
    val bPost = (reticle.holdoverMarks.firstOrNull() ?: reticle.postStart).toFloat() * ppu
    val edge  = r + s * 4f

    val lineW    = (line * ppu).coerceAtLeast(s * 0.75f)
    val postHalf = (postThick * ppu / 2f).coerceAtLeast(lineW * 1.5f)
    val longPx   = (longHalf * ppu).coerceAtLeast(lineW / 2f + s * 1.2f)
    val shortPx  = (shortHalf * ppu).coerceAtLeast(lineW / 2f + s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }

    cv.drawLine(cx - hPost, cy, cx + hPost, cy, pLine)
    cv.drawLine(cx, cy - edge, cx, cy + bPost, pLine)
    cv.drawRect(cx - edge, cy - postHalf, cx - hPost, cy + postHalf, pFill)
    cv.drawRect(cx + hPost, cy - postHalf, cx + edge, cy + postHalf, pFill)
    cv.drawRect(cx - postHalf, cy + bPost, cx + postHalf, cy + edge, pFill)

    // Hashes at n × minorSpacing for every n that falls short of the post at [end] px.
    fun hashes(end: Float, draw: (d: Float, half: Float) -> Unit) {
        if (minor <= 0f) return
        var n = 1
        while (n * minor * ppu < end - minor * ppu * 0.01f) {
            draw(n * minor * ppu, if (n % perMajor == 0) longPx else shortPx)
            n++
        }
    }
    hashes(hPost) { d, half ->
        cv.drawLine(cx + d, cy - half, cx + d, cy + half, pLine)
        cv.drawLine(cx - d, cy - half, cx - d, cy + half, pLine)
    }
    hashes(bPost) { d, half -> cv.drawLine(cx - half, cy + d, cx + half, cy + d, pLine) }
}

// ── Plex-type reticles: a thin crosshair whose arms end in heavy posts ───────────────────

/** Outward unit vectors of the four arms: right, left, down, up. */
private val RETICLE_ARMS = listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)

/**
 * One arm of a plex-type reticle, drawn outward from the centre along the unit vector
 * ([ux], [uy]): a line [thin] px thick from [start] (0 = the centre) to the first [profile]
 * point, then a filled post whose half-thickness follows [profile] — (distance from centre,
 * half-thickness) pairs in px, outermost last. With an empty profile the thin line runs on
 * to [edge].
 */
private fun drawPlexArm(
    cv: ChartCanvas, cx: Float, cy: Float, ux: Float, uy: Float,
    thin: Float, profile: List<Pair<Float, Float>>, edge: Float, start: Float = 0f
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    fun x(d: Float, o: Float) = cx + ux * d - uy * o      // d along the arm, o across it
    fun y(d: Float, o: Float) = cy + uy * d + ux * o
    val thinEnd = profile.firstOrNull()?.first ?: edge
    val h = thin / 2f
    cv.drawPath(ChartPath().apply {
        moveTo(x(start, -h), y(start, -h)); lineTo(x(thinEnd, -h), y(thinEnd, -h))
        lineTo(x(thinEnd, h), y(thinEnd, h)); lineTo(x(start, h), y(start, h)); close()
    }, pFill)
    if (profile.isEmpty()) return
    cv.drawPath(ChartPath().apply {
        moveTo(x(profile[0].first, profile[0].second), y(profile[0].first, profile[0].second))
        for ((d, o) in profile.drop(1)) lineTo(x(d, o), y(d, o))
        for ((d, o) in profile.asReversed()) lineTo(x(d, -o), y(d, -o))
        close()
    }, pFill)
}

/**
 * Hash marks across one arm: for every n ≥ 1 with n × [pitch] ≤ [last] (px from the centre),
 * a line [thick] px wide and 2 × halfLength(n) px long, square to the arm.
 */
private fun drawArmHashes(
    cv: ChartCanvas, cx: Float, cy: Float, ux: Float, uy: Float,
    pitch: Float, last: Float, thick: Float, halfLength: (n: Int) -> Float
) {
    if (pitch <= 0f) return
    val p = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = thick }
    var n = 1
    while (n * pitch <= last + pitch * 0.01f) {
        val d = n * pitch; val h = halfLength(n)
        cv.drawLine(cx + ux * d - uy * h, cy + uy * d + ux * h, cx + ux * d + uy * h, cy + uy * d - ux * h, p)
        n++
    }
}

/**
 * One arm of a hash-mark crosshair, in reticle units — see [drawHashCrosshair].
 * [post] is the inner end of the heavy post (0 = none: the thin line runs to the edge, or to
 * [end] when that is set); [hashes] are (distance from centre, full length across the arm).
 */
private class HashArm(
    val post: Float = 0f,
    val hashes: List<Pair<Float, Float>> = emptyList(),
    val end: Float = 0f
)

/** Hashes at [pitch], 2 × [pitch] … up to and including [last], each as long as [length](n). */
private fun hashRun(pitch: Float, last: Float, length: (n: Int) -> Float): List<Pair<Float, Float>> {
    val out = mutableListOf<Pair<Float, Float>>()
    if (pitch <= 0f) return out
    var n = 1
    while (n * pitch <= last + pitch * 0.01f) { out += n * pitch to length(n); n++ }
    return out
}

/**
 * A crosshair with hash marks and heavy posts — square-ended, or with 45° pointed tips when
 * [chamfer] is set — drawn inside the scope-circle clip. All dimensions are in reticle units: [line] is the thickness of the stadia and the
 * hashes, [postThick] of the posts; [gap] is how far from the centre the arms start (0 = a
 * continuous crosshair) and [dot] the centre dot's diameter (0 = none). Lines and hashes
 * have pixel floors so they stay visible when the unit is only a few pixels.
 */
private fun drawHashCrosshair(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int,
    line: Float, postThick: Float, gap: Float, dot: Float,
    right: HashArm, left: HashArm, down: HashArm, up: HashArm,
    chamfer: Boolean = false
) {
    val lineW    = (line * ppu).coerceAtLeast(s * 0.75f)
    val postHalf = (postThick * ppu / 2f).coerceAtLeast(lineW * 1.5f)
    val edge     = r + s * 4f
    val pHash = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val arms = listOf(right, left, down, up)
    for ((i, arm) in arms.withIndex()) {
        val (ux, uy) = RETICLE_ARMS[i]
        val tip = arm.post * ppu
        val profile = when {
            arm.post <= 0f -> emptyList()
            chamfer -> listOf(tip to lineW / 2f, tip + (postHalf - lineW / 2f) to postHalf, edge to postHalf)
            else -> listOf(tip to postHalf, edge to postHalf)
        }
        drawPlexArm(cv, cx, cy, ux, uy, lineW, profile, if (arm.end > 0f) arm.end * ppu else edge, gap * ppu)
        for ((d, len) in arm.hashes) {
            val h = (len * ppu / 2f).coerceAtLeast(lineW / 2f + s * 0.6f)
            val px = d * ppu
            cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, pHash)
        }
    }
    if (dot > 0f) cv.drawCircle(cx, cy, (dot * ppu / 2f).coerceAtLeast(lineW / 2f),
        ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL })
}

/**
 * Vortex VMR-1 (SFP), MOA and MRAD. Measured from the vector artwork of Vortex's per-scope
 * subtension sheets — VTX_DBK-10025 (Diamondback Tactical 4-12x40), VTX_VHS-4309 / -4325
 * (Viper HS-T 4-16x44 / 6-24x50, MOA) and VTX_VHS-4308 / -4310 (the same two, MRAD) — each
 * scaled by its printed side-post dimension (18 MOA / 5 MRAD); every hash then lands on the
 * printed pitch and the sheets agree with one another, so this is one etching per unit, used
 * at each scope's own calibrated power.
 *
 * Layout (MOA / MRAD): a continuous crosshair; a hash every minorSpacing (2 / 0.5) on all
 * four arms, 1.5 / 0.4 long at every majorSpacing (4 / 1) and 0.7 / 0.2 between, the last
 * one a full step short of the post; 1.7 / 0.5 thick posts from postStart (18 / 5) on the
 * left, right and top and from holdoverMarks[0] (30 / 9) at the bottom. It is the VMR-3's
 * layout with a graduated top arm and a top post. The line is 0.15 MOA / 0.045 MRAD on the
 * Viper HS-T and 0.25 MOA on the Diamondback Tactical — under the pixel floor either way.
 */
private fun drawVortexVmr1(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val mil = reticle.unit == Ballistics.ReticleUnit.MIL
    val minor = reticle.minorSpacing.toFloat()
    val perMajor = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1)
    val longLen = if (mil) 0.4f else 1.5f
    val shortLen = if (mil) 0.2f else 0.7f
    val side = reticle.postStart.toFloat()
    val bottom = (reticle.holdoverMarks.firstOrNull() ?: reticle.postStart).toFloat()
    fun arm(post: Float) = HashArm(post, hashRun(minor, post - minor) { n -> if (n % perMajor == 0) longLen else shortLen })
    drawHashCrosshair(cv, cx, cy, r, ppu, s,
        line = if (mil) 0.045f else 0.2f, postThick = if (mil) 0.5f else 1.7f, gap = 0f, dot = 0f,
        right = arm(side), left = arm(side), down = arm(bottom), up = arm(side))
}

/**
 * Vortex VMR-2 (1-6x24 scopes, SFP, values at 6x), MOA and MRAD. Measured from the vector
 * artwork of Vortex's subtension sheets for the Viper PST Gen II 1-6x24 — MOA:
 * VTX_PST-1605_VMR-2_MOA_RS_I_RI_ST, MRAD: VTX_PST-1607_VMR-2_MRAD_RS_I_RI_ST — scaled by
 * the printed side-post dimension (35 MOA / 11 MRAD); the other printed values then land on
 * the outline. The MRAD reticle is not the MOA one converted.
 *
 * Layout (MOA / MRAD): centre dot 0.5 / 0.15 across in a crosshair of the same thickness;
 * hashes every minorSpacing (4 / 1), 1.5 / 0.65 long and 3 / 1 long at every majorSpacing
 * (8 / 2) — four on each side arm, six / seven on the bottom arm, none on the top one;
 * 1.75 / 0.5 thick posts from postStart (35 / 11) at the sides and holdoverMarks[0]
 * (45 / 11) at the bottom; plain top line to the edge.
 */
private fun drawVortexVmr2(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val mil = reticle.unit == Ballistics.ReticleUnit.MIL
    val minor = reticle.minorSpacing.toFloat()
    val perMajor = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1)
    val longLen = if (mil) 1.0f else 3.0f
    val shortLen = if (mil) 0.65f else 1.5f
    fun run(count: Int) = hashRun(minor, count * minor) { n -> if (n % perMajor == 0) longLen else shortLen }
    val side = HashArm(reticle.postStart.toFloat(), run(4))
    val bottom = HashArm((reticle.holdoverMarks.firstOrNull() ?: reticle.postStart).toFloat(), run(if (mil) 7 else 6))
    drawHashCrosshair(cv, cx, cy, r, ppu, s,
        line = if (mil) 0.15f else 0.5f, postThick = if (mil) 0.5f else 1.75f,
        gap = 0f, dot = if (mil) 0.15f else 0.5f,
        right = side, left = side, down = bottom, up = HashArm())
}

/**
 * Vortex JM-1 BDC (Razor HD Gen II / Gen II-E 1-6x24, SFP, MOA at 6x). Every dimension is
 * printed on Vortex's subtension sheet VTX_RZR-16008_JM-1-BDC_MOA_RS_I_RI_ST, and the
 * sheet's vector artwork, scaled by the printed 35 MOA bottom-post dimension, agrees with
 * each of them: 0.5 MOA lines and centre dot, BDC hashes at holdoverMarks (2.4 / 5.6 / 9.5 /
 * 14.6 MOA) whose half-widths are the parallel windageMarks (printed full widths 2.865 /
 * 2.15 / 1.7 / 1.435), 1.5 MOA posts from postStart (15) at the sides and from 35 MOA at the
 * bottom, plain top line.
 */
private const val JM1_BOTTOM_POST = 35f
private fun drawVortexJm1(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val side = HashArm(reticle.postStart.toFloat())
    val hashes = reticle.holdoverMarks.mapIndexed { i, d ->
        d.toFloat() to 2f * (reticle.windageMarks.getOrNull(i) ?: 0.75).toFloat()
    }
    drawHashCrosshair(cv, cx, cy, r, ppu, s, line = 0.5f, postThick = 1.5f, gap = 0f, dot = 0.5f,
        right = side, left = side, down = HashArm(JM1_BOTTOM_POST, hashes), up = HashArm())
}

/**
 * Burris Ballistic Plex (Fullfield II / Droptine, SFP, MOA at the highest power). The numbers
 * are the ones printed in the Fullfield II and Droptine user guides (burrisoptics.com,
 * ffii_userguide.pdf p.8 = droptine_userguide.pdf p.10): per scope, A = thin line
 * (minorSpacing), B = post (majorSpacing) and W = the opening between the left and right post
 * tips (postStart = W / 2); for every scope, hashes 1.6 / 4.3 / 7.2 MOA below centre and the
 * tip of the bottom post at 10.5 (holdoverMarks, the post tip last). The guides' drawing is
 * not to scale, so only its shapes are used: pointed posts on all four arms — the top one as
 * far out as the side ones — and short hashes, whose length Burris does not give (drawn
 * 0.9 MOA).
 */
private fun drawBurrisBallisticPlex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val edge  = r + s * 4f
    fun post(tip: Float) = listOf(tip to thin / 2f, tip + heavy * 1.5f to heavy / 2f, edge to heavy / 2f)
    val side = reticle.postStart.toFloat() * ppu
    val bottom = (reticle.holdoverMarks.lastOrNull() ?: reticle.postStart).toFloat() * ppu
    for ((ux, uy) in RETICLE_ARMS) drawPlexArm(cv, cx, cy, ux, uy, thin, post(if (uy > 0f) bottom else side), edge)
    val pHash = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = thin }
    val half = (0.45f * ppu).coerceAtLeast(thin / 2f + s * 1.2f)
    for (d in reticle.holdoverMarks.dropLast(1)) {
        val y = cy + d.toFloat() * ppu
        cv.drawLine(cx - half, y, cx + half, y, pHash)
    }
}

/**
 * Burris Ballistic CQ (AR-332 and AR-536 prism sights, MTAC 1-4x24), dimensioned by Burris in
 * mils. Measured from the vector drawing on p.1 of the AR-536 user guide (burrisoptics.com,
 * ar-536userguide.pdf; the AR-332 guide has the same drawing), scaled by the printed 9 mil
 * outside diameter of the ring; the printed sizes then land on the artwork: ring 7 mil inside
 * and 9 mil outside (majorSpacing = its centreline radius), centre dot 2/3 mil (minorSpacing =
 * radius), two windage bars and a top bar each running from 1 to 2.5 mil with a 0.75 mil
 * cross-piece on the outer end, all 0.2 mil thick (5 mil between the windage bars' ends), and
 * the holdover dots at holdoverMarks with radii windageMarks — 300, 400 and 500 yd below the
 * centre dot, and the 600 yd one an opening in the ring. The centre dot's top is the 100 yd
 * and its lower edge the 200 yd aiming point.
 */
private fun drawBurrisBallisticCq(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val ringR = reticle.majorSpacing.toFloat() * ppu
    val band  = (1.0f * ppu).coerceAtLeast(s * 2f)
    cv.drawCircle(cx, cy, ringR, ChartPaint().apply {
        style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = band
    })
    val line = (0.2f * ppu).coerceAtLeast(s * 1f)
    val from = 1.0f * ppu
    val to   = 2.5f * ppu
    val cap  = (0.375f * ppu).coerceAtLeast(line)
    for ((ux, uy) in listOf(1f to 0f, -1f to 0f, 0f to -1f)) {
        fun x(d: Float, o: Float) = cx + ux * d - uy * o
        fun y(d: Float, o: Float) = cy + uy * d + ux * o
        cv.drawPath(ChartPath().apply {      // bar with its cross-piece, as one T-shaped outline
            moveTo(x(from, -line / 2f), y(from, -line / 2f)); lineTo(x(to - line, -line / 2f), y(to - line, -line / 2f))
            lineTo(x(to - line, -cap), y(to - line, -cap)); lineTo(x(to, -cap), y(to, -cap))
            lineTo(x(to, cap), y(to, cap)); lineTo(x(to - line, cap), y(to - line, cap))
            lineTo(x(to - line, line / 2f), y(to - line, line / 2f)); lineTo(x(from, line / 2f), y(from, line / 2f))
            close()
        }, pFill)
    }
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f), pFill)
    val pOpen = ChartPaint().apply { color = ChartColor.WHITE; style = PaintStyle.FILL }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val rad = ((reticle.windageMarks.getOrNull(i) ?: 0.1).toFloat() * ppu).coerceAtLeast(s * 0.9f)
        // A dot that falls on the ring is an opening in it.
        val onRing = kotlin.math.abs(d.toFloat() * ppu - ringR) < band / 2f
        cv.drawCircle(cx, y, rad, if (onRing) pOpen else pFill)
    }
}

// SIG Sauer BDC6 (Tango-MSR 1-6x24), MOA at 6x — see drawSigBdc6(). Printed on the manual's
// drawing: the wind dots of each BDC row (MOA either side of the stadia).
private val SIG_BDC6_WIND_DOTS = listOf(
    listOf(3.70f), listOf(2.75f, 5.25f), listOf(3.70f, 7.00f),
    listOf(4.71f, 8.93f), listOf(5.84f, 11.02f), listOf(7.00f, 13.20f)
)
// Measured from the drawing: the pieces of the broken vertical stadia (MOA below centre), one
// through each row's bar.
private val SIG_BDC6_STEMS = listOf(
    4.71f to 6.38f, 7.26f to 10.56f, 11.46f to 14.34f, 15.25f to 19.36f, 20.26f to 25.02f, 25.90f to 28.99f
)
private const val SIG_BDC6_BAR_THICK  = 0.6f
private const val SIG_BDC6_STEM_THICK = 0.21f
private const val SIG_BDC6_DOT_DIA    = 0.6f
private const val SIG_BDC6_RING_THICK = 1.0f
private const val SIG_BDC6_RING_END   = 29.4f   // the horseshoe ends this many degrees below horizontal
private val SIG_BDC6_TRIANGLES = listOf(10f, 20f, 30f)   // tips, MOA either side of centre
private const val SIG_BDC6_TRI_LEN  = 1.55f
private const val SIG_BDC6_TRI_BASE = 1.8f
private const val SIG_BDC6_SIDE_POST   = 50f    // tips of the tapered posts
private const val SIG_BDC6_BOTTOM_POST = 40f
private const val SIG_BDC6_POST_TAPER  = 0.12f  // half-thickness gained per MOA along the post

/**
 * SIG Sauer BDC6 (Tango-MSR 1-6x24, SFP, "values listed are in MOA at maximum
 * magnification"). Source: the TANGO-MSR owner's manual, 7402825-01 R10, p.13
 * (sigsauer.com/media/sigsauer/resources/). The drawing there is a raster image, but it is
 * to scale: with the scale fixed by the printed 10.83 MOA horseshoe diameter (it is the
 * centreline's), the six BDC rows fall on their printed depths and every wind dot on its
 * printed ordinate, so the undimensioned parts were measured from it at 1200 dpi.
 *
 * Layout: 1 MOA centre dot (minorSpacing = radius) inside a 1 MOA thick horseshoe open at the
 * bottom (majorSpacing = centreline radius); no crosshair. Below it a broken vertical stadia
 * with a bar at each holdoverMarks depth (half-width = windageMarks[i] — 18 in at 300, 400 …
 * 800 yd) and wind dots either side; on the horizontal axis three inward-pointing triangles
 * a side with their tips at 10, 20 and 30 MOA; tapered posts from 50 MOA left and right and
 * 40 MOA below, which lie outside the default view. The manual's BDC8 and BDC10 pages reuse
 * this same picture with other numbers printed on it, so those two cannot be measured from it.
 */
private fun drawSigBdc6(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val ringR = reticle.majorSpacing.toFloat() * ppu
    cv.drawArc(ChartRect(cx - ringR, cy - ringR, cx + ringR, cy + ringR),
        180f - SIG_BDC6_RING_END, 180f + 2f * SIG_BDC6_RING_END, false,
        ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK
            strokeWidth = (SIG_BDC6_RING_THICK * ppu).coerceAtLeast(s * 1.5f)
        })
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f), pFill)

    val stemW = (SIG_BDC6_STEM_THICK * ppu).coerceAtLeast(s * 0.75f)
    val barH  = (SIG_BDC6_BAR_THICK * ppu / 2f).coerceAtLeast(stemW)
    val dotR  = (SIG_BDC6_DOT_DIA * ppu / 2f).coerceAtLeast(s * 0.9f)
    for ((a, b) in SIG_BDC6_STEMS) cv.drawRect(cx - stemW / 2f, cy + a * ppu, cx + stemW / 2f, cy + b * ppu, pFill)
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val hw = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - hw, y - barH, cx + hw, y + barH, pFill)
        for (x in SIG_BDC6_WIND_DOTS.getOrNull(i).orEmpty()) {
            cv.drawCircle(cx + x * ppu, y, dotR, pFill)
            cv.drawCircle(cx - x * ppu, y, dotR, pFill)
        }
    }
    val triHalf = (SIG_BDC6_TRI_BASE * ppu / 2f).coerceAtLeast(s * 1.5f)
    val triLen  = (SIG_BDC6_TRI_LEN * ppu).coerceAtLeast(s * 2.5f)
    for (tip in SIG_BDC6_TRIANGLES) for (sign in listOf(1f, -1f)) {
        val x = cx + sign * tip * ppu
        cv.drawPath(ChartPath().apply {
            moveTo(x, cy); lineTo(x + sign * triLen, cy - triHalf); lineTo(x + sign * triLen, cy + triHalf); close()
        }, pFill)
    }
    val edge = r + s * 4f
    for ((ux, uy) in listOf(1f to 0f, -1f to 0f, 0f to 1f)) {
        val tip = (if (uy > 0f) SIG_BDC6_BOTTOM_POST else SIG_BDC6_SIDE_POST) * ppu
        if (tip >= edge) continue
        val hw = (edge - tip) * SIG_BDC6_POST_TAPER
        cv.drawPath(ChartPath().apply {
            moveTo(cx + ux * tip, cy + uy * tip)
            lineTo(cx + ux * edge - uy * hw, cy + uy * edge + ux * hw)
            lineTo(cx + ux * edge + uy * hw, cy + uy * edge - ux * hw); close()
        }, pFill)
    }
}

/**
 * SIG Sauer Ballistic Circle Dot (ROMEO8, ROMEO4T-PRO / 4XT-PRO; 1x). SIG's manuals give the
 * sizes in words — "The holds correspond to 5, 9 and 15 MOA from center. The center dot is
 * 2 MOA and the ballistic holdovers are 1 MOA. The outer circle is 65 MOA" (ROMEO4XT-PRO
 * manual 7403547-01 p.12; the ROMEO8 manual 7401163 says the same) — beside a picture that
 * is not to scale. From the picture come only the circle's four breaks at 12, 3, 6 and 9
 * o'clock and the short radial tick in each; their sizes are not published.
 * majorSpacing = circle radius, minorSpacing = centre dot radius, holdoverMarks = hold dots,
 * windageMarks[0] = hold dot radius.
 */
private fun drawSigBallisticCircleDot(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val ringR = reticle.majorSpacing.toFloat() * ppu
    val band  = (1.2f * ppu).coerceAtLeast(s * 1.5f)
    val pRing = ChartPaint().apply { style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = band }
    val oval  = ChartRect(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
    val gap   = 5f                                       // half-angle of each break, degrees
    for (q in 0..3) cv.drawArc(oval, q * 90f + gap, 90f - 2f * gap, false, pRing)
    val pTick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (0.8f * ppu).coerceAtLeast(s * 1f) }
    val t0 = ringR - 2.5f * ppu
    val t1 = ringR + 2.5f * ppu
    for ((ux, uy) in RETICLE_ARMS) cv.drawLine(cx + ux * t0, cy + uy * t0, cx + ux * t1, cy + uy * t1, pTick)
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f), pFill)
    val holdR = ((reticle.windageMarks.firstOrNull() ?: 0.5).toFloat() * ppu).coerceAtLeast(s * 0.9f)
    for (d in reticle.holdoverMarks) cv.drawCircle(cx, cy + d.toFloat() * ppu, holdR, pFill)
}

/**
 * Zeiss Z-Plex, reticle #20 (Conquest V4, SFP). Zeiss's datasheet
 * (zeiss.com/content/dam/pno/downloads/riflescopes/datasheets/datasheet-non-illuminated-reticle-20.pdf,
 * 10/2021) tabulates, per magnification, A = line thickness, B = bar thickness and D = bar
 * opening in cm at 100 m; the preset carries the column of the scope's highest power
 * converted to MOA (minorSpacing = A, majorSpacing = B, postStart = D / 2). The sheet's
 * picture is a raster image and not to those proportions; from it comes only the shape the
 * text calls "arrow-shaped": four bars whose tips taper to the fine line over 0.93 of the
 * bar's thickness.
 */
private fun drawZeissZPlex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val tip   = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val profile = listOf(tip to thin / 2f, tip + heavy * 0.93f to heavy / 2f, edge to heavy / 2f)
    for ((ux, uy) in RETICLE_ARMS) drawPlexArm(cv, cx, cy, ux, uy, thin, profile, edge)
}

/**
 * Zeiss reticle #60, "Plex-Style with Dot" (illuminated; Conquest V4, SFP): square-ended bars
 * on the left, right and bottom, a fine line to the top, and the illuminated dot. Datasheet
 * …/datasheet-illuminated-reticle-60.pdf: per magnification, A = line thickness, B = bar
 * thickness, C = dot coverage, D = bar opening in cm at 100 m (Conquest V4: 10, 50, 7.1 and
 * 1400 cm divided by the magnification). The preset carries the highest power's column in
 * MOA: minorSpacing = A, majorSpacing = B, postStart = D / 2, windageMarks[0] = dot radius.
 */
private fun drawZeiss60(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val bar = HashArm(reticle.postStart.toFloat())
    drawHashCrosshair(cv, cx, cy, r, ppu, s,
        line = reticle.minorSpacing.toFloat(), postThick = reticle.majorSpacing.toFloat(), gap = 0f,
        dot = 2f * (reticle.windageMarks.firstOrNull() ?: 0.0).toFloat(),
        right = bar, left = bar, down = bar, up = HashArm())
}

/**
 * Zeiss ZMOA-1, reticle #93 (Conquest V4 6-24x50 and V6 5-30x50, SFP, MOA at the scope's
 * reference magnification — 24x and 25x: the datasheet's tables put the 1 MOA spacing there,
 * not at the V6's 30x). Datasheet …/datasheet-non-illuminated-reticle-zmoa-1.pdf: A = line
 * spacing 1 MOA (minorSpacing), B = distance of the stop lines 5 MOA (majorSpacing), D = line
 * thickness 0.1, E = bar thickness 0.7. The rest is measured from the sheet's picture (a
 * raster image, 15.65 px per tick): ticks 0.73 MOA long, the stop lines 1.44 MOA at 5 and 15
 * and 2.05 MOA at 10; ticks out to 19 MOA and bars from 20 MOA (postStart) on the left, right
 * and bottom; ticks to 10 MOA and then a plain line on the top arm. The picture has the bars
 * 40 MOA apart, as the illuminated ZMOAi-1's table says; the ZMOA-1 table prints "Bar
 * Opening 20", which fits only as centre to bar.
 */
private fun drawZeissZmoa1(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pitch = reticle.minorSpacing.toFloat()
    val perStop = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1)
    val post = reticle.postStart.toFloat()
    fun run(last: Float) = hashRun(pitch, last) { n ->
        if (n % (2 * perStop) == 0) 2.05f else if (n % perStop == 0) 1.44f else 0.73f
    }
    val arm = HashArm(post, run(post - pitch))
    drawHashCrosshair(cv, cx, cy, r, ppu, s, line = 0.1f, postThick = 0.7f, gap = 0f, dot = 0f,
        right = arm, left = arm, down = arm, up = HashArm(hashes = run(2f * reticle.majorSpacing.toFloat())))
}

/**
 * Nightforce MOAR (MOA). Measured from the vector diagram on p.2 of Nightforce's reticle sheet
 * (nightforceoptics.com/content/files/products/MOAR-Reticle-Sheet-2026.pdf, the second focal
 * plane version), scaled by its 1 MOA hash pitch; the printed table then matches the artwork
 * letter for letter (A 40 MOA between the windage scale's ends, C .5 / D 2 / K .5 / L 1 hash
 * lengths, E 4, M 1, N 2). The first focal plane sheet (NFO_MOAR_F1_20170620.pdf) prints the
 * same table.
 *
 * Layout: a floating 2 x 2 MOA centre cross; every arm begins 2 MOA out with a 2 MOA bar. On
 * the left and right arms a hash every minorSpacing (1 MOA), 0.5 MOA tall at odd and 1 MOA at
 * even values, 4 MOA at 10, and a 2 MOA end bar at postStart (20); on the lower arm 0.5 MOA
 * wide at odd and 2 MOA at even values, 2.5 MOA at every 10, and a 2 MOA end bar at
 * holdoverMarks[0] — 30 MOA, or 20 on the 5-25x56 scopes; the upper arm the same as far as a
 * 4 MOA bar at 10, where it ends. Pointed posts begin 1 MOA beyond the scales' ends on the
 * left, right and bottom (windageMarks[0] = their thickness: 1.72 MOA, 0.75 on the NXS
 * 2.5-10x), each with a slot along its inner part. The 10s are numbered. Line thickness is
 * 0.10 to 0.16 MOA by scope — at the pixel floor either way.
 */
private fun drawNightforceMoar(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.13f * ppu).coerceAtLeast(s * 0.75f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge  = r + s * 4f
    val pitch = reticle.minorSpacing.toFloat()
    val tens  = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(2)
    val wEnd  = reticle.postStart.toFloat()
    val eEnd  = (reticle.holdoverMarks.firstOrNull() ?: 30.0).toFloat()
    val postHalf = ((reticle.windageMarks.firstOrNull() ?: 1.72).toFloat() * ppu / 2f).coerceAtLeast(lineW * 1.5f)
    fun len(v: Float) = (v * ppu / 2f).coerceAtLeast(lineW / 2f + s * 0.6f)

    // Floating centre cross.
    cv.drawLine(cx - ppu, cy, cx + ppu, cy, pLine)
    cv.drawLine(cx, cy - ppu, cx, cy + ppu, pLine)

    val numSz = (1.0f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    for ((ux, uy) in RETICLE_ARMS) {
        val horizontal = uy == 0f
        val end = if (horizontal) wEnd else if (uy > 0f) eEnd else reticle.majorSpacing.toFloat()
        // The stadia from its 2 MOA start to the end bar.
        cv.drawLine(cx + ux * 2f * ppu, cy + uy * 2f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        val last = (end / pitch).roundToInt()
        for (n in 2..last) {
            val v = n * pitch
            val h = when {
                n == 2 -> len(2f)
                n == last -> len(if (uy < 0f) 4f else 2f)
                n % tens == 0 -> len(if (horizontal) 4f else 2.5f)
                n % 2 == 0 -> len(if (horizontal) 1f else 2f)
                else -> len(0.5f)
            }
            val px = v * ppu
            cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, pLine)
            if (n % tens == 0 && uy >= 0f) {
                val label = v.roundToInt().toString()
                if (horizontal) {
                    pNum.textAlign = TextAlign.CENTER
                    cv.drawText(label, cx + ux * px, cy - len(4f) - s * 1.5f, pNum)
                } else {
                    pNum.textAlign = TextAlign.RIGHT
                    cv.drawText(label, cx - len(2.5f) - s * 2f, cy + px + numSz * 0.35f, pNum)
                }
            }
        }
        if (uy < 0f) continue                               // no post above
        // Pointed post, 1 MOA beyond the end bar, with a slot along its inner part.
        val tip = (end + 1f) * ppu
        if (tip < edge) {
            drawPlexArm(cv, cx, cy, ux, uy, 0f, listOf(tip to 0f, tip + postHalf * 1.1f to postHalf, edge to postHalf), edge, tip)
            val slotHalf = (0.15f * ppu).coerceAtLeast(s * 0.5f)
            val a = tip + postHalf * 1.4f
            val b = tip + (if (horizontal) 10.5f else 5.7f) * ppu
            if (slotHalf < postHalf * 0.6f) cv.drawPath(ChartPath().apply {
                moveTo(cx + ux * a - uy * slotHalf, cy + uy * a + ux * slotHalf)
                lineTo(cx + ux * b - uy * slotHalf, cy + uy * b + ux * slotHalf)
                lineTo(cx + ux * b + uy * slotHalf, cy + uy * b - ux * slotHalf)
                lineTo(cx + ux * a + uy * slotHalf, cy + uy * a - ux * slotHalf); close()
            }, ChartPaint().apply { color = ChartColor.WHITE; style = PaintStyle.FILL })
        }
    }
}

/**
 * Nikon Standard BDC — the open-circle reticle (SFP; Nikon: "the distances listed … are at
 * the highest magnification"). Nikon's manuals tabulate it in inches at 100 yd per scope and
 * magnification, with a lettered vector drawing (Buckmasters II manual 816C p.4, PROSTAFF P3
 * 881C p.7, P5 883C p.11 — download.nikonimglib.com); at the highest power every model has
 * A 0.25 thin line, C 1.50 / D 2.00 circle inside / outside diameter, the circles' centres at
 * E 2.00, F 4.50, G 7.00 and H 11.00 below the crosshair, the tip of the bottom post at
 * I 15.00 and J 1.00 post width; only B, the opening between the side posts, differs. The
 * preset carries them in MOA (inches / 1.047): minorSpacing = A, majorSpacing = J,
 * postStart = B / 2, holdoverMarks = E, F, G, H and I, windageMarks = the circle's inner and
 * outer radius. From the drawing: square-ended posts left and right, a plain thin line to
 * the top, the vertical line broken by the open circles, and a pointed bottom post.
 *
 * The BDC 600 (P-TACTICAL .223, manual 857C pp.6-7) is the same construction with smaller
 * circles (0.50 / 1.00 in) at 1.50, 3.75, 6.50, 10.25 and 14.75 in — 200 to 600 yd — and
 * 0.75 in hash marks between them at 2.50, 5.00, 8.25 and 12.50 in (the 50 yd steps), post
 * tip at 17.00 in: its hashes are windageMarks[2] (half-width) and windageMarks[3..] (depths).
 */
private fun drawNikonBdc(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val side  = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = thin }
    val square = listOf(side to heavy / 2f, edge to heavy / 2f)
    drawPlexArm(cv, cx, cy, 1f, 0f, thin, square, edge)
    drawPlexArm(cv, cx, cy, -1f, 0f, thin, square, edge)
    cv.drawLine(cx, cy - edge, cx, cy, pLine)

    val marks  = reticle.holdoverMarks.map { it.toFloat() * ppu }
    val rIn    = (reticle.windageMarks.getOrNull(0) ?: 0.72).toFloat() * ppu
    val rOut   = ((reticle.windageMarks.getOrNull(1) ?: 0.95).toFloat() * ppu).coerceAtLeast(rIn + thin)
    val pRing  = ChartPaint().apply {
        style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = (rOut - rIn).coerceAtLeast(s * 0.75f)
    }
    val ringR  = (rIn + rOut) / 2f
    // The vertical line runs from circle to circle and on to the post's tip; the circles stay open.
    var from = 0f
    for (c in marks.dropLast(1)) {
        if (c - rOut > from) cv.drawLine(cx, cy + from, cx, cy + c - rOut, pLine)
        cv.drawCircle(cx, cy + c, ringR, pRing)
        from = c + rOut
    }
    val tip = marks.lastOrNull() ?: return
    if (tip > from) cv.drawLine(cx, cy + from, cx, cy + tip, pLine)
    // BDC 600: hash marks between the circles (windageMarks[2] = half-width, then their depths).
    val hashHalf = ((reticle.windageMarks.getOrNull(2) ?: 0.0).toFloat() * ppu).coerceAtLeast(thin / 2f + s * 0.8f)
    for (d in reticle.windageMarks.drop(3)) {
        val y = cy + d.toFloat() * ppu
        cv.drawLine(cx - hashHalf, y, cx + hashHalf, y, pLine)
    }
    drawPlexArm(cv, cx, cy, 0f, 1f, 0f, listOf(tip to thin / 2f, tip + heavy to heavy / 2f, edge to heavy / 2f), edge, tip)
}

/**
 * Nikon Nikoplex (Duplex), SFP: four posts with chamfered tips. Nikon's manuals give, per
 * scope and magnification, A = post width, B = thin line and C = the opening between the
 * left and right post tips in inches at 100 yd (PROSTAFF P3 manual 881C p.8); the preset
 * carries the highest power's column in MOA: majorSpacing = A, minorSpacing = B,
 * postStart = C / 2.
 */
private fun drawNikonNikoplex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val tip   = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val profile = listOf(tip to thin / 2f, tip + (heavy - thin) / 2f to heavy / 2f, edge to heavy / 2f)
    for ((ux, uy) in RETICLE_ARMS) drawPlexArm(cv, cx, cy, ux, uy, thin, profile, edge)
}

/**
 * Vortex Dead-Hold BDC (SFP, MOA at the scope's highest power). Vortex's per-scope subtension
 * sheets (VTX_CF2-31007 / -31015 / -31033 Crossfire II 3-9x40 / 4-12x44 / 6-18x44,
 * VTX_DBK-01-BDC / -04-BDC Diamondback 3-9x40 / 4-12x40, VTX_VHS-4305 Viper HS 4-16x44;
 * vortexoptics.widen.net) all print the same positions — BDC hashes 1.5 / 4.5 / 7.5 MOA below
 * centre and the tip of the bottom post at 11 (holdoverMarks, the post tip last), windage
 * hashes every 2 MOA to 6 (windageMarks[1..]) and the side and top posts from 8 (postStart) —
 * and differ only in line thickness (minorSpacing), post thickness (majorSpacing) and hash
 * length (windageMarks[0]). The posts have pointed tips; the top arm has no hashes.
 */
private fun drawVortexDeadHoldBdc(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val hashLen = (reticle.windageMarks.firstOrNull() ?: 1.0).toFloat()
    val side = reticle.postStart.toFloat()
    val wind = HashArm(side, reticle.windageMarks.drop(1).map { it.toFloat() to hashLen })
    val drops = reticle.holdoverMarks.dropLast(1).map { it.toFloat() to hashLen }
    val bottom = (reticle.holdoverMarks.lastOrNull() ?: reticle.postStart).toFloat()
    drawHashCrosshair(cv, cx, cy, r, ppu, s,
        line = reticle.minorSpacing.toFloat(), postThick = reticle.majorSpacing.toFloat(), gap = 0f, dot = 0f,
        right = wind, left = wind, down = HashArm(bottom, drops), up = HashArm(side), chamfer = true)
}

/** What Trijicon's ACOG chevron reticles differ in besides the preset's own fields (MOA). */
private class AcogChevron(val leg: Float, val postTip: Float, val line: Float)

/**
 * Leg thickness, tip of the post (the 300 m hold) and line thickness of each ACOG chevron
 * reticle, from its own dimension sheet (trijicon.com/uploads/product-uploads/product-downloads/):
 *  - .223 (TA31F; 223_Chevron_Reticle_Dimensions4x32): legs 1.1, post from 4.4, 0.4 line;
 *  - RCO A4 (TA31RCO-A4CP; RCO_A4_Chevron_…): legs 1.2; the sheet dimensions the 300 m point
 *    (4.6) at the chevron's base, where the post begins, and gives no thickness for the post
 *    — drawn as thick as the mil scale's line, 0.45;
 *  - RCO M4 / M150 (TA31RCO-M4CP, -M150CP; RCO_M4M150_Chevron_…): legs 1.1, 5.3, likewise;
 *  - M193 (TA31-D-100288 … 290; M193_Chevron_…): inner apex 1.5 below the tip, which makes
 *    the legs 0.8; post from 4.8, 0.6 line;
 *  - .308 (the 3.5x35 TA11E; 308_Chevron_…): legs 1.1 (inner apex 2.2, 3.0 between the legs
 *    at the base — both printed, both follow), post from 5.5, 0.4 line.
 */
private val ACOG_CHEVRONS = mapOf(
    Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON        to AcogChevron(1.1f, 4.4f, 0.4f),
    Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_RCO_A4 to AcogChevron(1.2f, 4.6f, 0.45f),
    Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_RCO_M4 to AcogChevron(1.1f, 5.3f, 0.45f),
    Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_M193   to AcogChevron(0.8f, 4.8f, 0.6f),
    Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_308    to AcogChevron(1.1f, 5.5f, 0.4f),
)

/**
 * The mil scale Trijicon etches left and right of several ACOG reticles: a [line] thick line
 * from [start] — 10 mils, which Trijicon's sheets make 33.8 MOA — to the edge of the field,
 * with a 13.8 MOA bar every 10 mils and a 6.9 MOA one at the 5 mils between.
 */
private fun drawAcogMilScale(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, start: Float, line: Float
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val edge = r + s * 4f
    if (start <= 0f || start * ppu >= edge) return
    val lineHalf = (line / 2f * ppu).coerceAtLeast(s * 0.5f)
    val step = start / 2f * ppu                             // 5 mils
    for (sign in listOf(-1f, 1f)) {
        cv.drawRect(minOf(cx + sign * start * ppu, cx + sign * edge), cy - lineHalf,
            maxOf(cx + sign * start * ppu, cx + sign * edge), cy + lineHalf, pFill)
        var n = 2                                           // the scale starts with the bar at 10
        while (n * step < edge) {
            val x = cx + sign * n * step
            val h = (if (n % 2 == 0) 6.9f else 3.45f) * ppu
            cv.drawRect(x - lineHalf, cy - h, x + lineHalf, cy + h, pFill)
            n++
        }
    }
}

/**
 * Trijicon ACOG chevron reticles (fixed power): the 4x32 ".223 Chevron" (TA31F and the other
 * models its sheet lists), "RCO A4", "RCO M4/M150" and "M193" chevrons and the 3.5x35 ".308
 * Chevron" (TA11E). Every dimension is printed, in MOA, on Trijicon's dimension sheets — they
 * say they are not drawn to scale, so only the numbers are used; the numerals' size and place
 * are taken from the pictures. The chevron's tip is the 100 m zero; it is 5.5 wide at its
 * base (majorSpacing = half of that) and minorSpacing tall; leg thickness, the tip of the
 * pointed post beneath it and the line thickness are in [ACOG_CHEVRONS]; the post runs down
 * to the last stadia; stadia at holdoverMarks (400 m onward) with half-widths windageMarks
 * (19 in at each range), "4" and "6" beside the first and third. Nothing is etched above the
 * chevron. The RCO reticles add the mil scale ([drawAcogMilScale]) from postStart.
 */
private fun drawTrijiconAcogChevron(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val spec = ACOG_CHEVRONS[reticle.style] ?: AcogChevron(1.1f, 4.4f, 0.4f)
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val hw = reticle.majorSpacing.toFloat() * ppu
    val h  = reticle.minorSpacing.toFloat() * ppu
    // Inner edge: the leg's thickness measured square to the leg.
    val legLen = kotlin.math.sqrt(hw * hw + h * h)
    val apex = (spec.leg * ppu) * legLen / hw        // inner apex below the tip
    val innerHw = (h - apex) * hw / h
    cv.drawPath(ChartPath().apply {
        moveTo(cx, cy); lineTo(cx + hw, cy + h); lineTo(cx + innerHw, cy + h); lineTo(cx, cy + apex)
        lineTo(cx - innerHw, cy + h); lineTo(cx - hw, cy + h); close()
    }, pFill)
    val postHalf = (spec.line / 2f * ppu).coerceAtLeast(s * 0.6f)
    val tip = cy + spec.postTip * ppu
    val last = (reticle.holdoverMarks.lastOrNull() ?: 35.8).toFloat() * ppu
    cv.drawPath(ChartPath().apply {
        moveTo(cx, tip); lineTo(cx + postHalf, tip + 2f * postHalf); lineTo(cx + postHalf, cy + last + postHalf)
        lineTo(cx - postHalf, cy + last + postHalf); lineTo(cx - postHalf, tip + 2f * postHalf); close()
    }, pFill)
    val numSz = (3.0f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val half = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - half, y - postHalf, cx + half, y + postHalf, pFill)
        val label = when (i) { 0 -> "4"; 2 -> "6"; else -> null }
        if (label != null) cv.drawText(label, cx + 4.4f * ppu, y + 1.6f * ppu, pNum)
    }
    drawAcogMilScale(cv, cx, cy, r, ppu, s, reticle.postStart.toFloat(), 0.45f)
}

/**
 * EOTech holographic sight "0 reticle": "68 MOA ring with 1 MOA dot", "68 MOA circle with
 * quadrant ticks" (EOTech's HWS reticle index and the EXPS / XPS / 512 manuals). Those two
 * sizes are all EOTech publishes — its drawings are schematic — so the ring's line weight and
 * the four ticks are drawn to look like them, not to a dimension. majorSpacing = ring radius,
 * minorSpacing = dot radius. With EOTech's example load (.223, 62 gr, 2900 fps) the dot is the
 * 50 / 200 yd aiming point and the bottom of the ring the 7 yd one.
 */
private fun drawEotechHws(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val ringR = reticle.majorSpacing.toFloat() * ppu
    cv.drawCircle(cx, cy, ringR, ChartPaint().apply {
        style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = (1.5f * ppu).coerceAtLeast(s * 2f)
    })
    val pTick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (1.5f * ppu).coerceAtLeast(s * 2f) }
    val t1 = ringR + 4f * ppu
    for ((ux, uy) in RETICLE_ARMS) cv.drawLine(cx + ux * ringR, cy + uy * ringR, cx + ux * t1, cy + uy * t1, pTick)
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f),
        ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL })
}

/** Draws the pieces of a broken ring: [arcs] are (start, sweep) in degrees, 0 = 3 o'clock, clockwise. */
private fun drawRingArcs(
    cv: ChartCanvas, cx: Float, cy: Float, radius: Float, thickness: Float, arcs: List<Pair<Float, Float>>
) {
    val p = ChartPaint().apply { style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = thickness }
    val oval = ChartRect(cx - radius, cy - radius, cx + radius, cy + radius)
    for ((start, sweep) in arcs) cv.drawArc(oval, start, sweep, false, p)
}

/**
 * A filled piece of a ring whose ends are cut along straight lines instead of radially, so
 * its outer and inner edges cover different angles: the outer edge starts at [outerStart] and
 * sweeps [outerSweep] degrees, the inner one [innerStart] / [innerSweep] (0 = 3 o'clock,
 * clockwise). A ring cut by the vertical lines x = ±c has its edges end asin(c / radius) from
 * the vertical.
 */
private fun ringPiece(
    cx: Float, cy: Float, outer: Float, inner: Float,
    outerStart: Float, outerSweep: Float, innerStart: Float, innerSweep: Float
): ChartPath {
    val path = ChartPath()
    val steps = (abs(outerSweep) / 3f).roundToInt().coerceAtLeast(8)
    for (i in 0..steps) {
        val a = (outerStart + outerSweep * i / steps) * PI / 180.0
        val x = cx + outer * kotlin.math.cos(a).toFloat(); val y = cy + outer * kotlin.math.sin(a).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    for (i in steps downTo 0) {
        val a = (innerStart + innerSweep * i / steps) * PI / 180.0
        path.lineTo(cx + inner * kotlin.math.cos(a).toFloat(), cy + inner * kotlin.math.sin(a).toFloat())
    }
    path.close()
    return path
}

/** Degrees from the axis at which a ring edge of [radius] is cut by a line [cut] from that axis. */
private fun cutAngle(cut: Float, radius: Float): Float =
    (kotlin.math.asin((cut / radius).coerceIn(-1f, 1f).toDouble()) * 180.0 / PI).toFloat()

/**
 * Trijicon ACOG 4x32 ".223 Horseshoe/Dot" (TA31H and the other models on Trijicon's sheet,
 * 223_HorseshoeDot_Reticle_Dimensions4x32.pdf; fixed 4×). Printed there: horseshoe 11.0 MOA
 * across the inside (majorSpacing = half of it) with a 5.5 MOA opening (19 in at 300 m),
 * 2.0 MOA dots 16.9 MOA either side of centre, stadia 8.3 / 13.1 / 19.2 / 27.1 / 37.2 MOA
 * below the centre dot (400 – 800 m; holdoverMarks) and a mil scale that begins 10 mils out
 * (postStart, in MOA — 33.8: the sheet puts the dots, 5 mils out, at 16.9): 0.45 MOA line,
 * 13.8 MOA bars every 10 mils and 6.9 MOA ones between ([drawAcogMilScale]).
 * The sheet is not to scale, so its artwork supplies only what it does not dimension: the
 * 0.6 MOA ring, the centre dot (drawn the size of the side dots) and the post, which begins
 * with a point 4.4 MOA below the dot, in the opening. The stadia's widths are not printed on
 * this sheet; windageMarks are the 19 in widths the chevron sheet prints for the same ranges.
 */
private fun drawTrijiconAcogHorseshoe(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val inner = reticle.majorSpacing.toFloat()
    val outer = inner + 0.6f
    val open = 2.75f
    val ao = cutAngle(open, outer); val ai = cutAngle(open, inner)
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, 90f + ao, 360f - 2f * ao, 90f + ai, 360f - 2f * ai), pFill)
    val dotR = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f)
    cv.drawCircle(cx, cy, dotR, pFill)
    for (sign in listOf(-1f, 1f)) cv.drawCircle(cx + sign * 16.9f * ppu, cy, dotR, pFill)
    val postHalf = (0.2f * ppu).coerceAtLeast(s * 0.6f)
    val top = cy + 4.4f * ppu
    val last = (reticle.holdoverMarks.lastOrNull() ?: 37.2).toFloat() * ppu
    cv.drawPath(ChartPath().apply {
        moveTo(cx, top); lineTo(cx + postHalf, top + 2f * postHalf); lineTo(cx + postHalf, cy + last + postHalf)
        lineTo(cx - postHalf, cy + last + postHalf); lineTo(cx - postHalf, top + 2f * postHalf); close()
    }, pFill)
    val numSz = (3.0f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val half = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - half, y - postHalf, cx + half, y + postHalf, pFill)
        val label = when (i) { 0 -> "4"; 2 -> "6"; else -> null }
        if (label != null) cv.drawText(label, cx + 3.4f * ppu, y + 1.1f * ppu, pNum)
    }
    drawAcogMilScale(cv, cx, cy, r, ppu, s, reticle.postStart.toFloat(), 0.45f)
}

/**
 * Trijicon VCOG 1-6x24 "Horseshoe Dot" for .223 / 55 gr (sheet VC16-C-1600002; first focal
 * plane). Printed there: horseshoe 33.2 MOA across (majorSpacing = outer radius) and 4.5 MOA
 * thick, opening 16.6 MOA (19 in at 100 m), 2 MOA dot (minorSpacing = radius), 3 MOA posts.
 * The drawing is to scale — its stadia come out 19 in wide at their ranges, as the sheet's
 * note says, and the dot 2 MOA — so the rest is measured from it at the scale the 33.2 MOA
 * gives: stadia 4.1 / 8.0 / 13.15 / 20.05 / 29.0 / 40.1 MOA below centre (300 – 800 m; 4, 6
 * and 8 are numbered) with half-widths windageMarks, on a 0.3 MOA line, and pointed posts on
 * all four sides from postStart.
 */
private fun drawTrijiconVcogHorseshoe(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val outer = reticle.majorSpacing.toFloat()
    val inner = outer - 4.5f
    val open = 8.3f
    val ao = cutAngle(open, outer); val ai = cutAngle(open, inner)
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, 90f + ao, 360f - 2f * ao, 90f + ai, 360f - 2f * ai), pFill)
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f), pFill)
    val lineHalf = (0.15f * ppu).coerceAtLeast(s * 0.5f)
    val first = (reticle.holdoverMarks.firstOrNull() ?: 4.1).toFloat() * ppu
    val last = (reticle.holdoverMarks.lastOrNull() ?: 40.1).toFloat() * ppu
    cv.drawRect(cx - lineHalf, cy + first, cx + lineHalf, cy + last, pFill)
    val numSz = (3.2f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val half = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - half, y - lineHalf, cx + half, y + lineHalf, pFill)
        val label = when (i) { 1 -> "4"; 3 -> "6"; 5 -> "8"; else -> null }
        if (label != null) cv.drawText(label, cx + 4.2f * ppu, y + numSz * 0.36f, pNum)
    }
    // Heavy posts: pointed, full width 2.4 MOA beyond the tip.
    val edge = r + s * 4f
    val tip = reticle.postStart.toFloat() * ppu
    val full = tip + 2.4f * ppu
    val ph = (1.5f * ppu).coerceAtLeast(s * 1.2f)
    if (tip < edge) for ((ux, uy) in RETICLE_ARMS) {
        val px = -uy; val py = ux
        cv.drawPath(ChartPath().apply {
            moveTo(cx + ux * tip, cy + uy * tip)
            lineTo(cx + ux * full + px * ph, cy + uy * full + py * ph)
            lineTo(cx + ux * edge + px * ph, cy + uy * edge + py * ph)
            lineTo(cx + ux * edge - px * ph, cy + uy * edge - py * ph)
            lineTo(cx + ux * full - px * ph, cy + uy * full - py * ph)
            close()
        }, pFill)
    }
}

/**
 * Trijicon VCOG 1-8x28 "Segmented Circle / Crosshair Dot" (first focal plane), MOA (sheet
 * VC18-C-2400001) and MRAD (VC18-C-2400003). The two are separate designs with their own
 * round numbers, not one converted; both sheets are to scale (every printed value comes out
 * of the artwork at the scale the hash pitch gives), so what they leave undimensioned is
 * measured. The Credo sheets print the same numbers and show the same marks — Credo HX
 * 1-8x28 MOA (CRHX828-C-2900031), Credo 1-8x28 MRAD (CR828-C-2900032) and Credo 1-6x24 MRAD
 * (CR624-C-2900023 / -24) — and differ only in where the stadia stop (40 / 50 MOA, 13 MRAD,
 * 17 / 21 MRAD against the VCOG's edge of field), outside this view; one preset per unit
 * covers them. MOA / MRAD:
 *  - four circle segments 5 / 1.5 thick, outer radius 38.4 / 10.36, cut off square 12.5 /
 *    3.75 either side of each stadia — which makes the pairs 72.6 / 19.3 across and the
 *    openings 25 / 7.5, the two figures the sheets print;
 *  - centre dot 0.5 / 0.15 across inside a broken cross 4 / 1 across with a 1.5 / 0.45 gap;
 *  - stadia from 3 / 0.95 out to the edge on all four sides, 0.25 / 0.1 thick, with a hash
 *    every minorSpacing (2 MOA / 1 MRAD) 2 / 1 long, twice that every majorSpacing (10 / 5),
 *    and on the MRAD reticle 0.5 MRAD ticks at the half MRADs out to 5;
 *  - the lower stadia numbered every 20 MOA / 5 MRAD.
 */
private fun drawTrijiconVcogSegmentedCircle(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val mil = reticle.unit == Ballistics.ReticleUnit.MIL
    val outer = if (mil) 10.36f else 38.4f
    val inner = outer - (if (mil) 1.5f else 5f)
    val cut = if (mil) 3.75f else 12.5f
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val ao = cutAngle(cut, outer); val ai = cutAngle(cut, inner)
    for (q in 0..3)
        cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, q * 90f + ao, 90f - 2f * ao, q * 90f + ai, 90f - 2f * ai), pFill)
    val lineW = ((if (mil) 0.1f else 0.25f) * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val pThin = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = ((if (mil) 0.05f else 0.25f) * ppu).coerceAtLeast(s * 0.5f) }
    val pCross = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = ((if (mil) 0.15f else 0.5f) * ppu).coerceAtLeast(lineW) }
    val edgeU = (r + s * 4f) / ppu
    val pitch = reticle.minorSpacing.toFloat()
    val longEvery = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1)
    val start = if (mil) 0.95f else 3f
    val hash = (if (mil) 0.5f else 1f) * ppu
    cv.drawCircle(cx, cy, ((if (mil) 0.075f else 0.25f) * ppu).coerceAtLeast(s * 0.7f), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val c0 = (if (mil) 0.225f else 0.75f) * ppu; val c1 = (if (mil) 0.5f else 2f) * ppu
        cv.drawLine(cx + ux * c0, cy + uy * c0, cx + ux * c1, cy + uy * c1, pCross)
        cv.drawLine(cx + ux * start * ppu, cy + uy * start * ppu, cx + ux * edgeU * ppu, cy + uy * edgeU * ppu, pLine)
        var n = 1
        while (n * pitch < edgeU) {
            val d = n * pitch
            if (d > start) {
                val h = (if (n % longEvery == 0) 2f * hash else hash).coerceAtLeast(lineW / 2f + s * 1f)
                val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
                cv.drawLine(x - uy * h, y + ux * h, x + uy * h, y - ux * h, pLine)
            }
            n++
        }
        if (mil) for (k in 1..4) {
            val d = (k + 0.5f) * ppu; val h = (0.25f * ppu).coerceAtLeast(lineW / 2f + s * 0.6f)
            cv.drawLine(cx + ux * d - uy * h, cy + uy * d + ux * h, cx + ux * d + uy * h, cy + uy * d - ux * h, pThin)
        }
    }
    val numEvery = if (mil) 5 else 20
    val numSz = ((if (mil) 1.2f else 4f) * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = TextAlign.LEFT }
    var v = numEvery
    while (v < edgeU) {
        cv.drawText(v.toString(), cx + (if (mil) 1.9f else 7.4f) * ppu, cy + v * ppu + numSz * 0.36f, pNum)
        v += numEvery
    }
}

/**
 * Trijicon VCOG 1-6x24 "Crosshair" for .223 / 55 gr (sheet VC16-C-1600000; first focal plane).
 * Printed there: four circle segments 66.4 MOA across a pair, with 17.8 MOA openings, and a
 * centre bar 16.6 MOA wide (19 in at 100 m) and 1.0 MOA thick. The drawing is to scale apart
 * from a 1.2% vertical stretch — allowing for it, its BDC stadia are those of the
 * horseshoe-dot sheet for the same load (holdoverMarks / windageMarks, 300 – 800 m; 4, 6 and
 * 8 numbered) — so the rest is measured from it: segments 4.9 thick with outer radius 34.6
 * (majorSpacing), cut off square 8.9 either side of each axis; an upright 6.5 MOA long
 * through the bar (minorSpacing = the bar's half-width); a 0.27 MOA line from the first
 * stadia to the last; and 1 MOA thick lines from postStart to the edge on all four sides.
 */
private fun drawTrijiconVcogCrosshair(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val outer = reticle.majorSpacing.toFloat()
    val inner = outer - 4.9f
    val cut = 8.9f
    val ao = cutAngle(cut, outer); val ai = cutAngle(cut, inner)
    for (q in 0..3)
        cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, q * 90f + ao, 90f - 2f * ao, q * 90f + ai, 90f - 2f * ai), pFill)
    val barHalf = (0.5f * ppu).coerceAtLeast(s * 0.8f)
    val barW = reticle.minorSpacing.toFloat() * ppu
    cv.drawRect(cx - barW, cy - barHalf, cx + barW, cy + barHalf, pFill)
    cv.drawRect(cx - barHalf, cy - 3.25f * ppu, cx + barHalf, cy + 3.25f * ppu, pFill)
    val lineHalf = (0.135f * ppu).coerceAtLeast(s * 0.5f)
    val first = (reticle.holdoverMarks.firstOrNull() ?: 4.1).toFloat() * ppu
    val last = (reticle.holdoverMarks.lastOrNull() ?: 40.1).toFloat() * ppu
    cv.drawRect(cx - lineHalf, cy + first, cx + lineHalf, cy + last, pFill)
    val numSz = (3.2f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val half = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - half, y - lineHalf, cx + half, y + lineHalf, pFill)
        val label = when (i) { 1 -> "4"; 3 -> "6"; 5 -> "8"; else -> null }
        if (label != null) cv.drawText(label, cx + 3.6f * ppu, y + numSz * 0.36f, pNum)
    }
    val edge = r + s * 4f
    val start = reticle.postStart.toFloat() * ppu
    val ph = (0.5f * ppu).coerceAtLeast(s * 0.8f)
    if (start < edge) for ((ux, uy) in RETICLE_ARMS) {
        val px = -uy; val py = ux
        cv.drawPath(ChartPath().apply {
            moveTo(cx + ux * start + px * ph, cy + uy * start + py * ph)
            lineTo(cx + ux * edge + px * ph, cy + uy * edge + py * ph)
            lineTo(cx + ux * edge - px * ph, cy + uy * edge - py * ph)
            lineTo(cx + ux * start - px * ph, cy + uy * start - py * ph)
            close()
        }, pFill)
    }
}

/**
 * Trijicon VCOG 1-6x24 "Segmented Circle / Crosshair" MOA (sheet VC16-C-1600035; first focal
 * plane) — not the 1-8x28's reticle of the same name. Printed there: segments 5.0 MOA thick
 * and 72.6 across a pair; a 5.0 × 5.0 centre cross 1.0 thick; 0.34 stadia with hashes 15 MOA
 * apart and 5.0 long; wind crosses 1.0 across in 0.18 lines. The drawing is to scale — each
 * of those comes out of it — so the rest is measured:
 *  - the segments are the 1-8x28's circle (outer radius 38.4, cut off square 12.5 either side
 *    of the axes), except that the lower pair is cut 17.4 either side of the vertical to make
 *    room for the tree;
 *  - the left, right and upper stadia begin 15 MOA out with a hash and carry one every
 *    majorSpacing (15) to the edge;
 *  - the lower stadia begins 5 MOA down: a 2.5 MOA hash every minorSpacing (5), 5 MOA long at
 *    every 15;
 *  - wind crosses on every 15 MOA row, 2.5 MOA apart from 5 MOA out — three either side on
 *    the 15 row and one more on each row below. The sheet numbers the 15, 45, 60 and 75 rows
 *    at the right (its detail callout sits where a 30 would be).
 */
private fun drawTrijiconVcog16SegmentedCircle(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val outer = 38.4f; val inner = 33.4f
    val side = 12.5f; val low = 17.4f
    val so = cutAngle(side, outer); val si = cutAngle(side, inner)
    val lo = cutAngle(low, outer); val li = cutAngle(low, inner)
    // Angles run clockwise from 3 o'clock: lower right, lower left, upper left, upper right.
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, so, 90f - so - lo, si, 90f - si - li), pFill)
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, 90f + lo, 90f - so - lo, 90f + li, 90f - si - li), pFill)
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, 180f + so, 90f - 2f * so, 180f + si, 90f - 2f * si), pFill)
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, 270f + so, 90f - 2f * so, 270f + si, 90f - 2f * si), pFill)
    val crossHalf = (0.5f * ppu).coerceAtLeast(s * 0.8f)
    cv.drawRect(cx - 2.5f * ppu, cy - crossHalf, cx + 2.5f * ppu, cy + crossHalf, pFill)
    cv.drawRect(cx - crossHalf, cy - 2.5f * ppu, cx + crossHalf, cy + 2.5f * ppu, pFill)
    val lineW = (0.34f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edgeU = (r + s * 4f) / ppu
    val major = reticle.majorSpacing.toFloat(); val minor = reticle.minorSpacing.toFloat()
    for ((ux, uy) in RETICLE_ARMS) {
        val down = uy > 0f
        val start = if (down) minor else major
        cv.drawLine(cx + ux * start * ppu, cy + uy * start * ppu, cx + ux * edgeU * ppu, cy + uy * edgeU * ppu, pLine)
        var n = 1
        while (n * (if (down) minor else major) < edgeU) {
            val d = n * (if (down) minor else major)
            val long = !down || (d / major - (d / major).roundToInt()).let { abs(it) < 0.01f }
            val h = ((if (long) 2.5f else 1.25f) * ppu).coerceAtLeast(lineW / 2f + s * 1f)
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            cv.drawLine(x - uy * h, y + ux * h, x + uy * h, y - ux * h, pLine)
            n++
        }
    }
    val pCross = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (0.18f * ppu).coerceAtLeast(s * 0.5f) }
    val arm = (0.5f * ppu).coerceAtLeast(s * 1.4f)
    val numSz = (4.0f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = TextAlign.LEFT }
    var row = 1
    while (row * major < edgeU) {
        val y = cy + row * major * ppu
        val count = row + 2
        for (i in 0 until count) for (sign in listOf(-1f, 1f)) {
            val x = cx + sign * (5f + 2.5f * i) * ppu
            cv.drawLine(x - arm, y, x + arm, y, pCross); cv.drawLine(x, y - arm, x, y + arm, pCross)
        }
        if (row != 2) cv.drawText((row * major).roundToInt().toString(), cx + (5f + 2.5f * (count - 1) + 2.9f) * ppu, y + numSz * 0.36f, pNum)
        row++
    }
}

/**
 * Trijicon Credo 1-6x24 "BDC Segmented Circle" for .223 / 55 gr (CR624-C-2900015 / -16;
 * second focal plane, measurements at 6×). Printed on Trijicon's sheet: four circle segments
 * 18.1 MOA across a pair with 6 MOA openings, 1.5 MOA thick; 0.5 MOA centre dot (minorSpacing
 * = radius); 0.25 MOA lines; 1 MOA posts; stadia 3.3 / 6.5 / 10.7 / 16.1 / 23 / 31.7 MOA
 * below the dot (300 – 800 m; holdoverMarks; 4, 6 and 8 numbered) and the bottom post at 35
 * (postStart). The drawing is to scale (the depths and the circle agree to 0.5%), so the
 * rest is measured from it: the segments' outer radius 9.55 (majorSpacing), the lines
 * beginning 0.95 from the dot, the stadia's half-widths (windageMarks), and the other three
 * posts beginning 35 out as well.
 */
private fun drawTrijiconCredoBdcSegmentedCircle(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val outer = reticle.majorSpacing.toFloat()
    val inner = outer - 1.5f
    val cut = 3.0f
    val ao = cutAngle(cut, outer); val ai = cutAngle(cut, inner)
    for (q in 0..3)
        cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, q * 90f + ao, 90f - 2f * ao, q * 90f + ai, 90f - 2f * ai), pFill)
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.8f), pFill)
    val lineHalf = (0.125f * ppu).coerceAtLeast(s * 0.5f)
    val postHalf = (0.5f * ppu).coerceAtLeast(lineHalf * 2f)
    val edge = r + s * 4f
    val gap = (0.95f * ppu).coerceAtLeast(s * 2f)
    val post = reticle.postStart.toFloat() * ppu
    for ((ux, uy) in RETICLE_ARMS) {
        val px = -uy; val py = ux
        fun bar(a: Float, b: Float, half: Float) = cv.drawPath(ChartPath().apply {
            moveTo(cx + ux * a + px * half, cy + uy * a + py * half); lineTo(cx + ux * b + px * half, cy + uy * b + py * half)
            lineTo(cx + ux * b - px * half, cy + uy * b - py * half); lineTo(cx + ux * a - px * half, cy + uy * a - py * half); close()
        }, pFill)
        bar(gap, minOf(post, edge), lineHalf)
        if (post < edge) bar(post, edge, postHalf)
    }
    val numSz = (3.0f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val half = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - half, y - lineHalf, cx + half, y + lineHalf, pFill)
        val label = when (i) { 1 -> "4"; 3 -> "6"; 5 -> "8"; else -> null }
        if (label != null) cv.drawText(label, cx + (if (i == 1) 9.3f else 2.8f) * ppu, y + numSz * 0.36f, pNum)
    }
}

// Vortex AR-BDC4 — wind dots (MOA either side of the stadia) on the 5.2, 9.4 and 14.6 MOA rows.
private val AR_BDC4_WIND_DOTS = listOf(emptyList(), listOf(1.79f), listOf(2.59f), listOf(3.48f))

/**
 * Vortex AR-BDC4 (Spitfire HD Gen II 3x and 5x prism scopes — both sheets print the same
 * values; fixed power). Sheet VTX_SPR-300_SPR-500_AR-BDC4_MOA_RD_I_RI_ST (vortexoptics.widen.net):
 * 1 MOA centre dot (minorSpacing = radius), a three-piece horseshoe 1.5 MOA thick and 18.85
 * across its centreline (majorSpacing = that radius), BDC hashes at holdoverMarks
 * (2 / 5.2 / 9.4 / 14.6 MOA) whose half-widths are windageMarks (printed widths
 * 2.8 / 2.1 / 1.7 / 1.4) on a 0.5 MOA stadia, and 0.75 MOA wind dots. Measured from the
 * sheet's vector artwork, scaled by the hash depths (every printed value then agrees): the
 * arcs — top ±40° about 12 o'clock, each side from 20° above to 37° below horizontal —, the
 * stadia's ends (1.8 and 17.8 MOA) and the wind dots' places. No crosshair.
 */
private fun drawVortexArBdc4(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (1.5f * ppu).coerceAtLeast(s * 1.5f),
        listOf(230f to 80f, 340f to 57f, 143f to 57f))
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f), pFill)
    val half = (0.25f * ppu).coerceAtLeast(s * 0.5f)
    cv.drawRect(cx - half, cy + 1.8f * ppu, cx + half, cy + 17.8f * ppu, pFill)
    val dotR = (0.375f * ppu).coerceAtLeast(s * 0.9f)
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val hw = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - hw, y - half, cx + hw, y + half, pFill)
        for (x in AR_BDC4_WIND_DOTS.getOrNull(i).orEmpty()) {
            cv.drawCircle(cx + x * ppu, y, dotR, pFill); cv.drawCircle(cx - x * ppu, y, dotR, pFill)
        }
    }
}

// Vortex EBR-8 BDC (MOA) — measured from the sheet's artwork: wind dots per BDC row, the row
// numbers' distance from the stadia, and the ranging ladder above the horseshoe
// (distance above centre to rung width).
private val EBR8_WIND_DOTS = listOf(listOf(3.34f), listOf(2.38f, 4.76f), listOf(3.20f, 6.38f), listOf(4.10f, 8.23f))
private val EBR8_ROW_LABELS = listOf(null, "4" to 7.82f, "5" to 9.43f, "6" to 11.34f)
private val EBR8_LADDER = listOf(26.38f to 2.88f, 27.69f to 3.40f, 29.59f to 4.28f, 32.80f to 5.72f)

/**
 * Vortex EBR-8 BDC, MOA (Strike Eagle 1-8x24 FFP; the 1-10x24 FFP sheet prints the same BDC
 * values). Sheet VTX_SE-1801_EBR-8_MOA_RS_I_RI_ST (vortexoptics.widen.net): 0.75 MOA centre
 * dot (minorSpacing = radius) in a three-piece horseshoe 12 MOA across and 2 thick
 * (majorSpacing = centreline radius), BDC hashes at holdoverMarks (2.4 / 5.6 / 9.5 / 14.6)
 * with half-widths windageMarks (printed widths 4 / 3 / 2.4 / 2), 0.45 MOA wind dots, and
 * the bottom post from postStart (19). Measured from the sheet's vector artwork at the
 * scale the printed values fix: the arcs (top ±45° about 12 o'clock, each side from 30°
 * above to 22° below horizontal), the stadia (0.4 MOA, from the first hash to the last), the
 * wind dots and row numbers, the tapered posts (side tips at 19.2 MOA), and above the
 * horseshoe a dash at 20 MOA and the ranging ladder at 26–33 MOA, which lie outside the
 * default view.
 */
private fun drawVortexEbr8(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (2f * ppu).coerceAtLeast(s * 1.5f),
        listOf(225f to 90f, 330f to 52f, 158f to 52f))
    cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f), pFill)
    val half = (0.2f * ppu).coerceAtLeast(s * 0.5f)
    val marks = reticle.holdoverMarks.map { it.toFloat() * ppu }
    if (marks.isNotEmpty()) cv.drawRect(cx - half, cy + marks.first(), cx + half, cy + marks.last(), pFill)
    val dotR = (0.225f * ppu).coerceAtLeast(s * 0.8f)
    val numSz = (1.65f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = TextAlign.CENTER }
    marks.forEachIndexed { i, d ->
        val y = cy + d
        val hw = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - hw, y - half, cx + hw, y + half, pFill)
        for (x in EBR8_WIND_DOTS.getOrNull(i).orEmpty()) {
            cv.drawCircle(cx + x * ppu, y, dotR, pFill); cv.drawCircle(cx - x * ppu, y, dotR, pFill)
        }
        EBR8_ROW_LABELS.getOrNull(i)?.let { (label, x) ->
            cv.drawText(label, cx + x * ppu, y + numSz * 0.35f, pNum)
            cv.drawText(label, cx - x * ppu, y + numSz * 0.35f, pNum)
        }
    }
    // Tapered posts: bottom from postStart, sides from 19.2 MOA; about 0.19 MOA wider per MOA.
    val edge = r + s * 4f
    for ((ux, uy) in listOf(1f to 0f, -1f to 0f, 0f to 1f)) {
        val tip = (if (uy > 0f) reticle.postStart.toFloat() else 19.2f) * ppu
        if (tip >= edge) continue
        val hw = (edge - tip) * 0.19f
        cv.drawPath(ChartPath().apply {
            moveTo(cx + ux * tip, cy + uy * tip)
            lineTo(cx + ux * edge - uy * hw, cy + uy * edge + ux * hw)
            lineTo(cx + ux * edge + uy * hw, cy + uy * edge - ux * hw); close()
        }, pFill)
    }
    // Above: the dash and the ranging ladder.
    val thin = (0.15f * ppu).coerceAtLeast(s * 0.5f)
    cv.drawRect(cx - 1f * ppu, cy - 20.06f * ppu - thin, cx + 1f * ppu, cy - 20.06f * ppu + thin, pFill)
    cv.drawRect(cx - thin, cy - EBR8_LADDER.last().first * ppu, cx + thin, cy - EBR8_LADDER.first().first * ppu, pFill)
    for ((d, w) in EBR8_LADDER) cv.drawRect(cx - w / 2f * ppu, cy - d * ppu - thin, cx + w / 2f * ppu, cy - d * ppu + thin, pFill)
}

/**
 * Trijicon AccuPoint BAC Triangle Post (TR24 1-4x24: 4.2 MOA; TR25 1-6x24: 2.8 MOA; SFP,
 * "measurements shown at highest magnification"). Trijicon's dimension sheets
 * (trijicon.com/uploads/product-uploads/product-downloads/AccuPoint_BAC_Triangle_Post_Reticle_…)
 * give one number twice: the illuminated triangle is majorSpacing wide and as tall. Its tip is
 * the aiming point; below it stands a post of the same width.
 */
private fun drawTrijiconTrianglePost(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val w = (reticle.majorSpacing.toFloat() * ppu / 2f).coerceAtLeast(s * 2f)
    val h = reticle.majorSpacing.toFloat() * ppu
    val edge = r + s * 4f
    cv.drawPath(ChartPath().apply {
        moveTo(cx, cy); lineTo(cx + w, cy + h); lineTo(cx + w, cy + edge); lineTo(cx - w, cy + edge); lineTo(cx - w, cy + h); close()
    }, pFill)
    // The triangle and the post are separate parts: a hairline between them, as on the sheet.
    cv.drawLine(cx - w, cy + h, cx + w, cy + h, ChartPaint().apply { color = ChartColor.WHITE; strokeWidth = s * 0.75f })
}

/**
 * Trijicon AccuPoint 1-4x24 crosshair reticles (TR24; SFP, measurements at 4x), from
 * Trijicon's dimension sheets: the Standard Duplex — 1 MOA crosshair (minorSpacing), 0.9 MOA
 * centre dot (windageMarks[0] = radius), 1.8 MOA posts (majorSpacing) on all four arms whose
 * tips are 18.4 MOA apart (postStart = half) — and the German #4 — the same crosshair and
 * dot with 10 MOA posts on the left, right and bottom 29 MOA apart and a plain top wire.
 * [topPost] tells the two apart.
 */
private fun drawTrijiconAccuPointCrosshair(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset, topPost: Boolean
) {
    val arm = HashArm(reticle.postStart.toFloat())
    drawHashCrosshair(cv, cx, cy, r, ppu, s,
        line = reticle.minorSpacing.toFloat(), postThick = reticle.majorSpacing.toFloat(), gap = 0f,
        dot = 2f * (reticle.windageMarks.firstOrNull() ?: 0.0).toFloat(),
        right = arm, left = arm, down = arm, up = if (topPost) arm else HashArm(), chamfer = topPost)
}

/**
 * Trijicon ACOG 4x32 ".223 Crosshair Reticle" (TA01NSN and the TA31 / TA02 crosshair models on
 * Trijicon's sheet; fixed 4x). Every value is printed, in MOA, on the dimension sheet
 * (trijicon.com/uploads/product-uploads/product-downloads/, .223 Crosshair Reticle 4x32):
 * 0.4 thick crosshair (minorSpacing); 2.8 thick bars (majorSpacing) left and right whose
 * inner ends are 37.9 apart (postStart = half); stadia 1.7 / 4.6 / 8.3 / 13.0 below the
 * crosshair, 8.3 / 5.5 / 4.1 / 3.3 wide — 19 in at 200 to 500 m — and the top of the heavy
 * bottom post at 18.9, the 600 m hold (holdoverMarks, the post last; windageMarks = stadia
 * half-widths); "4" beside the 400 m stadia and "6" at the post. A plain thin line runs to
 * the top. The sheet is not drawn to scale; only its numbers are used.
 *
 * The ".308 Crosshair" (TA01B, TA01NSN-308; 308_Crosshair_Reticle_Dimensions_4x32_Tritium) is
 * the same layout with its own printed numbers — 2.6 bars 15.7 apart, stadia 1.1 / 3.6 / 6.6
 * / 10.1, 7.9 / 5.2 / 3.9 / 3.1 wide, post from 14.0 — plus two openings in the post for 700
 * and 800 m ([ACOG_308_OPENINGS]) and an "8" beside the lower one.
 */
private fun drawTrijiconAcogCrosshair(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val side = HashArm(reticle.postStart.toFloat())
    val stadia = reticle.holdoverMarks.dropLast(1).mapIndexed { i, d ->
        d.toFloat() to 2f * (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat()
    }
    val bottom = (reticle.holdoverMarks.lastOrNull() ?: reticle.postStart).toFloat()
    drawHashCrosshair(cv, cx, cy, r, ppu, s,
        line = reticle.minorSpacing.toFloat(), postThick = reticle.majorSpacing.toFloat(), gap = 0f, dot = 0f,
        right = side, left = side, down = HashArm(bottom, stadia), up = HashArm())
    val numSz = (3.0f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    val x = cx + (reticle.majorSpacing.toFloat() / 2f + 1.2f) * ppu
    reticle.holdoverMarks.getOrNull(2)?.let { cv.drawText("4", x, cy + it.toFloat() * ppu + numSz * 0.35f, pNum) }
    cv.drawText("6", x, cy + bottom * ppu + numSz * 0.6f, pNum)
    if (reticle.style == Ballistics.ReticleStyle.TRIJICON_ACOG_CROSSHAIR_308) {
        val pOpen = ChartPaint().apply { color = ChartColor.WHITE; style = PaintStyle.FILL }
        for ((d, w, h) in ACOG_308_OPENINGS)
            cv.drawPath(ellipsePath(cx, cy + d * ppu, w / 2f * ppu, h / 2f * ppu), pOpen)
        cv.drawText("8", x, cy + ACOG_308_OPENINGS.last().first * ppu + numSz * 0.35f, pNum)
    }
}

// Trijicon ACOG 4x32 ".308 Crosshair" (TA01B, TA01NSN-308): the two openings in the heavy
// bottom post — centre below the crosshair, width, height, in MOA as printed (700 and 800 m).
private val ACOG_308_OPENINGS = listOf(Triple(19.1f, 2.2f, 3.6f), Triple(25.5f, 2.0f, 3.1f))

/** An ellipse as a closed path. */
private fun ellipsePath(cx: Float, cy: Float, rx: Float, ry: Float): ChartPath {
    val path = ChartPath()
    for (i in 0 until 48) {
        val a = i * 2.0 * PI / 48
        val x = cx + rx * kotlin.math.cos(a).toFloat(); val y = cy + ry * kotlin.math.sin(a).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

// Trijicon ACOG 3.5x35 .223 reticles (TA11J crosshair, TA11H horseshoe): the stadia that are
// split in two — depth below the aiming point, half the opening between the two pieces and
// half the overall width, in MOA. The sheets print the opening and the width: 4.7 / 10.7,
// 4.1 / 13.3, 3.7 / 15.8 and 3.3 / 18.2 at 700 to 1000 m (the opening is 38 in at each range).
private val TA11_SPLIT_STADIA = listOf(
    Triple(30.4f, 2.35f, 5.35f), Triple(40.9f, 2.05f, 6.65f), Triple(52.7f, 1.85f, 7.9f), Triple(66.0f, 1.65f, 9.1f)
)

/**
 * The stadia of a 3.5x35 ACOG's .223 scale: [depths] below the aiming point, the first at
 * [firstRange] metres and one every 100 m after it. Those with a half-width in [halfWidths]
 * are solid (19 in wide at their range); the rest are the split ones of [TA11_SPLIT_STADIA].
 * Every other hundred metres is numbered (4, 6, 8, 10).
 */
private fun drawTa11Stadia(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int,
    depths: List<Double>, halfWidths: List<Double>, lineHalf: Float, firstRange: Int
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val numSz = (3.6f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    depths.forEachIndexed { i, depth ->
        val d = depth.toFloat()
        val y = cy + d * ppu
        val solid = halfWidths.getOrNull(i)?.toFloat()
        val outer: Float
        if (solid != null) {
            outer = solid
            cv.drawRect(cx - solid * ppu, y - lineHalf, cx + solid * ppu, y + lineHalf, pFill)
        } else {
            val split = TA11_SPLIT_STADIA.minByOrNull { abs(it.first - d) } ?: return@forEachIndexed
            outer = split.third
            for (sign in listOf(-1f, 1f)) cv.drawRect(
                minOf(cx + sign * split.second * ppu, cx + sign * outer * ppu), y - lineHalf,
                maxOf(cx + sign * split.second * ppu, cx + sign * outer * ppu), y + lineHalf, pFill)
        }
        val range = firstRange + 100 * i
        if (range % 200 == 0) cv.drawText((range / 100).toString(), cx + (outer + 1.0f) * ppu, y + numSz * 0.36f, pNum)
    }
}

/**
 * Trijicon ACOG 3.5x35 ".223 Crosshair Reticle" (TA11J and the other models on Trijicon's
 * sheet, 223_Crosshair_Reticle_Dimensions3.5x35; fixed 3.5×). Printed there, in MOA: 0.4
 * crosshair (minorSpacing), 2.5 heavy bars (majorSpacing); stadia 5.0 / 9.3 / 14.8 / 21.9
 * below the crosshair, 5.5 / 4.1 / 3.3 / 2.8 wide (300 to 600 m; windageMarks = half-widths),
 * and split stadia at 30.4 / 40.9 / 52.7 / 66.0 (700 to 1000 m; [TA11_SPLIT_STADIA]). The
 * sheet says it is not to scale, but its artwork is — every printed depth and width comes
 * out of it at one scale — so what it leaves undimensioned is measured there: the side bars
 * begin 18.8 from the centre (postStart), the heavy bottom post 80.5 below it (the last of
 * holdoverMarks), and the vertical line is broken around the split stadia ([TA11J_LINE]).
 */
private fun drawTrijiconAcogTa11Crosshair(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val edge = r + s * 4f
    val lineHalf = (reticle.minorSpacing.toFloat() / 2f * ppu).coerceAtLeast(s * 0.5f)
    val barHalf = (reticle.majorSpacing.toFloat() / 2f * ppu).coerceAtLeast(lineHalf * 2f)
    val side = reticle.postStart.toFloat() * ppu
    cv.drawRect(cx - side, cy - lineHalf, cx + side, cy + lineHalf, pFill)
    if (side < edge) {
        cv.drawRect(cx + side, cy - barHalf, cx + edge, cy + barHalf, pFill)
        cv.drawRect(cx - edge, cy - barHalf, cx - side, cy + barHalf, pFill)
    }
    val post = (reticle.holdoverMarks.lastOrNull() ?: 80.5).toFloat()
    cv.drawRect(cx - lineHalf, cy - edge, cx + lineHalf, cy + TA11J_LINE.first() * ppu, pFill)
    for (i in 1 until TA11J_LINE.size step 2) cv.drawRect(cx - lineHalf, cy + TA11J_LINE[i] * ppu,
        cx + lineHalf, cy + (TA11J_LINE.getOrNull(i + 1) ?: post) * ppu, pFill)
    if (post * ppu < edge) cv.drawRect(cx - barHalf, cy + post * ppu, cx + barHalf, cy + edge, pFill)
    drawTa11Stadia(cv, cx, cy, ppu, s, reticle.holdoverMarks.dropLast(1), reticle.windageMarks, lineHalf, firstRange = 300)
}

// TA11J: the vertical line runs from the top of the field to the first value, then between
// each following pair, the last piece down to the bottom post (MOA below the crosshair).
private val TA11J_LINE = listOf(24.6f, 32.4f, 39.2f, 42.6f, 51.2f, 54.3f, 64.6f, 67.4f)

/**
 * Trijicon ACOG 3.5x35 ".223 Horseshoe Reticle" (TA11H and the other models on Trijicon's
 * sheet, 223_Horseshoe_Reticle_Dimensions3.5x35; fixed 3.5×). Printed there, in MOA:
 * horseshoe 8.3 across (majorSpacing = outer radius) with a 5.5 opening (19 in at 300 m);
 * 2.0 dots at the centre and 16.9 either side (minorSpacing = radius); stadia 9.0 / 14.5 /
 * 21.6 / 30.4 / 40.9 below the dot, 4.1 / 3.3 / 2.8 / 2.4 / 2.1 wide (400 to 800 m), and
 * split stadia at 52.7 and 66.0 ([TA11_SPLIT_STADIA]); 0.4 lines; the mil scale from 33.8
 * (postStart; [drawAcogMilScale], 0.5 line). The artwork is to scale (the depths agree to
 * 0.3%) but drawn with strokes 0.4 heavier than printed; allowing for that, the horseshoe is
 * a 0.45 line, the post begins with its point 4.6 below the dot, is broken around the split
 * stadia and ends 80.8 down ([TA11H_LINE]).
 */
private fun drawTrijiconAcogTa11Horseshoe(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val outer = reticle.majorSpacing.toFloat()
    val inner = outer - (0.45f).coerceAtLeast(s * 1.0f / ppu)
    val open = 2.75f
    val ao = cutAngle(open, outer); val ai = cutAngle(open, inner)
    cv.drawPath(ringPiece(cx, cy, outer * ppu, inner * ppu, 90f + ao, 360f - 2f * ao, 90f + ai, 360f - 2f * ai), pFill)
    val dotR = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f)
    cv.drawCircle(cx, cy, dotR, pFill)
    for (sign in listOf(-1f, 1f)) cv.drawCircle(cx + sign * 16.9f * ppu, cy, dotR, pFill)
    val lineHalf = (0.2f * ppu).coerceAtLeast(s * 0.5f)
    val top = cy + TA11H_LINE.first() * ppu
    cv.drawPath(ChartPath().apply {
        moveTo(cx, top); lineTo(cx + lineHalf, top + 2f * lineHalf); lineTo(cx + lineHalf, cy + TA11H_LINE[1] * ppu)
        lineTo(cx - lineHalf, cy + TA11H_LINE[1] * ppu); lineTo(cx - lineHalf, top + 2f * lineHalf); close()
    }, pFill)
    for (i in 2 until TA11H_LINE.size step 2)
        cv.drawRect(cx - lineHalf, cy + TA11H_LINE[i] * ppu, cx + lineHalf, cy + TA11H_LINE[i + 1] * ppu, pFill)
    drawTa11Stadia(cv, cx, cy, ppu, s, reticle.holdoverMarks, reticle.windageMarks, lineHalf, firstRange = 400)
    drawAcogMilScale(cv, cx, cy, r, ppu, s, reticle.postStart.toFloat(), 0.5f)
}

// TA11H: the pieces of the post, from – to in MOA below the dot.
private val TA11H_LINE = listOf(4.6f, 51.3f, 54.0f, 64.7f, 67.2f, 80.8f)

/**
 * Vortex EBR-4, MOA, second focal plane (Viper PST Gen II 3-15x44 and 5-25x50, Strike Eagle
 * 3-18x44 and 4-24x50; values at the highest power). Measured from the vector artwork of
 * Vortex's subtension sheets VTX_PST-3151 and VTX_PST-5251 (vortexoptics.widen.net), scaled by
 * the 0.5 MOA fine pitch; the printed values (hash heights .75 / 1.5, rungs 1 / 4 / 8, posts
 * at 34 and 36 or 20.5 and 22) then agree. The Strike Eagle sheets (VTX_SE-1626, -1627) print
 * the same numbers as the Viper of the same layout.
 *
 * Layout: a fine crosshair through the centre; from 2 to 12 MOA on the left, right and top
 * arms a heavier (illuminated) stadia with a hash every minorSpacing (1 MOA), 1.5 MOA tall at
 * even and 0.75 at odd values; after a short break a fine scale in 0.5 MOA steps (0.75 MOA
 * ticks, 1.5 at every even MOA) out to windageMarks[0] (32, or 20 on the 5-25x / 4-24x), and
 * 3 MOA thick posts left and right from postStart. The lower arm is the heavier stadia from
 * 2 MOA down, with a wind rung at every MOA — 8 MOA wide at multiples of majorSpacing (4),
 * 4 MOA wide at the other even values from 6, 1 MOA wide at the rest — and the bottom post
 * from holdoverMarks[0] (thickness windageMarks[1]). Above the top scale the fine line
 * resumes at windageMarks[2] and runs to the edge. Every 4 MOA is numbered.
 */
private fun drawVortexEbr4(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val fine  = (0.1f * ppu).coerceAtLeast(s * 0.6f)
    val heavy = (0.27f * ppu).coerceAtLeast(fine * 1.6f)
    val pFine  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = fine }
    val pHeavy = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = heavy }
    val edge = r + s * 4f
    val scaleEnd = (reticle.windageMarks.getOrNull(0) ?: 32.0).toFloat()
    val bottomThick = (reticle.windageMarks.getOrNull(1) ?: 1.5).toFloat()
    val topResume = (reticle.windageMarks.getOrNull(2) ?: 36.0).toFloat()
    val sidePost = reticle.postStart.toFloat()
    val bottomPost = (reticle.holdoverMarks.firstOrNull() ?: 36.0).toFloat()
    val every = reticle.majorSpacing.roundToInt().coerceAtLeast(2)
    val numSz = (1.0f * ppu).coerceAtLeast(s * 4f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    fun half(len: Float, w: Float) = (len * ppu / 2f).coerceAtLeast(w / 2f + s * 0.6f)

    // Fine crosshair through the centre, out to where the heavier stadia begin.
    cv.drawLine(cx - 2f * ppu, cy, cx + 2f * ppu, cy, pFine)
    cv.drawLine(cx, cy - 2f * ppu, cx, cy + 2f * ppu, pFine)

    for ((ux, uy) in listOf(1f to 0f, -1f to 0f, 0f to -1f)) {
        fun line(a: Float, b: Float, p: ChartPaint) =
            cv.drawLine(cx + ux * a * ppu, cy + uy * a * ppu, cx + ux * b * ppu, cy + uy * b * ppu, p)
        fun hash(d: Float, h: Float, p: ChartPaint) {
            val px = d * ppu
            cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, p)
        }
        line(2f, 12.15f, pHeavy)
        for (n in 2..12) hash(n.toFloat(), half(if (n % 2 == 0) 1.5f else 0.75f, heavy), pHeavy)
        line(12.45f, scaleEnd, pFine)
        var n = 25                                         // half-MOA steps: 12.5, 13 … scaleEnd
        while (n * 0.5f <= scaleEnd + 0.01f) {
            hash(n * 0.5f, half(if (n % 4 == 0) 1.5f else 0.75f, fine), pFine)
            n++
        }
        var v = every
        while (v <= scaleEnd + 0.01f) {
            if (uy == 0f) {
                pNum.textAlign = TextAlign.CENTER
                cv.drawText(v.toString(), cx + ux * v * ppu, cy - half(1.5f, heavy) - s * 1.5f, pNum)
            } else {
                pNum.textAlign = TextAlign.LEFT
                cv.drawText(v.toString(), cx + half(1.5f, heavy) + s * 2f, cy - v * ppu + numSz * 0.35f, pNum)
            }
            v += every
        }
        if (uy == 0f) drawPlexArm(cv, cx, cy, ux, uy, 0f, listOf(sidePost * ppu to 1.5f * ppu, edge to 1.5f * ppu), edge, sidePost * ppu)
        else if (topResume * ppu < edge) cv.drawLine(cx, cy - topResume * ppu, cx, cy - edge, pFine)
    }

    // Lower arm: heavier stadia with a wind rung at every MOA.
    cv.drawLine(cx, cy + 2f * ppu, cx, cy + scaleEnd * ppu, pHeavy)
    pNum.textAlign = TextAlign.LEFT
    for (n in 2..scaleEnd.roundToInt()) {
        val w = if (n % every == 0) 8f else if (n % 2 == 0 && n > 2) 4f else 1f
        val h = half(w, heavy)
        val y = cy + n * ppu
        cv.drawLine(cx - h, y, cx + h, y, pHeavy)
        if (n % every == 0) cv.drawText(n.toString(), cx + h + s * 2f, y + numSz * 0.35f, pNum)
    }
    val bHalf = (bottomThick * ppu / 2f).coerceAtLeast(heavy)
    if (bottomPost * ppu < edge) cv.drawRect(cx - bHalf, cy + bottomPost * ppu, cx + bHalf, cy + edge, pFill)
}

/**
 * Leupold Boone & Crockett (VX-3HD 4.5-14x40 and VX-5HD 3-15x44; SFP, MOA at the highest
 * power). Spec sheet leupold.com/media/manuals/boone_crockett.pdf (©2021) prints: fine
 * lines 0.2 MOA (minorSpacing), heavy lines 0.7 MOA (majorSpacing), two holdover bars 2.2
 * and 4.8 MOA below centre reaching 2.2 and 3.0 MOA either side, a tick at 6.3 and the tip
 * of the bottom post at 7.8 (holdoverMarks; windageMarks = the two bars' and the tick's
 * half-widths). Measured from the sheet's vector drawing at the scale those values fix: the
 * bars are wedges that widen from the stadia to about 0.4 MOA at their ends, the tick is
 * 0.46 MOA wide, and the left, right and top posts begin 2.5 MOA from the centre
 * (postStart — Leupold does not dimension it). The posts have pointed tips.
 */
private fun drawLeupoldBooneCrockett(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val edge  = r + s * 4f
    fun post(tip: Float) = listOf(tip to thin / 2f, tip + (heavy - thin) / 2f to heavy / 2f, edge to heavy / 2f)
    val side = reticle.postStart.toFloat() * ppu
    val marks = reticle.holdoverMarks.map { it.toFloat() * ppu }
    val bottom = marks.lastOrNull() ?: side
    for ((ux, uy) in RETICLE_ARMS) drawPlexArm(cv, cx, cy, ux, uy, thin, post(if (uy > 0f) bottom else side), edge)
    val endHalf = (0.21f * ppu).coerceAtLeast(thin * 0.9f)
    marks.dropLast(1).forEachIndexed { i, d ->
        val y = cy + d
        val hw = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        if (i < 2) for (sign in listOf(1f, -1f)) cv.drawPath(ChartPath().apply {      // wedge bar
            moveTo(cx, y - thin / 2f); lineTo(cx + sign * hw, y - endHalf); lineTo(cx + sign * hw, y + endHalf)
            lineTo(cx, y + thin / 2f); close()
        }, pFill)
        else cv.drawRect(cx - hw, y - thin / 2f, cx + hw, y + thin / 2f, pFill)
    }
}

/**
 * Leupold FFP TMR (MK) — the Tactical Milling Reticle of the Mark 4HD and Mark 5HD, first
 * focal plane, in mils. Measured from the two detail drawings of Leupold's spec sheet
 * (leupold.com/media/binaryanvil/reticle/FFP_TMR_MK_v2.pdf, ©2023), each scaled by its own
 * 0.5 mil hash pitch; the printed values then agree (0.10 mil centre aperture, .05 / 0.20 /
 * 0.40 mil fine / medium / heavy lines, 0.20 and 0.40 mil hashes, 1.00 mil at 10, 0.75 and
 * 1.00 mil on the heavy line every 2.50 mil).
 *
 * All four arms are alike: a fine line from the open centre to 5 mil with a hash every
 * minorSpacing (0.5 mil) — 0.2 mil long at the halves, 0.4 at whole mils — as far as 4, then
 * 0.2 mil ticks every 0.2 mil to 5; a medium line from 5 to 10 with a 0.6 mil hash at every
 * mil; a 1 mil hash at 10 and the heavy line from there on, hashed every 2.5 mil (0.75 mil,
 * and 1 mil at every 5) and numbered at 10, 20 and 30.
 */
private fun drawLeupoldTmr(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val fine   = (0.05f * ppu).coerceAtLeast(s * 0.6f)
    val medium = (0.2f * ppu).coerceAtLeast(fine * 1.6f)
    val heavy  = (0.4f * ppu).coerceAtLeast(medium * 1.6f)
    val pFine   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = fine }
    val pMedium = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = medium }
    val pHeavy  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = heavy }
    val edgeU = (r + s * 4f) / ppu
    val half = reticle.minorSpacing.toFloat()
    val numSz = (0.6f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    for ((ux, uy) in RETICLE_ARMS) {
        fun line(a: Float, b: Float, p: ChartPaint) =
            cv.drawLine(cx + ux * a * ppu, cy + uy * a * ppu, cx + ux * b * ppu, cy + uy * b * ppu, p)
        fun hash(d: Float, len: Float, p: ChartPaint) {
            val h = (len * ppu / 2f).coerceAtLeast(p.strokeWidth / 2f + s * 0.6f)
            val px = d * ppu
            cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, p)
        }
        line(0.05f, 5f, pFine)
        for (n in 1..8) hash(n * half, if (n % 2 == 0) 0.4f else 0.2f, pFine)
        for (n in 1..4) hash(4f + n * 0.2f, 0.2f, pFine)
        line(5f, 10f, pMedium)
        for (n in 5..9) hash(n.toFloat(), 0.6f, pMedium)
        hash(10f, 1.0f, pMedium)
        if (edgeU > 10f) line(10f, edgeU, pHeavy)
        var n = 5                                           // 12.5, 15, 17.5 …
        while (n * 2.5f < edgeU) { hash(n * 2.5f, if (n % 2 == 0) 1.0f else 0.75f, pMedium); n++ }
        var v = 10
        while (v < edgeU) {
            if (uy == 0f) {
                pNum.textAlign = TextAlign.CENTER
                cv.drawText(v.toString(), cx + ux * v * ppu, cy + 0.5f * ppu + numSz * 1.2f, pNum)
            } else {
                pNum.textAlign = TextAlign.RIGHT
                cv.drawText(v.toString(), cx - 0.5f * ppu - s * 2f, cy + uy * v * ppu + numSz * 0.35f, pNum)
            }
            v += 10
        }
    }
}

/**
 * The stadia of Nightforce's MIL-C and MIL-XT: a 0.05 mil centre dot, each arm starting
 * 0.1 mil out and running to [ends] (right, left, down, up — in mils), with a tick every
 * minorSpacing (0.2 mil) — 0.2 mil long and to one side only, the two next to each whole mil
 * on one side and the two in the middle on the other — and a 0.6 mil hash at every whole
 * mil. Arms flagged in [numbered] get their whole mils numbered: above the windage arms, to
 * the left of the vertical ones.
 */
private fun drawNightforceMilScales(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset,
    lineW: Float, ends: List<Float>, numbered: List<Boolean>
) {
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val pitch = reticle.minorSpacing.toFloat()
    val perMil = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(2)
    val numSz = (0.2f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    cv.drawCircle(cx, cy, (0.025f * ppu).coerceAtLeast(lineW * 0.8f), pFill)
    for ((i, arm) in RETICLE_ARMS.withIndex()) {
        val (ux, uy) = arm
        val end = ends[i]
        cv.drawLine(cx + ux * 0.1f * ppu, cy + uy * 0.1f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        // "Side A" of a tick is up on the windage arms and left on the vertical ones.
        val ax = if (uy == 0f) 0f else -1f
        val ay = if (uy == 0f) -1f else 0f
        var n = 1
        while (n * pitch <= end + 0.001f) {
            val px = n * pitch * ppu
            val x = cx + ux * px; val y = cy + uy * px
            val m = n % perMil
            if (m == 0) {
                val h = (0.3f * ppu).coerceAtLeast(lineW / 2f + s * 1.2f)
                cv.drawLine(x + ax * h, y + ay * h, x - ax * h, y - ay * h, pLine)
                if (numbered[i]) {
                    val label = (n / perMil).toString()
                    if (uy == 0f) { pNum.textAlign = TextAlign.CENTER; cv.drawText(label, x, y - h - s * 1.5f, pNum) }
                    else { pNum.textAlign = TextAlign.RIGHT; cv.drawText(label, x - h - s * 2f, y + numSz * 0.35f, pNum) }
                }
            } else {
                val h = (0.2f * ppu).coerceAtLeast(lineW / 2f + s * 0.8f)
                val middle = m == 2 || m == perMil - 2
                // Windage arms: middle ticks up, outer ticks down. Vertical arms: outer ticks left, middle right.
                val sign = if (uy == 0f) (if (middle) 1f else -1f) else (if (middle) -1f else 1f)
                if (n == 1 && uy != 0f) cv.drawLine(x - 0.1f * ppu, y, x + 0.1f * ppu, y, pLine)
                else cv.drawLine(x, y, x + ax * sign * (if (n == 1) h / 2f else h), y + ay * sign * (if (n == 1) h / 2f else h), pLine)
            }
            n++
        }
    }
}

/**
 * Nightforce MIL-R (mils; first focal plane on the B.E.A.S.T., ATACR F1 and SHV 4-14x50 F1,
 * second focal plane on the ATACR 5-25x56 SFP and NXS). Measured from Nightforce's reticle
 * sheet (NFO_MILRsheet_20160114): its front page shows the whole first-focal-plane reticle
 * and p.2 a lettered diagram of the second-focal-plane one, each scaled here by its own 1 mil
 * hash pitch. The printed table then agrees: A 10 mil between the windage end bars, F / G / J
 * 1 mil centre cross and first hashes, K whole-mil and L half-mil hashes (0.8 / 0.4 mil in
 * the first focal plane, 0.6 / 0.2 in the second — windageMarks), M 2 mil bar at the foot of
 * the lower scale, I 0.2 mil gap to the 0.5 mil (D) posts, O 2 mil ranging bar, P 0.2 and
 * Q 0.1 mil fine pitch.
 *
 * Layout: a floating 1 mil centre cross; every hash stands on its own 0.4 mil piece of line
 * (0.6 mil at the first mil), so the stadia read as dashes. The windage arms carry their
 * hashes below the line only, are in 0.2 mil ticks over their last mil and end in 1 mil bars
 * 5 mil out; the upper arm ends in a 1 mil bar at 5 mil; the lower arm runs to holdoverMarks[0]
 * (15 mil in the first focal plane, 5 on the second-focal-plane scopes drawn here), its last
 * mil in 0.1 mil ticks on alternating sides, and ends in a 2 mil bar. Hollow pointed posts
 * start 0.2 mil beyond the scales (postStart at the sides). The ranging scale — a 2 mil bar
 * with a 2 mil stem in 0.1 mil ticks — sits 3.5 mil right of and 3 mil below centre. The
 * windage 2 and 4 and the even mils of the lower scale are numbered; the ranging scale's own
 * numbers are not drawn. The first-focal-plane drawing has no hash 4.5 mil up; the other has.
 */
private fun drawNightforceMilR(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val lineW = (0.035f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val pPost = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (0.1f * ppu).coerceAtLeast(lineW * 1.6f) }
    val whole = reticle.windageMarks[0].toFloat() / 2f
    val half = reticle.windageMarks[1].toFloat() / 2f
    val depth = reticle.holdoverMarks[0].toFloat()
    val ffp = reticle.sfpMagnification == 0.0
    val edgeU = (r + s * 4f) / ppu
    val numSz = ((if (ffp) 0.28f else 0.19f) * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    fun len(units: Float) = if (units > 0f) (units * ppu).coerceAtLeast(lineW / 2f + s * 0.7f) else 0f
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val up = uy < 0f
        val end = if (uy > 0f) depth else 5f
        fun seg(a: Float, b: Float) =
            cv.drawLine(cx + ux * a * ppu, cy + uy * a * ppu, cx + ux * b * ppu, cy + uy * b * ppu, pLine)
        // A mark across the arm at [d]: [a] towards the top / left, [b] towards the bottom / right.
        fun mark(d: Float, a: Float, b: Float) {
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            if (windage) cv.drawLine(x, y - len(a), x, y + len(b), pLine)
            else cv.drawLine(x - len(a), y, x + len(b), y, pLine)
        }
        seg(0f, 0.5f)
        seg(0.6f, 1.2f); mark(1f, 0.5f, 0.5f)
        var n = 3                                           // half mils from 1.5
        while (n * 0.5f < end - 0.01f) {
            val d = n * 0.5f
            val inFine = !up && d > end - 1f + 0.01f        // the last mil has its own ticks
            if (!inFine) {
                if (up || d < end - 1f - 0.01f) seg(d - 0.2f, d + 0.2f)
                val l = if (n % 2 == 0) whole else half
                if (windage) mark(d, 0f, l)
                else if (!(up && ffp && n == 9)) mark(d, l, l)
            }
            n++
        }
        if (up) seg(end - 0.18f, end) else seg(end - 1.2f, end)
        if (windage) for (k in 1..4) mark(end - 1f + k * 0.2f, 0f, half)
        else if (!up) for (k in 1..9) { if (k % 2 == 1) mark(end - 1f + k * 0.1f, 0f, 0.2f) else mark(end - 1f + k * 0.1f, 0.2f, 0f) }
        val bar = if (windage || up) 0.5f else 1f
        mark(end, bar, bar)
        if (windage) {
            pNum.textAlign = TextAlign.CENTER
            for (v in listOf(2, 4)) cv.drawText(v.toString(), cx + ux * v * ppu, cy - 0.7f * ppu, pNum)
        } else if (!up) {
            pNum.textAlign = TextAlign.RIGHT
            var v = 2
            while (v < end && v < edgeU) { cv.drawText(v.toString(), cx - 0.86f * ppu, cy + v * ppu + numSz * 0.35f, pNum); v += 2 }
        }
        // Hollow pointed post: two edges 0.5 mil apart meeting at the tip, and a centre line.
        if (!up) {
            val tip = if (windage) reticle.postStart.toFloat() else end + 0.2f
            if (tip < edgeU) {
                val sh = (tip + 1f).coerceAtMost(edgeU)
                val w = 0.25f * (sh - tip)
                for (o in listOf(-1f, 1f)) {
                    val ox = -uy * o * w * ppu; val oy = ux * o * w * ppu
                    cv.drawLine(cx + ux * tip * ppu, cy + uy * tip * ppu, cx + ux * sh * ppu + ox, cy + uy * sh * ppu + oy, pPost)
                    if (sh < edgeU) cv.drawLine(cx + ux * sh * ppu + ox, cy + uy * sh * ppu + oy, cx + ux * edgeU * ppu + ox, cy + uy * edgeU * ppu + oy, pPost)
                }
                seg(tip, edgeU)
            }
        }
    }
    // Ranging scale: the bar's middle is 3.5 mil right of and 3 mil below centre.
    val bx = cx + 3.5f * ppu
    val by = cy + 3f * ppu
    cv.drawLine(bx - ppu, by, bx + ppu, by, pLine)
    cv.drawLine(bx, by, bx, by - 2f * ppu, pLine)
    val t = half * ppu
    for (i in -10..10) {
        val x = bx + i * 0.1f * ppu
        when {
            i == 0 || i == -10 || i == 10 -> cv.drawLine(x, by - 0.3f * ppu, x, by + 0.3f * ppu, pLine)
            i % 2 != 0 -> cv.drawLine(x, by, x, by + t, pLine)
            else -> cv.drawLine(x, by, x, by - t, pLine)
        }
    }
    for (i in 1..20) {
        val y = by - i * 0.1f * ppu
        when {
            i % 10 == 0 -> cv.drawLine(bx - 0.3f * ppu, y, bx + 0.3f * ppu, y, pLine)
            i % 2 != 0 -> cv.drawLine(bx, y, bx + t, y, pLine)
            else -> cv.drawLine(bx, y, bx - t, y, pLine)
        }
    }
}

/** Half-width, in mils, of the MIL-XT tree's row at [row] mils below centre (rows 1–4: 3, 5–8: 4, 9–12: 5). */
internal fun milXtRowHalfWidth(row: Int): Int = 3 + ((row.coerceAtLeast(1) - 1) / 4).coerceAtMost(2)

/**
 * Nightforce MIL-XT (first focal plane, mils; ATACR, NX8 and NX6 F1 scopes). Measured from
 * Nightforce's reticle sheet (nightforceoptics.com/content/files/products/MIL-XT-Reticle-Sheet-2026.pdf):
 * the lettered diagram on p.2 scaled by its 0.2 mil tick pitch — the table then agrees
 * (B .05 centre dot, D .2, E 1, G .5, H .2, I .6, L / N .05 and M .1 dots) — and the tree's
 * full extent from the whole-reticle view on p.1.
 *
 * Layout: the MIL-C's stadia (see [drawNightforceMilScales]) with the windage scale running
 * to 10 mil and the upper scale to 5, both numbered; below the windage stadia a tree — at
 * every whole mil a row of dots 0.2 mil apart starting 0.4 mil from the stadia, 0.1 mil dots
 * at whole mils and 0.05 mil dots between, reaching 3 mil either side on rows 1–4, 4 mil on
 * rows 5–8 and 5 mil on rows 9–12 ([milXtRowHalfWidth]), numbered at both ends (large on the
 * even rows); between the rows, 0.05 mil dots at the half mils. The sheet's whole-reticle
 * view is cut off below row 12, so nothing lower is drawn.
 */
private fun drawNightforceMilXt(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val lineW = (0.035f * ppu).coerceAtLeast(s * 0.6f)
    val edgeU = (r + s * 4f) / ppu
    drawNightforceMilScales(cv, cx, cy, ppu, s, reticle, lineW,
        ends = listOf(10f, 10f, edgeU.coerceAtMost(12.6f), 5f), numbered = listOf(true, true, false, true))
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val small = (0.025f * ppu).coerceAtLeast(s * 0.45f)
    val big   = (0.05f * ppu).coerceAtLeast(small * 1.7f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; bold = true }
    for (row in 1..12) {
        if (row > edgeU) break
        val y = cy + row * ppu
        val hw = milXtRowHalfWidth(row)
        for (k in 2..hw * 5) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * 0.2f * ppu, y, if (k % 5 == 0) big else small, pFill)
        // Sparse dots at the half mils of the half-row above this one.
        val hwAbove = milXtRowHalfWidth(row - 1)
        for (j in 0 until hwAbove) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * (j + 0.5f) * ppu, y - 0.5f * ppu, small, pFill)
        pNum.textSize = ((if (row % 2 == 0) 0.4f else 0.2f) * ppu).coerceAtLeast(s * (if (row % 2 == 0) 5.5f else 4f))
        val nx = (hw + 0.4f) * ppu
        pNum.textAlign = TextAlign.CENTER
        cv.drawText(row.toString(), cx + nx, y + pNum.textSize * 0.35f, pNum)
        cv.drawText(row.toString(), cx - nx, y + pNum.textSize * 0.35f, pNum)
    }
}

/**
 * Nightforce MIL-C (first focal plane, mils; ATACR, NX8 and NX6 F1 scopes). Measured from the
 * vector diagram on p.2 of Nightforce's reticle sheet
 * (nightforceoptics.com/content/files/products/MIL-C-Reticle-Sheet-2026.pdf), scaled by its
 * 0.2 mil tick pitch; the printed table then agrees (A 10 mil between the windage scale's
 * ends, E .2, F 1, G .05 centre dot, I .2 gap to the posts, J .6, K .2, L .1, N 2).
 *
 * Layout: 0.05 mil centre dot, the arms starting 0.1 mil out; a tick every minorSpacing
 * (0.2 mil) — 0.2 mil long and to one side only, the two next to each whole mil on one side
 * and the two in the middle on the other — and a 0.6 mil hash at every whole mil, numbered.
 * The windage scale runs to 5 mil each way and the upper scale to 5 mil; the lower scale runs
 * on past the view. Pointed, hollow posts start at postStart (5.2 mil) left and right. Low
 * and right of centre sits the ranging scale: a 2 mil bar and a 2 mil stem in 0.1 mil ticks.
 * Line thickness is .033 to .042 mil by scope — at the pixel floor.
 */
private fun drawNightforceMilC(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val lineW = (0.035f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edgeU = (r + s * 4f) / ppu
    drawNightforceMilScales(cv, cx, cy, ppu, s, reticle, lineW,
        ends = listOf(5f, 5f, edgeU, 5f), numbered = listOf(true, true, true, false))
    // Pointed hollow posts left and right: two edges 0.4 mil apart meeting at the tip, and a centre line.
    val tip = reticle.postStart.toFloat() * ppu
    val full = tip + 0.8f * ppu
    val ph = 0.2f * ppu
    val edge = r + s * 4f
    for (sign in listOf(1f, -1f)) {
        for (o in listOf(-1f, 1f)) {
            cv.drawLine(cx + sign * tip, cy, cx + sign * full, cy + o * ph, pLine)
            cv.drawLine(cx + sign * full, cy + o * ph, cx + sign * edge, cy + o * ph, pLine)
        }
        cv.drawLine(cx + sign * tip, cy, cx + sign * edge, cy, pLine)
    }
    // Ranging scale: bar 2 mil wide centred 3.09 mil right and 2.99 mil below centre, stem 2 mil up from it.
    val bx = cx + 3.09f * ppu
    val by = cy + 2.99f * ppu
    cv.drawLine(bx - ppu, by, bx + ppu, by, pLine)
    cv.drawLine(bx, by, bx, by - 2f * ppu, pLine)
    for (i in -10..10) {
        val h = (if (i == -10 || i == 10) 0.25f else if (i == 0) 0.3f else 0.055f) * ppu
        cv.drawLine(bx + i * 0.1f * ppu, by - h, bx + i * 0.1f * ppu, by + h, pLine)
    }
    for (i in 1..20) {
        val h = (if (i % 10 == 0) 0.3f else 0.055f) * ppu
        cv.drawLine(bx - h, by - i * 0.1f * ppu, bx + h, by - i * 0.1f * ppu, pLine)
    }
}

// Primary Arms ACSS Nova 5.56/.308 (SLx 1-6x24 SFP Gen IV), MOA at 6x — measured; see drawPaAcssNova().
private val PA_NOVA_SMALL_HASHES = listOf(1.75f, 4.72f, 7.89f, 11.71f, 16.31f)   // 250, 350 … 650 yd
private val PA_NOVA_LEADS = listOf(5.83f to 1.0f, 11.32f to 1.5f)                 // 3 and 6 mph: distance to height
private const val PA_NOVA_LINE        = 0.63f
private const val PA_NOVA_POST        = 1.5f
private const val PA_NOVA_BOTTOM_POST = 19.06f
private const val PA_NOVA_DOT_DIA     = 1.26f

/**
 * Primary Arms ACSS Nova 5.56/.308 (SLx 1-6x24 SFP Gen IV; second focal plane — the manual:
 * "your auto-ranging and holds are for MAX MAGNIFICATION ONLY", drawing "shown at 6x").
 * No subtension table is published, so it is measured from the vector drawing of the
 * reticle manual (p.3, linked from the product page) and scaled by the ranging stadia: the
 * four large hashes are 18 in wide at 300, 400, 500 and 600 yd, and all four give the same
 * scale to 0.3%. The 400 / 500 / 600 yd depths that result match the ACSS Raptor's.
 *
 * Layout: fibre centre dot (the 50 / 200 yd zero); a 0.63 MOA wire crosshair; large hashes at
 * holdoverMarks (300–600 yd, half-widths windageMarks) with 1 MOA hashes at the 50 yd steps
 * between (250 … 650 yd); 1.5 MOA posts from postStart (17.1 MOA) left, right and top — the
 * post tips are the 9 mph lead — and from 19.1 MOA below, the 700 yd hold; lead bars at 5.8
 * (3 mph) and 11.3 MOA (6 mph) on the windage wire.
 */
private fun drawPaAcssNova(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (PA_NOVA_LINE * ppu).coerceAtLeast(s * 0.9f)
    val heavy = (PA_NOVA_POST * ppu).coerceAtLeast(lineW * 1.8f)
    val edge = r + s * 4f
    for ((ux, uy) in RETICLE_ARMS) {
        val tip = (if (uy > 0f) PA_NOVA_BOTTOM_POST else reticle.postStart.toFloat()) * ppu
        drawPlexArm(cv, cx, cy, ux, uy, lineW, listOf(tip to lineW / 2f, tip + (heavy - lineW) / 2f to heavy / 2f, edge to heavy / 2f), edge)
    }
    val half = lineW / 2f
    for ((d, hgt) in PA_NOVA_LEADS) for (sign in listOf(1f, -1f)) {
        val x = cx + sign * d * ppu
        cv.drawRect(x - half, cy - hgt * ppu / 2f, x + half, cy + hgt * ppu / 2f, pFill)
    }
    for (d in PA_NOVA_SMALL_HASHES) cv.drawRect(cx - 0.51f * ppu, cy + d * ppu - half, cx + 0.51f * ppu, cy + d * ppu + half, pFill)
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val w = (reticle.windageMarks.getOrNull(i) ?: 1.5).toFloat() * ppu
        cv.drawRect(cx - w, cy + d.toFloat() * ppu - half, cx + w, cy + d.toFloat() * ppu + half, pFill)
    }
    cv.drawCircle(cx, cy, (PA_NOVA_DOT_DIA * ppu / 2f).coerceAtLeast(lineW * 0.9f), pFill)
}

// Primary Arms ACSS Raptor 5.56 (SLx 3x MicroPrism) — measured, MOA; see drawPaAcssRaptor().
private const val PA_RAPTOR_CHEV_H      = 2.85f    // chevron tip to base
private const val PA_RAPTOR_CHEV_APEX   = 1.27f    // tip to the inner apex
private const val PA_RAPTOR_RING_THICK  = 3.5f
private const val PA_RAPTOR_STADIA_TOP  = 3.01f
private const val PA_RAPTOR_LINE        = 0.4f
private const val PA_RAPTOR_DOT_DIA     = 0.66f
private val PA_RAPTOR_WIND_DOTS = listOf(listOf(4.29f), listOf(2.79f, 5.58f), listOf(3.59f, 7.18f))

/**
 * Primary Arms ACSS Raptor 5.56 / 5.45 / .308, yard version, as etched in the SLx 3x
 * MicroPrism (fixed 3x). Primary Arms publishes no subtension table, so — as for the ACSS
 * CQB-M5 — everything is measured from the vector artwork of its reticle manual (p.3, linked
 * from the product page as the reticle manual) and scaled by the auto-ranging marks: the
 * chevron's base and the three hashes are 18 in wide at 300, 400, 500 and 600 yd, and all
 * four agree on one scale to half a percent.
 *
 * Layout: a thick horseshoe centred on the chevron's tip (majorSpacing = band centreline
 * radius, 3.5 MOA thick) whose ends are 45° below horizontal; the chevron, tip up — its tip
 * the 100 yd zero, 5.7 MOA wide at the base (minorSpacing = half of that); a 0.4 MOA stadia
 * from just under the chevron to the last hash, with hashes at holdoverMarks (the 400, 500
 * and 600 yd holds; windageMarks = their half-widths) and wind dots either side of them.
 * No crosshair.
 *
 * The SLx 1-6x24 FFP Gen III carries the same chevron, stadia and wind dots (its manual's
 * drawing, scaled by its own 18 in marks, puts every hash and dot on the prism's values to
 * 0.3%) inside a larger, thicker horseshoe: band 13.87 to 17.90 MOA, so that preset sets
 * majorSpacing 15.89 and postStart = the band's thickness, 4.03 (0 = the prism's 3.5).
 */
private fun drawPaAcssRaptor(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val ringThick = if (reticle.postStart > 0.0) reticle.postStart.toFloat() else PA_RAPTOR_RING_THICK
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (ringThick * ppu).coerceAtLeast(s * 2f),
        listOf(135f to 270f))
    val hw = reticle.minorSpacing.toFloat() * ppu
    val h = PA_RAPTOR_CHEV_H * ppu
    val apex = PA_RAPTOR_CHEV_APEX * ppu
    val innerHw = (h - apex) * hw / h
    cv.drawPath(ChartPath().apply {
        moveTo(cx, cy); lineTo(cx + hw, cy + h); lineTo(cx + innerHw, cy + h); lineTo(cx, cy + apex)
        lineTo(cx - innerHw, cy + h); lineTo(cx - hw, cy + h); close()
    }, pFill)
    val half = (PA_RAPTOR_LINE * ppu / 2f).coerceAtLeast(s * 0.5f)
    val marks = reticle.holdoverMarks.map { it.toFloat() * ppu }
    if (marks.isNotEmpty()) cv.drawRect(cx - half, cy + PA_RAPTOR_STADIA_TOP * ppu, cx + half, cy + marks.last() + half, pFill)
    val dotR = (PA_RAPTOR_DOT_DIA * ppu / 2f).coerceAtLeast(s * 0.9f)
    marks.forEachIndexed { i, d ->
        val y = cy + d
        val w = (reticle.windageMarks.getOrNull(i) ?: 1.5).toFloat() * ppu
        cv.drawRect(cx - w, y - half, cx + w, y + half, pFill)
        for (x in PA_RAPTOR_WIND_DOTS.getOrNull(i).orEmpty()) {
            cv.drawCircle(cx + x * ppu, y, dotR, pFill); cv.drawCircle(cx - x * ppu, y, dotR, pFill)
        }
    }
}

/**
 * Primary Arms ACSS Griffin X MIL, as etched in the SLx 3x MicroPrism (fixed 3×; mils).
 * Primary Arms publishes no subtension table; the reticle manual's vector drawing (p.2) is
 * scaled by its own mil grid — the dots are 1 mil apart, and with the chevron's tip as the
 * origin every one lands on a whole mil.
 *
 * Layout: a chevron, tip up, 0.82 mil tall with legs at 45° (minorSpacing = half-width); a
 * horseshoe centred on the tip, 4.24 to 5.66 mil in radius (majorSpacing = centreline), open
 * 45° either side of straight down; a 0.14 mil post from 1 to 10 mil below the tip with a
 * hash at every mil from 2 — 1.25, 1.0 and 0.84 mil wide at 2, 3 and 4 mil (an 18 in target
 * at 400, 500 and 600 yd), 0.5 mil from 6 to 9, and 1 mil with barbell ends at 5 and 10; and
 * a grid of 0.22 mil dots at whole mils — two either side on rows 2 and 3, three on row 4,
 * four on rows 5 to 10.
 */
private fun drawPaAcssGriffinXMil(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (1.42f * ppu).coerceAtLeast(s * 2f), listOf(135f to 270f))
    val hw = reticle.minorSpacing.toFloat() * ppu
    val apex = 0.49f * ppu
    cv.drawPath(ChartPath().apply {
        moveTo(cx, cy); lineTo(cx + hw, cy + hw); lineTo(cx + hw - apex, cy + hw); lineTo(cx, cy + apex)
        lineTo(cx - hw + apex, cy + hw); lineTo(cx - hw, cy + hw); close()
    }, pFill)
    val half = (0.072f * ppu).coerceAtLeast(s * 0.5f)
    cv.drawPath(ChartPath().apply {
        moveTo(cx, cy + 1f * ppu); lineTo(cx + half, cy + 1f * ppu + half); lineTo(cx + half, cy + 10f * ppu + half)
        lineTo(cx - half, cy + 10f * ppu + half); lineTo(cx - half, cy + 1f * ppu + half); close()
    }, pFill)
    val dotR = (0.11f * ppu).coerceAtLeast(s * 0.8f)
    for (row in 2..10) {
        val y = cy + row * ppu
        val w = when (row) { 2 -> 0.625f; 3 -> 0.5f; 4 -> 0.42f; 5, 10 -> 0.5f; else -> 0.25f } * ppu
        cv.drawRect(cx - w, y - half, cx + w, y + half, pFill)
        if (row == 5 || row == 10) for (sign in listOf(-1f, 1f)) {
            val x = cx + sign * w
            cv.drawRect(minOf(x, x - sign * 0.11f * ppu), y - 0.125f * ppu, maxOf(x, x - sign * 0.11f * ppu), y + 0.125f * ppu, pFill)
        }
        val cols = when (row) { 2, 3 -> 2; 4 -> 3; else -> 4 }
        for (c in 1..cols) { cv.drawCircle(cx + c * ppu, y, dotR, pFill); cv.drawCircle(cx - c * ppu, y, dotR, pFill) }
    }
}

/**
 * A chevron, tip up at ([cx], [cy]), whose legs — [leg] long on the outside, [thick] thick and
 * [halfAngle]° from the vertical — are cut square at their ends (Primary Arms' small "G2"
 * chevrons; the older ACSS chevrons are cut level).
 */
private fun squareCutChevron(cx: Float, cy: Float, leg: Float, thick: Float, halfAngle: Float = 41.2f): ChartPath {
    val a = halfAngle * PI / 180.0
    val sn = kotlin.math.sin(a).toFloat(); val cs = kotlin.math.cos(a).toFloat()
    val ox = leg * sn; val oy = leg * cs                    // outer corner of a leg's end
    val ix = ox - thick * cs; val iy = oy + thick * sn      // inner corner
    return ChartPath().apply {
        moveTo(cx, cy); lineTo(cx + ox, cy + oy); lineTo(cx + ix, cy + iy); lineTo(cx, cy + thick / sn)
        lineTo(cx - ix, cy + iy); lineTo(cx - ox, cy + oy); close()
    }
}

/**
 * The heavy outer bars of Primary Arms' PLxC 1-8x24 "G2" reticles, in mils: 0.87 mil bars
 * left and right from [sideStart] and below from [bottomStart], marked every 5 mil — on the
 * side bars a 0.42 mil tab hanging 0.5 mil below (1 mil at the tens), on the bottom bar a
 * cross piece 1.86 mil wide (2.86 at the tens). Nothing above centre. Measured from the "8X
 * Magnification" views of both reticle manuals, which agree.
 */
private fun drawPaG2OuterBars(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, sideStart: Float, bottomStart: Float
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val edge = r + s * 4f
    val half = 0.435f * ppu
    val mark = 0.21f * ppu
    for (sign in listOf(-1f, 1f)) {
        val x0 = cx + sign * sideStart * ppu; val x1 = cx + sign * edge
        cv.drawRect(minOf(x0, x1), cy - half, maxOf(x0, x1), cy + half, pFill)
    }
    cv.drawRect(cx - half, cy + bottomStart * ppu, cx + half, cy + edge, pFill)
    var m = 5
    while (m * ppu < edge) {
        val tens = m % 10 == 0
        if (m > sideStart + 0.5f) for (sign in listOf(-1f, 1f)) {
            val x = cx + sign * m * ppu
            cv.drawRect(x - mark, cy, x + mark, cy + (if (tens) 1.43f else 0.935f) * ppu, pFill)
        }
        if (m > bottomStart + 0.5f) {
            val w = (if (tens) 1.43f else 0.93f) * ppu
            cv.drawRect(cx - w, cy + m * ppu - mark, cx + w, cy + m * ppu + mark, pFill)
        }
        m += 5
    }
}

// Primary Arms ACSS Raptor 5.56/.308 Y G2 — measured, mils; see drawPaAcssRaptorG2().
private val PA_RAPTOR_G2_LEADS = listOf(1.70f to 0.285f, 3.30f to 0.36f, 5.00f to 0.44f)   // moving-target dots: distance, diameter
private val PA_RAPTOR_G2_BARS  = listOf(1.215f, 1.385f, 1.62f, 1.94f, 2.43f, 3.24f)        // half-heights of the bars at 6–11 mil
private val PA_RAPTOR_G2_TICKS = listOf(1.38f, 2.30f, 3.42f, 4.77f, 6.40f)                 // ticks between the BDC hashes
private val PA_RAPTOR_G2_WIND  = listOf(0.625f, 0.82f, 1.05f, 1.31f, 1.57f)                // 5 mph dot on each row; 10 mph is twice as far
private val PA_RAPTOR_G2_NUM_X = listOf(1.88f, 3.14f, 4.72f)                               // where the 4 / 6 / 8 beside the rows sit

/**
 * Primary Arms ACSS Raptor 5.56/.308 Y G2, as etched in the PLxC 1-8x24 FFP (first focal
 * plane; drawn in mils). Primary Arms publishes no subtension table; its reticle manual's
 * drawings are vector art, scaled here by the ranging ladders, whose bars are 1 mil apart
 * (the manual marks the innermost one "6 MILs"). At that scale every auto-ranging feature
 * checks out: the five BDC hashes are 18 in wide at 400–800 yd and the ladder's bars 5 ft 10 in
 * tall at 800–300 yd, all within half a percent.
 *
 * Layout: a small chevron, tip up — the tip is the aiming point — inside a horseshoe 0.94 to
 * 1.25 mil in radius (majorSpacing = centreline), open 42° either side of straight down;
 * three moving-target dots either side at 1.7 / 3.3 / 5 mil; ranging ladders from 6 to 11 mil
 * — a 0.11 mil line crossed by bars of growing height, the last with a tick at every mil —
 * then heavy bars from postStart (12 mil). Below, a 0.11 mil stadia from 0.94 mil (300 yd)
 * to the 800 yd hash, with a hash at each holdoverMarks depth (windageMarks = half-widths), a
 * short tick between hashes, 5 and 10 mph wind dots either side of each hash, and "4", "6",
 * "8" beside the 400, 600 and 800 yd rows; the heavy bottom bar starts at 8.36 mil. Nothing
 * above centre. The manual's 8× view shows a field about 24 mil in radius; vertExtent is a
 * close-up of the part holdovers reach.
 */
private fun drawPaAcssRaptorG2(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val line = (0.055f * ppu).coerceAtLeast(s * 0.5f)                // half of the 0.11 mil lines
    val numSz = (0.85f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = TextAlign.CENTER }
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (0.318f * ppu).coerceAtLeast(s * 1.6f),
        listOf(131.9f to 276.3f))
    cv.drawPath(squareCutChevron(cx, cy, reticle.minorSpacing.toFloat() / 0.659f * ppu, 0.117f * ppu), pFill)
    for (sign in listOf(-1f, 1f)) {
        for ((d, dia) in PA_RAPTOR_G2_LEADS) cv.drawCircle(cx + sign * d * ppu, cy, (dia * ppu / 2f).coerceAtLeast(s * 0.9f), pFill)
        val x0 = cx + sign * 6f * ppu; val x1 = cx + sign * 11.22f * ppu
        cv.drawRect(minOf(x0, x1), cy - line, maxOf(x0, x1), cy + line, pFill)
        PA_RAPTOR_G2_BARS.forEachIndexed { i, h ->
            val x = cx + sign * (6 + i) * ppu
            cv.drawRect(x - line, cy - h * ppu, x + line, cy + h * ppu, pFill)
            // every other bar is numbered with its range in hundreds of yards: 8, 6, 4
            if (i % 2 == 0) cv.drawText((8 - i).toString(), x, cy - (h + 0.34f) * ppu, pNum)
        }
        val xe = cx + sign * 11f * ppu
        for (n in -3..3) cv.drawRect(minOf(xe, x1), cy + n * ppu - line, maxOf(xe, x1), cy + n * ppu + line, pFill)
        cv.drawText("10", cx + sign * 10f * ppu, cy + 2.83f * ppu + numSz * 0.72f, pNum)
    }
    val marks = reticle.holdoverMarks.map { it.toFloat() }
    if (marks.isNotEmpty()) {
        val top = cy + 0.94f * ppu; val bottom = cy + marks.last() * ppu + line
        cv.drawPath(ChartPath().apply {
            moveTo(cx, top); lineTo(cx + line, top + line); lineTo(cx + line, bottom)
            lineTo(cx - line, bottom); lineTo(cx - line, top + line); close()
        }, pFill)
    }
    for (d in PA_RAPTOR_G2_TICKS) cv.drawRect(cx - 0.14f * ppu, cy + d * ppu - line, cx + 0.14f * ppu, cy + d * ppu + line, pFill)
    val dotR = (0.118f * ppu).coerceAtLeast(s * 0.8f)
    pNum.textSize = (0.8f * ppu).coerceAtLeast(s * 5f)
    marks.forEachIndexed { i, d ->
        val y = cy + d * ppu
        val w = (reticle.windageMarks.getOrNull(i) ?: 0.5).toFloat() * ppu
        cv.drawRect(cx - w, y - line, cx + w, y + line, pFill)
        val wind = PA_RAPTOR_G2_WIND.getOrNull(i) ?: return@forEachIndexed
        for (k in 1..2) { cv.drawCircle(cx + k * wind * ppu, y, dotR, pFill); cv.drawCircle(cx - k * wind * ppu, y, dotR, pFill) }
        if (i % 2 == 0) {
            val lx = (PA_RAPTOR_G2_NUM_X.getOrNull(i / 2) ?: (2f * wind + 0.62f)) * ppu
            cv.drawText((4 + i).toString(), cx + lx, y + pNum.textSize * 0.36f, pNum)
            cv.drawText((4 + i).toString(), cx - lx, y + pNum.textSize * 0.36f, pNum)
        }
    }
    drawPaG2OuterBars(cv, cx, cy, r, ppu, s, reticle.postStart.toFloat(), 8.36f)
    cv.drawText("10", cx - 2.65f * ppu, cy + 10f * ppu + pNum.textSize * 0.36f, pNum)
}

/** Dots either side of centre on row [row] (mils) of the ACSS Griffin MIL G2's grid. */
internal fun griffinMilG2RowHalfWidth(row: Int): Int = when {
    row < 2 || row > 14 -> 0
    row == 2 -> 1
    row <= 4 -> 3
    row >= 7 && row % 2 == 1 -> 6
    else -> 5
}

/**
 * Primary Arms ACSS Griffin MIL G2, as etched in the PLxC 1-8x24 FFP (first focal plane,
 * mils). No published subtension table: measured from the vector drawings of the reticle
 * manual, scaled by the half-mil hashes of its own stadia (the manual numbers them 1–10) —
 * the grid dots then sit on whole mils and the ranging bars are 5 ft 10 in at 600–300 yd.
 *
 * Layout: a small chevron, tip up, in a horseshoe 1.0 to 1.25 mil in radius (majorSpacing =
 * centreline) open 42° either side of straight down. Left and right, a 0.11 mil stadia from
 * 1.5 to 9 mil: a tick every half mil, longer at 2, 3 and 4, a barbell at 5, and ranging
 * bars at 6, 7, 8 and 9 mil numbered 6 / 5 / 4 / 3 (hundreds of yards); heavy bars from
 * postStart (10 mil). Below, a stadia from 1 to 14 mil with a tick every half mil and a hash
 * at every mil — 1.25, 1.0 and 0.84 mil wide at 2, 3 and 4 mil, barbells at 5 and 10, 0.5 mil
 * elsewhere — and a grid of 0.12 mil dots at whole mils ([griffinMilG2RowHalfWidth]: 1 either
 * side on row 2, 3 on rows 3–4, then 5, with a sixth on the odd rows from 7), even rows
 * numbered at both ends; the heavy bottom bar starts at 15 mil. Nothing above centre.
 */
private fun drawPaAcssGriffinMilG2(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val line = (0.057f * ppu).coerceAtLeast(s * 0.5f)
    val numSz = (0.8f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true; textAlign = TextAlign.CENTER }
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (0.25f * ppu).coerceAtLeast(s * 1.6f),
        listOf(131.8f to 276.5f))
    cv.drawPath(squareCutChevron(cx, cy, reticle.minorSpacing.toFloat() / 0.659f * ppu, 0.112f * ppu), pFill)
    val bars = listOf(1.62f, 1.94f, 2.43f, 3.24f)
    for (sign in listOf(-1f, 1f)) {
        val x0 = cx + sign * 1.5f * ppu; val x1 = cx + sign * 9f * ppu + sign * line
        cv.drawRect(minOf(x0, x1), cy - line, maxOf(x0, x1), cy + line, pFill)
        for (n in 4..18) {
            val x = cx + sign * n * 0.5f * ppu
            val h = when {
                n % 2 == 1 -> 0.18f
                n == 10 -> 0.5f
                n < 10 -> 0.33f
                else -> bars[n / 2 - 6]
            } * ppu
            cv.drawRect(x - line, cy - h, x + line, cy + h, pFill)
            if (n == 10) for (v in listOf(-1f, 1f)) {
                val y = cy + v * h
                cv.drawRect(x - 0.178f * ppu, minOf(y, y - v * 2f * line), x + 0.178f * ppu, maxOf(y, y - v * 2f * line), pFill)
            }
            if (n >= 12 && n % 2 == 0) cv.drawText((12 - n / 2).toString(), x, cy - h - 0.33f * ppu, pNum)
        }
        cv.drawText("10", cx + sign * 10f * ppu, cy + 1.42f * ppu + numSz * 0.72f, pNum)
    }
    val top = cy + 1f * ppu; val bottom = cy + 14f * ppu + line
    cv.drawPath(ChartPath().apply {
        moveTo(cx, top); lineTo(cx + line, top + line); lineTo(cx + line, bottom)
        lineTo(cx - line, bottom); lineTo(cx - line, top + line); close()
    }, pFill)
    val dotR = (0.06f * ppu).coerceAtLeast(s * 0.75f)
    for (n in 3..28) {
        val y = cy + n * 0.5f * ppu
        if (n % 2 == 1) { cv.drawRect(cx - 0.127f * ppu, y - line, cx + 0.127f * ppu, y + line, pFill); continue }
        val row = n / 2
        val w = when (row) { 2 -> 0.625f; 3 -> 0.5f; 4 -> 0.42f; 5, 10 -> 0.5f; else -> 0.25f } * ppu
        cv.drawRect(cx - w, y - line, cx + w, y + line, pFill)
        if (row == 5 || row == 10) for (sign in listOf(-1f, 1f)) {
            val x = cx + sign * w
            cv.drawRect(minOf(x, x - sign * 2f * line), y - 0.125f * ppu, maxOf(x, x - sign * 2f * line), y + 0.125f * ppu, pFill)
        }
        val cols = griffinMilG2RowHalfWidth(row)
        for (col in 1..cols) { cv.drawCircle(cx + col * ppu, y, dotR, pFill); cv.drawCircle(cx - col * ppu, y, dotR, pFill) }
        if (row % 2 == 0) {
            val lx = (if (row <= 4) row.toFloat() else 6f) * ppu
            cv.drawText(row.toString(), cx + lx, y + numSz * 0.36f, pNum)
            cv.drawText(row.toString(), cx - lx, y + numSz * 0.36f, pNum)
        }
    }
    drawPaG2OuterBars(cv, cx, cy, r, ppu, s, reticle.postStart.toFloat(), 15f)
}

/** Half-width, in mils, of the Athlon APMR tree's row at [row] mils (rows 1–3: 1, 4–5: 2, 6–7: 3, 8–9: 4). */
internal fun apmrRowHalfWidth(row: Int): Int = if (row <= 3) 1 else (row / 2).coerceAtMost(4)

/**
 * Athlon APMR FFP IR MIL (Argos BTR GEN2; first focal plane). Measured from the vector
 * diagram of Athlon's reticle manual
 * (athlonoptics.com/storage/2021/05/Athlon-APMR-FFP-IR-MIL-Reticle-Manual-Argos-BTR-GEN2.pdf,
 * p.3), scaled by the 18 mil span of its crosshair; the lettered table then agrees (A2 0.4
 * post, B1–B3 hash lengths, C1 0.2 / C2 0.5 / C3 1 pitches, D1 0.05 and D2 0.1 dots).
 *
 * Layout: a crosshair 9 mil long each way with a hash every minorSpacing (0.5 mil) — 0.25 mil
 * long at the halves, 0.5 at whole mils; on the left, right and lower arms the last 2 mil are
 * in 0.2 mil ticks instead. 0.4 mil posts with pointed tips start at postStart (9.5 mil).
 * Below the windage stadia a dot tree: a row at every mil from 1 to 9, dots 0.2 mil apart
 * starting 0.4 mil out (0.1 mil at whole mils, 0.05 between), 1 mil wide either side on
 * rows 1–3, then 2, 3 and 4 mil ([apmrRowHalfWidth]). Even mils are numbered (rows 4, 6, 8 of the tree).
 */
private fun drawAthlonApmr(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.03f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (0.35f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    val heavy = (0.4f * ppu).coerceAtLeast(lineW * 2f)
    for ((ux, uy) in RETICLE_ARMS) {
        cv.drawLine(cx, cy, cx + ux * 9f * ppu, cy + uy * 9f * ppu, pLine)
        fun hash(d: Float, len: Float) {
            val h = (len * ppu / 2f).coerceAtLeast(lineW / 2f + s * 0.6f)
            val px = d * ppu
            cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, pLine)
        }
        val fineEnd = uy >= 0f                      // every arm but the upper one ends in 0.2 mil ticks
        for (n in 1..18) {
            val d = n * 0.5f
            if (fineEnd && d > 7f && n % 2 == 1) continue
            hash(d, if (n % 2 == 0) 0.5f else 0.25f)
        }
        if (fineEnd) for (k in 36..44) if (k % 5 != 0) hash(k * 0.2f, 0.3f)
        val tip = reticle.postStart.toFloat() * ppu
        if (tip < edge) drawPlexArm(cv, cx, cy, ux, uy, 0f, listOf(tip to 0f, tip + heavy to heavy / 2f, edge to heavy / 2f), edge, tip)
        var v = 2
        while (v <= 8) {
            val px = v * ppu
            if (uy == 0f) { pNum.textAlign = TextAlign.CENTER; cv.drawText(v.toString(), cx + ux * px, cy + 0.45f * ppu + numSz, pNum) }
            else if (uy < 0f) { pNum.textAlign = TextAlign.LEFT; cv.drawText(v.toString(), cx + 0.75f * ppu, cy - px + numSz * 0.35f, pNum) }
            v += 2
        }
    }
    val small = (0.025f * ppu).coerceAtLeast(s * 0.45f)
    val big   = (0.05f * ppu).coerceAtLeast(small * 1.7f)
    pNum.textAlign = TextAlign.RIGHT
    for (row in 1..9) {
        val y = cy + row * ppu
        val hw = apmrRowHalfWidth(row)
        for (k in 2..hw * 5) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * 0.2f * ppu, y, if (k % 5 == 0) big else small, pFill)
        if (row % 2 == 0 && row >= 4) cv.drawText(row.toString(), cx - (hw + 0.3f) * ppu, y + numSz * 0.35f, pNum)
    }
}

/**
 * Athlon APRS2 FFP MIL (Midas TAC 6-24x50 and 4-16x44) and APRS3 FFP MIL (Midas TAC HD
 * 5-25x56) — first focal plane, mils. Measured from the vector diagrams of Athlon's reticle
 * manuals (athlonoptics.com/storage/…/Athlon-APRS2-FFP-MIL-Reticle-Manual-Midas-TAC.pdf and
 * …-APRS3-…, p.3 of each), scaled by the 1 mil hash pitch; the lettered tables then agree
 * (A2 0.4 post, B1 0.1 / B2 0.18 / B3 0.4 / B4 0.15 hashes, C1 0.2 / C2 0.5 / C3 1 pitches,
 * D1 0.05 and D2 0.1 dots). The two share their stadia mark for mark; the APRS3 adds a tree.
 *
 * Stadia: floating centre dot, arms from 0.2 mil; 0.4 mil hashes at whole mils. The windage
 * arms are in 0.2 mil ticks out to 6 mil, then 0.15 mil half-mil ticks above the line to
 * 9 mil; the vertical arms are in 0.2 mil ticks over their first mil and otherwise carry
 * half-mil ticks on the right — up to 9 mil, and down to 7, where 0.2 mil ticks resume to
 * the end at 10. Square 0.4 mil posts start half a mil beyond each scale. Even mils are
 * numbered. APRS3 tree: a row at every mil from 1 to 10 — dots 0.2 mil apart starting
 * 0.4 mil out, 0.1 mil at whole mils and 0.05 between — reaching 1 mil either side on rows
 * 1–3, then 2, 3 and 4 ([apmrRowHalfWidth]: the Argos APMR's tree with a tenth row).
 */
private fun drawAthlonAprs(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int,
    rows: (Int) -> Int = { 0 }, postThick: Float = 0.4f, everyRow: Boolean = false
) {
    val tree = rows(1) > 0
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.03f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (0.26f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    fun len(units: Float) = (units * ppu).coerceAtLeast(lineW / 2f + s * 0.7f)
    cv.drawCircle(cx, cy, (0.025f * ppu).coerceAtLeast(lineW * 0.8f), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val down = uy > 0f
        val end = if (down) 10f else 9f
        cv.drawLine(cx + ux * 0.2f * ppu, cy + uy * 0.2f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        fun fine(d: Float) = if (windage) d < 6.01f else d < 1.01f || (down && d > 6.99f)
        // [a] towards the top / left, [b] towards the bottom / right.
        fun mark(d: Float, a: Float, b: Float) {
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            val fa = if (a > 0f) len(a) else 0f; val fb = if (b > 0f) len(b) else 0f
            if (windage) cv.drawLine(x, y - fa, x, y + fb, pLine) else cv.drawLine(x - fa, y, x + fb, y, pLine)
        }
        var i = 1                                           // fifths of a mil
        while (i * 0.2f <= end + 0.001f) {
            val d = i * 0.2f
            if (i % 5 == 0) mark(d, 0.2f, 0.2f)
            else if (fine(d)) { if (i == 1) mark(d, 0.05f, 0.05f) else mark(d, 0.09f, 0.09f) }
            i++
        }
        var n = 1                                           // half mils outside the fine sections
        while (n + 0.5f < end) {
            val d = n + 0.5f
            if (!fine(d)) { if (windage) mark(d, 0.15f, 0f) else mark(d, 0f, 0.15f) }
            n++
        }
        val post = (end + 0.5f) * ppu
        val ph = (postThick / 2f * ppu).coerceAtLeast(lineW * 1.5f)
        if (post < edge) {
            if (windage) cv.drawRect(minOf(cx + ux * post, cx + ux * edge), cy - ph, maxOf(cx + ux * post, cx + ux * edge), cy + ph, pFill)
            else cv.drawRect(cx - ph, minOf(cy + uy * post, cy + uy * edge), cx + ph, maxOf(cy + uy * post, cy + uy * edge), pFill)
        }
        for (v in listOf(2, 4, 6, 8)) {
            if (windage) { pNum.textAlign = TextAlign.CENTER; cv.drawText(v.toString(), cx + ux * v * ppu, cy - 0.45f * ppu, pNum) }
            else if (!(down && tree)) { pNum.textAlign = TextAlign.LEFT; cv.drawText(v.toString(), cx + 0.35f * ppu, cy + uy * v * ppu + numSz * 0.36f, pNum) }
        }
    }
    if (!tree) return
    val small = (0.025f * ppu).coerceAtLeast(s * 0.45f)
    val big = (0.05f * ppu).coerceAtLeast(small * 1.7f)
    pNum.textAlign = TextAlign.RIGHT
    for (row in 1..10) {
        val y = cy + row * ppu
        val hw = rows(row)
        for (k in 2..hw * 5) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * 0.2f * ppu, y, if (k % 5 == 0) big else small, pFill)
        if (if (everyRow) row >= 2 else row % 2 == 0 && row <= 8)
            cv.drawText(row.toString(), cx - (hw + (if (everyRow) 0.4f else 0.22f)) * ppu, y + numSz * 0.36f, pNum)
    }
}

/** Half-width, in mils, of row [row] of the tree the Athlon APRS1 and APRS6 share (1; 2, 2, 2; 3, 3, 3; 4, 4, 4). */
internal fun aprs6RowHalfWidth(row: Int): Int = if (row in 1..10) (row + 4) / 3 else 0

/** Half-width, in mils, of row [row] of the Athlon APRS11 / APRS13 / APRS15 tree (1; 2, 2; 3, 3; 4, 4; 5, 5; 6). */
internal fun aprs11RowHalfWidth(row: Int): Int = if (row in 1..10) row / 2 + 1 else 0

/** What tells Athlon's 0.2 mil "ladder" reticles apart, in mils — see [drawAthlonMilLadder]. */
private class AthlonLadder(
    val side: Float, val up: Float, val down: Float,    // length of the graduated arms
    val postThick: Float, val topPost: Boolean,
    val postGap: Float = 0.5f,                          // from the end of a scale to its post
    val sideGap: Float = 0.22f,                         // where the windage arms begin; the vertical ones begin 0.22 out
    val tenthsFrom: Float = 0f,                         // windage and upper arms: 0.1 mil ticks from here on (0 = never)
    val startCap: Boolean = false,                      // a small cap where each arm begins
    val numberStep: Int = 2,                            // windage and upper arms numbered every this many mils …
    val numbersBelow: Boolean = false,                  // … above the windage line, or below it
    val rows: (Int) -> Int = { 0 },                     // dots either side of the tree's row n, in mils
    val rowNumbersBoth: Boolean = true                  // even rows numbered at both ends, or on the left only
)

private val ATHLON_APRS6 = AthlonLadder(side = 8f, up = 8f, down = 10f, postThick = 0.3f, topPost = false,
    numberStep = 4, numbersBelow = true, rows = ::aprs6RowHalfWidth, rowNumbersBoth = false)
private val ATHLON_APRS11 = AthlonLadder(side = 10f, up = 8f, down = 10f, postThick = 0.16f, topPost = true,
    postGap = 0.42f, sideGap = 0.42f, rows = ::aprs11RowHalfWidth)
private val ATHLON_APRS13 = AthlonLadder(side = 10f, up = 8f, down = 10f, postThick = 0.16f, topPost = false,
    tenthsFrom = 6f, startCap = true, rows = ::aprs11RowHalfWidth)
private val ATHLON_APRS14 = AthlonLadder(side = 10f, up = 8f, down = 10f, postThick = 0.16f, topPost = false,
    tenthsFrom = 6f, startCap = true)

/**
 * Athlon's first-focal-plane mil reticles with a tick every 0.2 mil on every arm: APRS6
 * (Helos BTR GEN2, Ares ETR UHD, Cronus BTR GEN2, Midas TAC HD), APRS11 (Argos BTR GEN3),
 * APRS13 (Ares BTR GEN3) / APRS15 (Midas TAC GEN2) and APRS14 (Midas TAC GEN2). Each was
 * measured from the vector diagram on p.3 of its own reticle manual, scaled by the 0.2 mil
 * tick pitch; the lettered tables then agree (B1 0.18 / B2 0.35 / B3 0.55 hashes, C1 0.2
 * pitch, D1 0.05 and D2 0.1 dots). They share this much: a floating centre dot; ticks 0.16
 * mil long every 0.2 mil from 0.4, 0.32 at odd mils and 0.55 at even ones; and, where there
 * is a tree, a row at every mil below centre of dots 0.2 mil apart starting 0.4 mil out
 * (0.1 mil at whole mils, 0.05 between). What differs is in [AthlonLadder]:
 * - APRS6: windage and upper arms 8 mil, lower arm 10; 0.3 mil posts half a mil beyond the
 *   windage and lower scales (0.4 / 0.6 on some scopes), none above; 4 and 8 numbered, below
 *   the windage line; tree rows 1 / 2, 2, 2 / 3, 3, 3 / 4, 4, 4 mil wide either side, even
 *   rows numbered on the left. The four manuals show the same marks.
 * - APRS11: windage arms from 0.42 to 10 mil, upper arm 8, lower 10; 0.16 mil posts on all
 *   four arms 0.42 mil beyond the scales; even mils numbered above the line; tree rows
 *   1 / 2, 2 / 3, 3 / 4, 4 / 5, 5 / 6 mil, even rows numbered at both ends.
 * - APRS13 and APRS15: as the APRS11, but each arm begins 0.22 mil out with a small cap, the
 *   windage and upper arms are in 0.1 mil ticks from 6 mil out, the posts start half a mil
 *   beyond and there is none above. The two manuals' diagrams agree mark for mark.
 * - APRS14: the APRS13's stadia with no tree; the lower arm is numbered instead.
 * Breaks in the manuals' stadia where a dimension arrow crosses them are not part of the
 * reticle and are not drawn.
 */
private fun drawAthlonMilLadder(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, spec: AthlonLadder
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.03f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (0.26f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    val tree = spec.rows(1) > 0
    fun len(units: Float) = (units * ppu).coerceAtLeast(lineW / 2f + s * 0.7f)
    cv.drawCircle(cx, cy, (0.025f * ppu).coerceAtLeast(lineW * 0.8f), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val down = uy > 0f
        val end = if (windage) spec.side else if (down) spec.down else spec.up
        val start = if (windage) spec.sideGap else 0.22f
        cv.drawLine(cx + ux * start * ppu, cy + uy * start * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        fun mark(d: Float, half: Float) {
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu; val h = len(half)
            cv.drawLine(x - uy * h, y + ux * h, x + uy * h, y - ux * h, pLine)
        }
        if (spec.startCap) mark(start, 0.04f)
        val tenths = spec.tenthsFrom > 0f && !down
        var n = 4                                           // tenths of a mil
        while (n * 0.1f <= end + 0.001f) {
            val d = n * 0.1f
            when {
                n % 20 == 0 -> mark(d, 0.275f)
                n % 10 == 0 -> mark(d, 0.16f)
                n % 2 == 0 || (tenths && d > spec.tenthsFrom) -> mark(d, 0.08f)
            }
            n++
        }
        if (windage || down || spec.topPost) {
            val post = (end + spec.postGap) * ppu
            val ph = (spec.postThick / 2f * ppu).coerceAtLeast(lineW * 1.5f)
            if (post < edge) {
                if (windage) cv.drawRect(minOf(cx + ux * post, cx + ux * edge), cy - ph, maxOf(cx + ux * post, cx + ux * edge), cy + ph, pFill)
                else cv.drawRect(cx - ph, minOf(cy + uy * post, cy + uy * edge), cx + ph, maxOf(cy + uy * post, cy + uy * edge), pFill)
            }
        }
        var v = spec.numberStep
        while (v <= end + 0.001f) {
            if (windage) {
                pNum.textAlign = TextAlign.CENTER
                cv.drawText(v.toString(), cx + ux * v * ppu, if (spec.numbersBelow) cy + 0.5f * ppu + numSz * 0.75f else cy - 0.45f * ppu, pNum)
            } else if (!(down && tree)) {
                pNum.textAlign = TextAlign.LEFT
                cv.drawText(v.toString(), cx + 0.42f * ppu, cy + uy * v * ppu + numSz * 0.36f, pNum)
            }
            v += spec.numberStep
        }
    }
    if (!tree) return
    val small = (0.025f * ppu).coerceAtLeast(s * 0.45f)
    val big = (0.05f * ppu).coerceAtLeast(small * 1.7f)
    var row = 1
    while (spec.rows(row) > 0) {
        val y = cy + row * ppu
        val hw = spec.rows(row)
        for (k in 2..hw * 5) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * 0.2f * ppu, y, if (k % 5 == 0) big else small, pFill)
        if (row % 2 == 0) {
            pNum.textAlign = TextAlign.RIGHT
            cv.drawText(row.toString(), cx - (hw + 0.22f) * ppu, y + numSz * 0.36f, pNum)
            if (spec.rowNumbersBoth) {
                pNum.textAlign = TextAlign.LEFT
                cv.drawText(row.toString(), cx + (hw + 0.22f) * ppu, y + numSz * 0.36f, pNum)
            }
        }
        row++
    }
}

/**
 * Athlon APRS10 FFP IR MIL (Talos BTR GEN2; first focal plane). Measured from the vector
 * diagram of Athlon's reticle manual (p.3), scaled by its half-mil tick pitch; the lettered
 * table then agrees (A2 0.4 post, B2 0.25 / B3 0.4 hashes, C1 0.2 / C2 0.5 / C3 1 pitches,
 * D1 0.1 and D2 0.05 dots).
 *
 * Layout: a centre dot with the arms starting a quarter mil out; windage and lower arms
 * 9 mil long with a 0.4 mil hash at every mil, a 0.25 mil tick at the half mils out to 6.5,
 * and 0.2 mil ticks from 7 to 9; 0.4 mil posts from 9.5 on those three arms. The upper arm
 * stops at 4 mil and has no post. Dot tree below centre: a row at every mil from 1 to 9,
 * dots 0.2 mil apart from 0.4 — 1 mil either side on rows 1–3, 2 mil from row 4. Even mils
 * are numbered: under the windage line, at 2 on the upper arm, and left of tree rows 4–8.
 */
private fun drawAthlonAprs10(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.03f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (0.26f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    fun len(units: Float) = (units * ppu).coerceAtLeast(lineW / 2f + s * 0.7f)
    cv.drawCircle(cx, cy, (0.045f * ppu).coerceAtLeast(lineW), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val up = uy < 0f
        val end = if (up) 4f else 9f
        cv.drawLine(cx + ux * 0.26f * ppu, cy + uy * 0.26f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        fun mark(d: Float, half: Float) {
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu; val h = len(half)
            cv.drawLine(x - uy * h, y + ux * h, x + uy * h, y - ux * h, pLine)
        }
        var n = 1                                           // half mils
        while (n * 0.5f <= end + 0.001f) {
            if (n % 2 == 0) mark(n * 0.5f, 0.2f) else if (n < 14) mark(n * 0.5f, 0.12f)
            n++
        }
        if (!up) for (i in 36..44) if (i % 5 != 0) mark(i * 0.2f, 0.12f)
        if (!up) {
            val post = 9.5f * ppu
            val ph = (0.2f * ppu).coerceAtLeast(lineW * 1.5f)
            if (post < edge) {
                if (windage) cv.drawRect(minOf(cx + ux * post, cx + ux * edge), cy - ph, maxOf(cx + ux * post, cx + ux * edge), cy + ph, pFill)
                else cv.drawRect(cx - ph, minOf(cy + uy * post, cy + uy * edge), cx + ph, maxOf(cy + uy * post, cy + uy * edge), pFill)
            }
        }
        if (windage) for (v in listOf(2, 4, 6, 8)) {
            pNum.textAlign = TextAlign.CENTER
            cv.drawText(v.toString(), cx + ux * v * ppu, cy + 0.4f * ppu + numSz * 0.75f, pNum)
        } else if (up) {
            pNum.textAlign = TextAlign.LEFT
            cv.drawText("2", cx + 0.35f * ppu, cy - 2f * ppu + numSz * 0.36f, pNum)
        }
    }
    val small = (0.025f * ppu).coerceAtLeast(s * 0.45f)
    val big = (0.05f * ppu).coerceAtLeast(small * 1.7f)
    pNum.textAlign = TextAlign.RIGHT
    for (row in 1..9) {
        val y = cy + row * ppu
        val hw = if (row <= 3) 1 else 2
        for (k in 2..hw * 5) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * 0.2f * ppu, y, if (k % 5 == 0) big else small, pFill)
        if (row % 2 == 0 && row >= 4) cv.drawText(row.toString(), cx - (hw + 0.42f) * ppu, y + numSz * 0.36f, pNum)
    }
}

/** Half-width, in MOA, of the Athlon APLR2 tree's row at [moa] below centre (5: 5; 10, 15: 10; 20, 25: 15; 30, 35: 20; 40: 25). */
internal fun aplr2RowHalfWidth(moa: Int): Int = ((moa / 10) + 1).coerceAtMost(5) * 5

/**
 * Athlon APLR2 FFP IR MOA (Argos BTR GEN2, Ares ETR UHD; first focal plane). Measured from
 * the vector diagram of Athlon's reticle manual
 * (athlonoptics.com/storage/2021/05/Athlon-APLR2-FFP-IR-MOA-Reticle-Manual-Argos-BTR-GEN2.pdf,
 * p.3), scaled by its 1 MOA hash pitch; the lettered table then agrees (A2 2 post, B1–B4
 * 1 / 0.5 / 1.5 / 2 hash lengths, C1 1 / C2 5 pitches, C3 2 gap to the posts, D1 0.2 and
 * D2 0.3 dots).
 *
 * Layout: a floating 2 MOA centre cross; every arm runs from 2 to 40 MOA with a tick every
 * minorSpacing (1 MOA) — 0.5 MOA long on one side of the line only (above the windage arms,
 * right of the vertical ones), a 1.5 MOA hash at every majorSpacing (5) and 2 MOA at every
 * 10, a 1 MOA hash where the arm begins — and 2 MOA posts from postStart (42). The Ares
 * ETR's manual shows the same diagram. Below the windage
 * stadia a dot tree with a row every 5 MOA down to 40: dots 1 MOA apart starting 2 MOA out
 * (0.3 MOA at the 5s, 0.2 between), 5 MOA wide either side on the first row and 5 MOA wider
 * every second row ([aplr2RowHalfWidth]). The 10s are numbered, and the tree's rows.
 */
private fun drawAthlonAplr2(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.14f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val pitch = reticle.minorSpacing.toFloat()
    val five = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(2)
    val numSz = (1.6f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    val heavy = (2f * ppu).coerceAtLeast(lineW * 2f)
    cv.drawLine(cx - ppu, cy, cx + ppu, cy, pLine)
    cv.drawLine(cx, cy - ppu, cx, cy + ppu, pLine)
    for ((ux, uy) in RETICLE_ARMS) {
        cv.drawLine(cx + ux * 2f * ppu, cy + uy * 2f * ppu, cx + ux * 40f * ppu, cy + uy * 40f * ppu, pLine)
        for (n in 2..40) {
            val px = n * pitch * ppu
            if (n % five == 0 || n == 2) {
                val len = if (n % (2 * five) == 0) 2f else if (n % five == 0) 1.5f else 1f
                val h = (len * ppu / 2f).coerceAtLeast(lineW / 2f + s * 0.6f)
                cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, pLine)
            } else {
                // plain ticks stand on one side only: above the windage arms, right of the vertical ones
                val h = (0.5f * ppu).coerceAtLeast(lineW / 2f + s * 0.9f)
                if (uy == 0f) cv.drawLine(cx + ux * px, cy, cx + ux * px, cy - h, pLine)
                else cv.drawLine(cx, cy + uy * px, cx + h, cy + uy * px, pLine)
            }
            if (n % (2 * five) == 0) {
                if (uy == 0f) { pNum.textAlign = TextAlign.CENTER; cv.drawText(n.toString(), cx + ux * px, cy - 1.6f * ppu - s * 1.5f, pNum) }
                else if (uy < 0f) { pNum.textAlign = TextAlign.LEFT; cv.drawText(n.toString(), cx + 1.6f * ppu, cy - px + numSz * 0.35f, pNum) }
            }
        }
        val tip = reticle.postStart.toFloat() * ppu
        if (tip < edge) drawPlexArm(cv, cx, cy, ux, uy, 0f, listOf(tip to 0f, tip + heavy * 0.6f to heavy / 2f, edge to heavy / 2f), edge, tip)
    }
    val small = (0.1f * ppu).coerceAtLeast(s * 0.45f)
    val big   = (0.15f * ppu).coerceAtLeast(small * 1.6f)
    pNum.textAlign = TextAlign.LEFT
    var row = five
    while (row <= 40) {
        val y = cy + row * ppu
        val hw = aplr2RowHalfWidth(row)
        for (k in 2..hw) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * ppu, y, if (k % five == 0) big else small, pFill)
        if (row >= 10) cv.drawText(row.toString(), cx + (hw + (if (row % 10 == 0) 1.2f else 3.3f)) * ppu, y + numSz * 0.35f, pNum)
        row += five
    }
}

/**
 * Athlon APLR2 FFP IR MIL (Talos BTR 4-14x44; first focal plane) — a mil reticle of its own,
 * not the MOA APLR2 in other units. Measured from the vector diagram of Athlon's reticle
 * manual (p.3), scaled by the 0.2 mil tick pitch; the lettered table then agrees (A2 0.5
 * post, B1 0.4 cross and whole-mil hash, B2 0.2 tick, C1 0.2 pitch, D1 0.05 and D2 0.1 dots).
 *
 * Layout: a floating 0.4 mil centre cross; arms from 0.6 mil — 9 mil long sideways and
 * downwards, 8 upwards — with a 0.4 mil hash at every mil and 0.2 mil ticks between them in
 * pairs on alternate sides of the line: the two before each whole mil below the windage line
 * (right of the vertical arms), the two after it above (left). 0.5 mil posts half a mil beyond
 * each scale, on all four arms. Dot tree: rows at 2 to 9 mil below centre (none at 1), dots
 * 0.2 mil apart starting 0.4 mil out, half as many mils either side as the row's number,
 * every row numbered on the left. Even mils are numbered on the arms.
 */
private fun drawAthlonAplr2Mil(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.025f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (0.26f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    val tick = (0.2f * ppu).coerceAtLeast(lineW / 2f + s * 0.9f)
    cv.drawLine(cx - 0.2f * ppu, cy, cx + 0.2f * ppu, cy, pLine)
    cv.drawLine(cx, cy - 0.2f * ppu, cx, cy + 0.2f * ppu, pLine)
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val end = if (uy < 0f) 8 else 9
        cv.drawLine(cx + ux * 0.62f * ppu, cy + uy * 0.62f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        for (n in 3..end * 5) {                             // fifths of a mil
            val x = cx + ux * n * 0.2f * ppu; val y = cy + uy * n * 0.2f * ppu
            when (n % 5) {
                0 -> cv.drawLine(x - uy * tick, y + ux * tick, x + uy * tick, y - ux * tick, pLine)
                1, 2 -> if (windage) cv.drawLine(x, y, x, y - tick, pLine) else cv.drawLine(x, y, x - tick, y, pLine)
                else -> if (windage) cv.drawLine(x, y, x, y + tick, pLine) else cv.drawLine(x, y, x + tick, y, pLine)
            }
        }
        val post = (end + 0.5f) * ppu
        val ph = (0.25f * ppu).coerceAtLeast(lineW * 1.5f)
        if (post < edge) {
            if (windage) cv.drawRect(minOf(cx + ux * post, cx + ux * edge), cy - ph, maxOf(cx + ux * post, cx + ux * edge), cy + ph, pFill)
            else cv.drawRect(cx - ph, minOf(cy + uy * post, cy + uy * edge), cx + ph, maxOf(cy + uy * post, cy + uy * edge), pFill)
        }
        for (v in listOf(2, 4, 6, 8)) {
            if (windage) { pNum.textAlign = TextAlign.CENTER; cv.drawText(v.toString(), cx + ux * v * ppu, cy + 0.45f * ppu + numSz * 0.75f, pNum) }
            else if (uy < 0f) { pNum.textAlign = TextAlign.LEFT; cv.drawText(v.toString(), cx + 0.5f * ppu, cy - v * ppu + numSz * 0.36f, pNum) }
        }
    }
    val small = (0.022f * ppu).coerceAtLeast(s * 0.45f)
    val big = (0.05f * ppu).coerceAtLeast(small * 1.7f)
    pNum.textAlign = TextAlign.RIGHT
    for (row in 2..9) {
        val y = cy + row * ppu
        val hw = row / 2
        for (k in 2..hw * 5) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * 0.2f * ppu, y, if (k % 5 == 0) big else small, pFill)
        cv.drawText(row.toString(), cx - (hw + (if (row % 2 == 0) 0.28f else 0.75f)) * ppu, y + numSz * 0.36f, pNum)
    }
}

/** Half-width, in MOA, of the Athlon APLR11 tree's row at [moa] below centre: 5 MOA, and 5 more at every 10 (to 30 at 50). */
internal fun aplr11RowHalfWidth(moa: Int): Int = if (moa in 5..50) (moa / 10 + 1) * 5 else 0

/**
 * Athlon APLR4 FFP MOA (Ares BTR GEN2, Midas TAC) and, with [eleven], APLR11 FFP IR MOA
 * (Argos BTR GEN3) — first focal plane. Measured from the vector diagrams of Athlon's reticle
 * manuals (p.3 of each), scaled by the 10 MOA hashes; the lettered tables then agree (B1 0.6
 * cap, B2 0.5 tick, B3 1.5 and B4 2 hashes, C2 5 pitch, C3 2 gap to the posts, D1 0.2 and
 * D2 0.3 dots; A2 2 MOA posts on the APLR4, 1 on the APLR11).
 *
 * APLR4: a centre dot; every arm runs from 1 MOA (a 0.6 MOA cap) to 40 with a 0.5 MOA tick
 * at every MOA on one side of the line only — above the windage arms, right of the vertical
 * ones — a 1.5 MOA hash at the 5s and 2 MOA at the 10s; 2 MOA posts with pointed tips from
 * postStart (42) on all four arms; and the APLR2's dot tree ([aplr2RowHalfWidth]), rows
 * numbered on the right. It is the APLR2 with a dot for the floating cross and one-sided
 * ticks. The Midas TAC's manual shows the same marks.
 *
 * APLR11: the same centre and ticks, plus a half-MOA tick on the other side of the line from
 * 25 MOA out on the windage and upper arms; the lower arm and tree run to 50 MOA, the tree
 * gaining 5 MOA either side at every 10 ([aplr11RowHalfWidth]) with the 10s numbered at both
 * ends; square 1 MOA posts, 2 MOA beyond each scale. That manual's diagram places its fine
 * ticks unevenly (up to 0.15 MOA off the pitch); they are drawn on the pitch.
 */
private fun drawAthlonAplr4(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset, eleven: Boolean
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.13f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (1.6f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    val heavy = ((if (eleven) 1f else 2f) * ppu).coerceAtLeast(lineW * 2f)
    val gap = (reticle.postStart - 40.0).toFloat()
    fun len(units: Float) = (units * ppu).coerceAtLeast(lineW / 2f + s * 0.6f)
    cv.drawCircle(cx, cy, (0.1f * ppu).coerceAtLeast(lineW * 0.6f), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val down = uy > 0f
        val end = if (eleven && down) 50 else 40
        cv.drawLine(cx + ux * ppu, cy + uy * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        // [a] towards the top / left, [b] towards the bottom / right.
        fun mark(d: Float, a: Float, b: Float) {
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            val fa = if (a > 0f) len(a) else 0f; val fb = if (b > 0f) len(b) else 0f
            if (windage) cv.drawLine(x, y - fa, x, y + fb, pLine) else cv.drawLine(x - fa, y, x + fb, y, pLine)
        }
        for (n in 1..end) {
            val d = n.toFloat()
            when {
                n == 1 -> mark(d, 0.3f, 0.3f)
                n % 10 == 0 -> mark(d, 1f, 1f)
                n % 5 == 0 -> mark(d, 0.75f, 0.75f)
                windage -> mark(d, 0.5f, 0f)
                else -> mark(d, 0f, 0.5f)
            }
            if (eleven && !down && n in 25..39) { if (windage) mark(d + 0.5f, 0f, 0.5f) else mark(d + 0.5f, 0.5f, 0f) }
            if (n % 10 == 0) {
                if (windage) { pNum.textAlign = TextAlign.CENTER; cv.drawText(n.toString(), cx + ux * n * ppu, cy - 1.6f * ppu - s * 1.5f, pNum) }
                else if (!down) { pNum.textAlign = TextAlign.LEFT; cv.drawText(n.toString(), cx + 1.6f * ppu, cy - n * ppu + numSz * 0.35f, pNum) }
            }
        }
        val tip = (end + gap) * ppu
        if (tip < edge) {
            val profile = if (eleven) listOf(tip to heavy / 2f, edge to heavy / 2f)
                          else listOf(tip to 0f, tip + heavy * 0.6f to heavy / 2f, edge to heavy / 2f)
            drawPlexArm(cv, cx, cy, ux, uy, 0f, profile, edge, tip)
        }
    }
    val small = (0.1f * ppu).coerceAtLeast(s * 0.45f)
    val big   = (0.15f * ppu).coerceAtLeast(small * 1.6f)
    var row = 5
    while (row <= (if (eleven) 50 else 40)) {
        val y = cy + row * ppu
        val hw = if (eleven) aplr11RowHalfWidth(row) else aplr2RowHalfWidth(row)
        for (k in 2..hw) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * ppu, y, if (k % 5 == 0) big else small, pFill)
        if (eleven) {
            if (row % 10 == 0) {
                pNum.textAlign = TextAlign.LEFT;  cv.drawText(row.toString(), cx + (hw + 1.2f) * ppu, y + numSz * 0.35f, pNum)
                pNum.textAlign = TextAlign.RIGHT; cv.drawText(row.toString(), cx - (hw + 1.2f) * ppu, y + numSz * 0.35f, pNum)
            }
        } else if (row >= 10) {
            pNum.textAlign = TextAlign.LEFT
            cv.drawText(row.toString(), cx + (hw + (if (row % 10 == 0) 1.2f else 3.3f)) * ppu, y + numSz * 0.35f, pNum)
        }
        row += 5
    }
}

/** Half-width, in MOA, of the Athlon APLR6 tree's row at [moa] below centre (5: 5; 10, 15: 10; 20–35: 15; 40–50: 20). */
internal fun aplr6RowHalfWidth(moa: Int): Int = when {
    moa < 5 || moa > 50 -> 0
    moa < 10 -> 5
    moa < 20 -> 10
    moa < 40 -> 15
    else -> 20
}

/**
 * Athlon APLR6 FFP IR MOA (Helos BTR GEN2; first focal plane). Measured from the vector
 * diagram of Athlon's reticle manual (p.3), scaled by its 1 MOA hash pitch; the lettered
 * table then agrees (A2 1.5 / A3 2 post, B1–B4 0.7 / 0.9 / 1.1 / 1.3 the four hashes that
 * step up towards each 5, B5 2 and B6 3 the hashes at the 5s and 10s, C1 1 / C2 5 pitches,
 * D1 0.2 and D2 0.3 dots).
 *
 * Layout: a floating 2 MOA centre cross; arms from 2 MOA — 30 MOA long sideways and upwards,
 * 50 downwards — with a hash at every MOA whose length steps up 0.7 / 0.9 / 1.1 / 1.3 MOA
 * towards the next 5; the 5s are 2 MOA long and, except on the lower arm, the 10s 3 MOA.
 * Posts taper from 1.5 MOA at postStart (35) on the sides and from 55 below, widening
 * outwards; none above. Dot tree: a row every 5 MOA down to 50, dots 1 MOA apart starting
 * 2 MOA out, [aplr6RowHalfWidth] MOA either side; rows are numbered alternately — the 10s
 * on the left, the 5s between them on the right. Only 20 is numbered on the arms.
 */
private fun drawAthlonAplr6(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val lineW = (0.12f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val numSz = (1.6f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    cv.drawLine(cx - ppu, cy, cx + ppu, cy, pLine)
    cv.drawLine(cx, cy - ppu, cx, cy + ppu, pLine)
    for ((ux, uy) in RETICLE_ARMS) {
        val windage = uy == 0f
        val down = uy > 0f
        val end = if (down) 50 else 30
        cv.drawLine(cx + ux * 2f * ppu, cy + uy * 2f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        for (n in 2..end) {
            val half = when {
                n % 10 == 0 && !down -> 1.5f
                n % 5 == 0 -> 1f
                else -> 0.25f + 0.1f * (n % 5)
            }
            val h = (half * ppu).coerceAtLeast(lineW / 2f + s * 0.6f)
            val px = n * ppu
            cv.drawLine(cx + ux * px - uy * h, cy + uy * px + ux * h, cx + ux * px + uy * h, cy + uy * px - ux * h, pLine)
        }
        if (windage) { pNum.textAlign = TextAlign.CENTER; cv.drawText("20", cx + ux * 20f * ppu, cy + 2.2f * ppu + numSz * 0.75f, pNum) }
        else if (!down) { pNum.textAlign = TextAlign.LEFT; cv.drawText("20", cx + 2.2f * ppu, cy - 20f * ppu + numSz * 0.35f, pNum) }
        // posts: 1.5 MOA thick at the tip, 2 MOA some 21 MOA further out
        val tip = (if (windage) reticle.postStart.toFloat() else 55f) * ppu
        if (uy >= 0f && tip < edge) {
            val h0 = (0.75f * ppu).coerceAtLeast(lineW)
            val far = tip + 21f * ppu
            val h1 = h0 * (1f + (minOf(edge, far) - tip) / (far - tip) / 3f)
            drawPlexArm(cv, cx, cy, ux, uy, 0f, listOf(tip to h0, minOf(edge, far) to h1, edge to h1), edge, tip)
        }
    }
    val small = (0.1f * ppu).coerceAtLeast(s * 0.45f)
    val big   = (0.15f * ppu).coerceAtLeast(small * 1.6f)
    var row = 5
    while (row <= 50) {
        val y = cy + row * ppu
        val hw = aplr6RowHalfWidth(row)
        for (k in 2..hw) for (sign in listOf(1f, -1f))
            cv.drawCircle(cx + sign * k * ppu, y, if (k % 5 == 0) big else small, pFill)
        if (row % 10 == 0) { pNum.textAlign = TextAlign.RIGHT; cv.drawText(row.toString(), cx - (hw + 0.9f) * ppu, y + numSz * 0.35f, pNum) }
        else if (row > 5) { pNum.textAlign = TextAlign.LEFT; cv.drawText(row.toString(), cx + (hw + 0.9f) * ppu, y + numSz * 0.35f, pNum) }
        row += 5
    }
}

/**
 * Athlon BDC 600 IR (Talos 3-12x40, 4-16x40 and 6-24x50; SFP — the manual states where each
 * is valid: 12x, 16x and, for the 6-24x50, 18x). Reticle manual
 * athlonoptics.com/storage/2021/05/Athlon-BDC-600-IR-Reticle-Manual-Talos.pdf, "SUBTENSIONS
 * IN MOA": A1 0.3 line (minorSpacing), A2 0.8 post (majorSpacing), B1–B3 0.8 / 1 / 1.2 the
 * heights of the three windage hashes, C8 2 their spacing (windageMarks), C1–C4 1.5 / 3.5 /
 * 6.25 / 9.5 the drop dots and C5 13.6 the lower end of the stadia (holdoverMarks), C6 4 the
 * upper stub, C7 1 the gap above it, D1 1 the dot diameter. Measured from the manual's vector
 * diagram, scaled by the 2 MOA hash spacing (the lettered values then agree): the windage
 * stadia ends 8 MOA out, the side posts' pointed tips are at 9.13 MOA (postStart), the top
 * post's at 5.2 and the bottom post's at 14.7.
 */
private fun drawAthlonBdc600(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val edge  = r + s * 4f
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = thin }
    val marks = reticle.holdoverMarks.map { it.toFloat() * ppu }
    val lineEnd = marks.lastOrNull() ?: (13.6f * ppu)
    fun post(ux: Float, uy: Float, tipU: Float) {
        val tip = tipU * ppu
        drawPlexArm(cv, cx, cy, ux, uy, 0f, listOf(tip to 0f, tip + heavy * 0.75f to heavy / 2f, edge to heavy / 2f), edge, tip)
    }
    cv.drawLine(cx - 8f * ppu, cy, cx + 8f * ppu, cy, pLine)
    cv.drawLine(cx, cy - 4f * ppu, cx, cy + lineEnd, pLine)
    val side = reticle.postStart.toFloat()
    post(1f, 0f, side); post(-1f, 0f, side); post(0f, -1f, 5.2f); post(0f, 1f, 14.7f)
    val heights = listOf(0.8f, 1.0f, 1.2f)
    reticle.windageMarks.forEachIndexed { i, x ->
        val h = ((heights.getOrNull(i) ?: 1f) * ppu / 2f).coerceAtLeast(thin / 2f + s * 0.8f)
        for (sign in listOf(1f, -1f)) cv.drawLine(cx + sign * x.toFloat() * ppu, cy - h, cx + sign * x.toFloat() * ppu, cy + h, pLine)
    }
    val dotR = (0.5f * ppu).coerceAtLeast(thin * 1.2f)
    for (d in marks.dropLast(1)) cv.drawCircle(cx, cy + d, dotR, pFill)
}

/**
 * Bushnell Deploy MOA (Engage riflescopes; SFP, true at the magnification Bushnell's manual
 * lists for each model). Bushnell's Engage manual (cdn.shopify.com/…/EngageRiflescopes_CappedAdjDW_1LIM_web.pdf,
 * pp.9-11) gives the dimensions on a drawing and in words: 0.18 MOA crosshair, a mark every
 * minorSpacing (1 MOA) and a wider one every majorSpacing (5 MOA) — 1.5 and 3 MOA tall on the
 * windage wire, 2 and 4 MOA wide on the elevation wire ("for wind hold reference"). The
 * drawing is to scale at 5 MOA per large mark: the windage scale runs to postStart (20 MOA)
 * either side, the elevation scale 5 MOA up and to holdoverMarks[0] (30 MOA) down; the wires
 * run on to the edge of the field and there are no posts.
 */
private fun drawBushnellDeployMoa(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pitch = reticle.minorSpacing.toFloat()
    val five = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(2)
    val wind = HashArm(hashes = hashRun(pitch, reticle.postStart.toFloat()) { n -> if (n % five == 0) 3f else 1.5f })
    fun elev(last: Float) = HashArm(hashes = hashRun(pitch, last) { n -> if (n % five == 0) 4f else 2f })
    drawHashCrosshair(cv, cx, cy, r, ppu, s, line = 0.18f, postThick = 0f, gap = 0f, dot = 0f,
        right = wind, left = wind, down = elev((reticle.holdoverMarks.firstOrNull() ?: 30.0).toFloat()),
        up = elev(reticle.majorSpacing.toFloat()))
}

/**
 * SCR — Special Competition Reticle, mils, first focal plane (Steiner T5Xi / M5Xi 5-25x56 and
 * 3-15x50, P4Xi 4-16x56; Burris XTR II / XTR III print the same lettered table for their SCR
 * MIL). Measured from the vector artwork of Steiner's reticle guide
 * (steiner-optics.com/sites/default/files/content/catalogs/2023-12/reticle_guide_1-8-18.pdf,
 * p.12), scaled by the 0.5 mil pitch of the elevation hashes; the lettered table then agrees
 * (A 1.00 and B .50 elevation hash widths, D .10 and E .25 centre, H 2.00 the 10 mil hash,
 * I–L .20 / .40 / .60 / .80 the ranging brackets' tick heights).
 *
 * Layout: a floating 0.25 mil centre cross; windage arms to 10 mil with a 0.1 mil tick every
 * minorSpacing (0.2 mil) on alternating sides and a 0.4 mil hash at every mil, a short break
 * in the line after 3 mil, and between 5 and 7 mil a ranging bracket — a tick every 0.1 mil,
 * 0.2 / 0.4 / 0.6 / 0.8 mil tall by rank; thin wedges run on from 10 mil. The elevation arm
 * has hashes every 0.5 mil, 0.5 mil wide at the halves and 1 mil at whole mils (2 mil at 10),
 * down past the view; the upper arm the same to 2.5 mil and then a ranging bracket from 3 to
 * 5 mil, where it ends. Even mils are numbered.
 */
private fun drawScrMil(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val lineW = (0.045f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val edge = r + s * 4f
    val edgeU = edge / ppu
    val numSz = (0.3f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    cv.drawLine(cx - 0.125f * ppu, cy, cx + 0.125f * ppu, cy, pLine)
    cv.drawLine(cx, cy - 0.125f * ppu, cx, cy + 0.125f * ppu, pLine)
    // Height of the ranging bracket's tick at k tenths of a mil from a whole mil.
    fun bracket(k: Int) = when { k % 10 == 0 -> 0.8f; k % 5 == 0 -> 0.6f; k % 2 == 1 -> 0.4f; else -> 0.2f }
    for ((ux, uy) in RETICLE_ARMS) {
        fun line(a: Float, b: Float) = cv.drawLine(cx + ux * a * ppu, cy + uy * a * ppu, cx + ux * b * ppu, cy + uy * b * ppu, pLine)
        // A mark across the arm: [a] to side A (up on the windage arms, left on the others), [b] to the other.
        fun mark(d: Float, a: Float, b: Float) {
            val ax = if (uy == 0f) 0f else -1f; val ay = if (uy == 0f) -1f else 0f
            val fa = if (a > 0f) (a * ppu).coerceAtLeast(lineW / 2f + s * 0.7f) else 0f
            val fb = if (b > 0f) (b * ppu).coerceAtLeast(lineW / 2f + s * 0.7f) else 0f
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            cv.drawLine(x + ax * fa, y + ay * fa, x - ax * fb, y - ay * fb, pLine)
        }
        if (uy == 0f) {
            line(0.225f, 3f); line(3.2f, 10f)
            for (n in 2..49) {
                if (n in 25..35) continue                       // 5 to 7 mil is the ranging bracket
                when (n % 5) {
                    0 -> mark(n * 0.2f, 0.2f, 0.2f)
                    2, 3 -> mark(n * 0.2f, 0.1f, 0f)
                    else -> mark(n * 0.2f, 0f, 0.1f)
                }
            }
            for (k in 50..70) mark(k * 0.1f, bracket(k) / 2f, bracket(k) / 2f)
            mark(10f, 0.4f, 0.4f)
            // Thin wedge beyond the scale.
            val a = 10.04f * ppu
            if (a < edge) cv.drawPath(ChartPath().apply {
                val h0 = lineW / 2f; val h1 = h0 + (edge - a) * 0.025f
                moveTo(cx + ux * a, cy - h0); lineTo(cx + ux * edge, cy - h1); lineTo(cx + ux * edge, cy + h1); lineTo(cx + ux * a, cy + h0); close()
            }, pFill)
            var v = 2
            while (v <= 10) { pNum.textAlign = TextAlign.CENTER; cv.drawText(v.toString(), cx + ux * v * ppu, cy + 0.6f * ppu + numSz, pNum); v += 2 }
        } else if (uy > 0f) {
            line(0.225f, edgeU)
            var n = 1
            while (n * 0.5f < edgeU) {
                val w = if (n == 20) 1f else if (n % 2 == 0) 0.5f else 0.25f
                mark(n * 0.5f, w, w)
                if (n % 4 == 0) { pNum.textAlign = TextAlign.RIGHT; cv.drawText((n / 2).toString(), cx - 1.2f * ppu, cy + n * 0.5f * ppu + numSz * 0.35f, pNum) }
                n++
            }
        } else {
            line(0.225f, 5f)
            for (n in 1..5) { val w = if (n % 2 == 0) 0.5f else 0.25f; mark(n * 0.5f, w, w) }
            for (k in 30..50) mark(k * 0.1f, bracket(k) / 2f, bracket(k) / 2f)
        }
    }
}

/**
 * Kahles SKMR (K525i 5-25x56; first focal plane, mils). Measured from Kahles' dimensioned
 * drawing (assets.kahles.at/9405a58745/kahles-reticle-skmr-k525i.pdf, drawing
 * 52020101293-109), scaled by the printed 16 mil between the heavy bars; the other printed
 * values then agree (0.035 mil lines and centre dot, 0.2 mil tick pitch, 0.5 mil whole-mil
 * hashes and bar thickness, 0.25 mil half-mil hashes, 5 mil upper arm).
 *
 * Layout: centre dot with the arms starting 0.2 mil out; a tick every minorSpacing (0.2 mil)
 * and a 0.5 mil hash at every whole mil, numbered at the even mils. On the windage arms the
 * ticks next to a whole mil hang below the line and the middle two straddle it; on the
 * vertical arms the outer ticks point right, the middle two left, and a 0.25 mil hash marks
 * each half mil. Between 3 and 4 mil every arm is in 0.1 mil ticks. The windage scale ends at
 * the 0.5 mil heavy bars, which start at postStart (8 mil); the upper arm ends at 5 mil; the
 * lower arm runs on past the drawing.
 */
private fun drawKahlesSkmr(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val lineW = (0.035f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val edge = r + s * 4f
    val edgeU = edge / ppu
    val bars = reticle.postStart.toFloat()
    val numSz = (0.3f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    cv.drawCircle(cx, cy, (0.0175f * ppu).coerceAtLeast(lineW * 0.8f), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val end = if (uy == 0f) bars else if (uy < 0f) 5f else edgeU
        cv.drawLine(cx + ux * 0.21f * ppu, cy + uy * 0.21f * ppu, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        // [a] to side A (up on the windage arms, left on the vertical ones), [b] to the other side.
        fun mark(d: Float, a: Float, b: Float) {
            val ax = if (uy == 0f) 0f else -1f; val ay = if (uy == 0f) -1f else 0f
            val fa = if (a > 0f) (a * ppu).coerceAtLeast(lineW / 2f + s * 0.7f) else 0f
            val fb = if (b > 0f) (b * ppu).coerceAtLeast(lineW / 2f + s * 0.7f) else 0f
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            cv.drawLine(x + ax * fa, y + ay * fa, x - ax * fb, y - ay * fb, pLine)
        }
        var k = 1                                           // tenths of a mil
        while (k * 0.1f <= end + 0.001f && k * 0.1f < edgeU) {
            val d = k * 0.1f
            val t = k % 10
            val fine = k in 31..39                          // the 0.1 mil section between 3 and 4 mil
            when {
                t == 0 -> mark(d, 0.25f, 0.25f)
                t == 5 && (uy != 0f || fine) -> mark(d, 0.125f, 0.125f)
                fine || t % 2 == 0 -> {
                    val outer = t == 2 || t == 3 || t == 7 || t == 8
                    if (uy == 0f) {
                        if (fine) { if (outer) mark(d, 0f, 0.08f) else mark(d, 0.08f, 0f) }
                        else if (t == 2 || t == 8) mark(d, 0f, 0.08f) else mark(d, 0.08f, 0.08f)
                    } else if (outer) mark(d, 0f, 0.08f) else mark(d, 0.08f, 0f)
                }
            }
            if (t == 0 && (k / 10) % 2 == 0) {
                val label = (k / 10).toString()
                if (uy == 0f) { pNum.textAlign = TextAlign.CENTER; cv.drawText(label, cx + ux * d * ppu, cy + 0.45f * ppu + numSz, pNum) }
                else if (uy > 0f) { pNum.textAlign = TextAlign.RIGHT; cv.drawText(label, cx - 0.45f * ppu, cy + d * ppu + numSz * 0.35f, pNum) }
            }
            k++
        }
        if (uy == 0f) {
            val half = (0.25f * ppu).coerceAtLeast(lineW * 1.5f)
            cv.drawRect(minOf(cx + ux * bars * ppu, cx + ux * edge), cy - half, maxOf(cx + ux * bars * ppu, cx + ux * edge), cy + half, pFill)
        }
    }
}

/**
 * Schmidt & Bender P4FL as drawn for the 5-25x56 PM II (first focal plane, mils; the 5-45x56
 * sheet is identical — other scopes' P4FL sheets have their own values). S&B's reticle data
 * sheet (assets.schmidtundbender.de/…/P4FL.zip, "Schmidt-Bender-Datasheet-P4FL-FFP-5-25x56-PMII")
 * letters the values without a legend: A 10 mrad between the side posts (postStart = half),
 * B 1 and D 0.5 hash pitch, C 0.8 / E 0.4 / F 0.2 / G 0.1 mark sizes, H 1.71 the illuminated
 * centre cross, L 16 and M 3 the ranging lines, N P R S = 50 cm at 500 / 400 / 300 / 200 m.
 * Which mark each letter belongs to was settled by measuring the sheet's vector drawing at
 * the scale its 0.5 mrad hash pitch gives.
 *
 * Layout: centre cross 1.71 mrad across; hashes every minorSpacing (0.5 mrad), 0.2 mrad at
 * the halves and 0.4 at whole mrad; 0.1 mrad ticks every 0.2 mrad over the last mrad before
 * the posts, which start 5 mrad out on the left, right and top; the lower arm runs on, with
 * a 0.8 mrad hash at 5 mrad. Ten mrad below centre lies the 16 mrad ranging base line with
 * four 3 mrad steps above it at the heights of a 50 cm target at 500, 400, 300 and 200 m.
 */
private fun drawSbP4fl(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val lineW = (0.04f * ppu).coerceAtLeast(s * 0.6f)
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
    val edge = r + s * 4f
    val edgeU = edge / ppu
    val post = reticle.postStart.toFloat()
    val postHalf = (0.23f * ppu).coerceAtLeast(lineW * 1.5f)
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    for ((ux, uy) in RETICLE_ARMS) {
        val down = uy > 0f
        val end = if (down) edgeU else post
        cv.drawLine(cx, cy, cx + ux * end * ppu, cy + uy * end * ppu, pLine)
        fun mark(d: Float, len: Float, oneSided: Boolean = false) {
            val h = (len * ppu / 2f).coerceAtLeast(lineW / 2f + s * 0.7f)
            val x = cx + ux * d * ppu; val y = cy + uy * d * ppu
            // One-sided ticks stand on the upper side of the windage arms and the right side of the top arm.
            if (oneSided) cv.drawLine(x, y, x + (if (uy == 0f) 0f else 2f * h), y - (if (uy == 0f) 2f * h else 0f), pLine)
            else cv.drawLine(x - uy * h, y + ux * h, x + uy * h, y - ux * h, pLine)
        }
        var n = 2
        while (n * 0.5f <= end + 0.001f && n * 0.5f < edgeU) {
            val d = n * 0.5f
            mark(d, if (down && n == 10) 0.8f else if (n % 2 == 0) 0.4f else 0.2f)
            n++
        }
        if (!down) {
            for (k in 1..4) mark(post - 1f + k * 0.2f, 0.1f, oneSided = true)
            cv.drawRect(minOf(cx + ux * post * ppu, cx + ux * edge) - (if (ux == 0f) postHalf else 0f),
                minOf(cy + uy * post * ppu, cy + uy * edge) - (if (uy == 0f) postHalf else 0f),
                maxOf(cx + ux * post * ppu, cx + ux * edge) + (if (ux == 0f) postHalf else 0f),
                maxOf(cy + uy * post * ppu, cy + uy * edge) + (if (uy == 0f) postHalf else 0f), pFill)
        }
    }
    // Illuminated centre cross.
    val c = 0.857f * ppu
    val pCross = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (0.09f * ppu).coerceAtLeast(lineW * 1.4f) }
    cv.drawLine(cx - c, cy, cx + c, cy, pCross); cv.drawLine(cx, cy - c, cx, cy + c, pCross)
    // Ranging lines: base 10 mrad below centre, steps for a 50 cm target at 500 / 400 / 300 / 200 m.
    val pRange = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = (0.09f * ppu).coerceAtLeast(lineW * 1.4f) }
    val baseY = cy + 10f * ppu
    cv.drawLine(cx - 8f * ppu, baseY, cx + 8f * ppu, baseY, pRange)
    for ((x0, h) in listOf(-8f to 1.0f, -4f to 1.25f, 1f to 1.667f, 5f to 2.5f))
        cv.drawLine(cx + x0 * ppu, baseY - h * ppu, cx + (x0 + 3f) * ppu, baseY - h * ppu, pRange)
}

/**
 * Leupold Duplex (SFP, values at the scope's highest power). Leupold's spec sheet
 * (leupold.com/media/binaryanvil/reticle/Duplex.pdf, ©2021) gives three numbers per scope
 * model — a = heavy line, b = thin line, c = thin opening (post tip to post tip) — and one
 * drawing for all of them, so the preset carries the numbers: majorSpacing = a,
 * minorSpacing = b, postStart = c / 2. The shape of the taper is the drawing's: an S-curve
 * that leaves the thin line 0.72 a inside the c mark and reaches the full thickness 4.19 a
 * beyond it, the same on all four posts.
 */
private fun drawLeupoldDuplex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val a     = reticle.majorSpacing.toFloat() * ppu
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = a.coerceAtLeast(thin * 2f)
    val tip   = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val d0 = tip - 0.72f * a
    val len = 4.91f * a
    // The drawing's cubic taper (control points at 32% and 78% of its length), as a polyline.
    val profile = (0..12).map { i ->
        val t = i / 12f; val u = 1f - t
        val d = d0 + len * (3f * u * u * t * 0.318f + 3f * u * t * t * 0.780f + t * t * t)
        val o = thin / 2f + (heavy - thin) / 2f * (3f * u * t * t + t * t * t)
        d to o
    } + (edge to heavy / 2f)
    for ((ux, uy) in RETICLE_ARMS) drawPlexArm(cv, cx, cy, ux, uy, thin, profile, edge)
}

/**
 * Leupold Hunt-Plex (VX-Freedom, SFP, values at the highest power): wedge posts on the left,
 * right and bottom, a plain thin line to the top. Spec sheet
 * leupold.com/media/binaryanvil/reticle/Hunt-Plex.pdf (©2024): a = heavy line (the post's
 * full thickness, at its outer end), b = thin line, c = distance between the left and right
 * post tips; the preset carries majorSpacing = a, minorSpacing = b, postStart = c / 2. From
 * the sheet's drawing: the bottom post's tip is as far from the centre as the side ones, and
 * each post steps to half the heavy thickness within 0.17 a of its tip, then widens evenly to
 * the full thickness 5.8 a further out.
 */
private fun drawLeupoldHuntPlex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val a     = reticle.majorSpacing.toFloat() * ppu
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = a.coerceAtLeast(thin * 3f)
    val tip   = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val profile = listOf(
        tip to thin / 2f, tip + 0.17f * a to heavy / 4f, tip + 5.94f * a to heavy / 2f, edge to heavy / 2f
    ).filter { it.first <= edge }.let { if (it.last().first < edge) it + (edge to it.last().second) else it }
    for ((ux, uy) in RETICLE_ARMS)
        drawPlexArm(cv, cx, cy, ux, uy, thin, if (uy < 0f) emptyList() else profile, edge)
}

/**
 * Vortex V-Plex (SFP, values at the highest power). Vortex prints three numbers on each
 * scope's subtension sheet (VTX_<SKU>_V-PLEX_MOA_RS_I_RI_ST, vortexoptics.widen.net) — fine
 * line, post, and centre to post — and they differ from scope to scope, so the preset
 * carries them: minorSpacing = line, majorSpacing = post, postStart = centre to post. The
 * sheet's artwork is drawn to those numbers (Crossfire II 3-9x40: .3 / .8 / 2.85): four
 * square posts whose inner corners are cut at 45°.
 */
private fun drawVortexVPlex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (reticle.majorSpacing.toFloat() * ppu).coerceAtLeast(thin * 2f)
    val tip   = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val profile = listOf(tip to thin / 2f, tip + (heavy - thin) / 2f to heavy / 2f, edge to heavy / 2f)
    for ((ux, uy) in RETICLE_ARMS) drawPlexArm(cv, cx, cy, ux, uy, thin, profile, edge)
}

/**
 * Leupold Tri-MOA (VX-Freedom 3-9x40 / 4-12x40 / 6-18x40, SFP — one set of MOA values, each
 * scope at its own highest power). Measured from the vector artwork of Leupold's spec sheet
 * (leupold.com/media/binaryanvil/reticle/Tri-MOA_VX-Freedom_174767_1_.pdf): scaled by the
 * printed 1.0 MOA hash spacing, the other printed values land where they should (1.0 and
 * 2.0 MOA hashes, 1.0 MOA heavy lines, posts 10 MOA out; the full-reticle view is 75 MOA in
 * radius). Layout: a 0.2 MOA crosshair, a hash every minorSpacing on the left, right and
 * bottom arms — 1 MOA long, 2 MOA at majorSpacing — and 1 MOA heavy posts with chamfered tips
 * from postStart on all four arms. The top arm has no hashes.
 */
private fun drawLeupoldTriMoa(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (0.2f * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (1.0f * ppu).coerceAtLeast(thin * 2f)
    val post  = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val pitch = reticle.minorSpacing.toFloat() * ppu
    val perMajor = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1)
    val shortHalf = (0.5f * ppu).coerceAtLeast(thin / 2f + s * 0.8f)
    val longHalf  = (1.0f * ppu).coerceAtLeast(shortHalf * 1.6f)
    // The posts' tips are chamfered at about 45°.
    val profile = listOf(post to thin / 2f, post + (heavy - thin) / 2f to heavy / 2f, edge to heavy / 2f)
    for ((ux, uy) in RETICLE_ARMS) {
        drawPlexArm(cv, cx, cy, ux, uy, thin, profile, edge)
        if (uy >= 0f) drawArmHashes(cv, cx, cy, ux, uy, pitch, post - pitch, thin) { n ->
            if (n % perMajor == 0) longHalf else shortHalf
        }
    }
}

/**
 * Leupold Wind-Plex (VX-3HD 4.5-14x40, VX-4HD 4-16x50, VX-5HD 3-15x44, SFP — one set of MOA
 * values, each scope at its own highest power). Measured from the vector outline in
 * Leupold's spec sheet (leupold.com/media/binaryanvil/reticle/Wind-Plex_Reticle_Spec_Sheet.pdf,
 * ©2021), scaled by the 1.0 MOA hash spacing; the printed 5.0 / 10.0 MOA positions and the
 * 1.0 / 2.0 MOA hash heights then land on the outline. Layout: a 0.2 MOA crosshair with
 * wind hashes on the horizontal stadia only — every minorSpacing out to postStart, 1 MOA
 * tall, 2 MOA at majorSpacing and at the last one, where the post begins — and 1 MOA heavy
 * posts from postStart on all four arms.
 */
private fun drawLeupoldWindPlex(
    cv: ChartCanvas, cx: Float, cy: Float, r: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val thin  = (0.2f * ppu).coerceAtLeast(s * 0.75f)
    val heavy = (1.0f * ppu).coerceAtLeast(thin * 2f)
    val post  = reticle.postStart.toFloat() * ppu
    val edge  = r + s * 4f
    val pitch = reticle.minorSpacing.toFloat() * ppu
    val perMajor = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(1)
    val shortHalf = (0.5f * ppu).coerceAtLeast(thin / 2f + s * 0.8f)
    val longHalf  = (1.0f * ppu).coerceAtLeast(shortHalf * 1.6f)
    for ((ux, uy) in RETICLE_ARMS) {
        drawPlexArm(cv, cx, cy, ux, uy, thin, listOf(post to heavy / 2f, edge to heavy / 2f), edge)
        if (uy == 0f) drawArmHashes(cv, cx, cy, ux, uy, pitch, post, thin * 0.75f) { n ->
            if (n % perMajor == 0) longHalf else shortHalf
        }
    }
}

/**
 * Draws a scope-circle reticle illustration with holdover callouts into [cv].
 * The section spans [sectionTop]..[sectionTop]+[sectionH] at full bitmap width [w].
 */
private fun drawReticleSection(
    cv: ChartCanvas,
    w: Int,
    result: Ballistics.MpbrResult,
    reticle: Ballistics.ReticlePreset,
    sectionTop: Float,
    sectionH: Float,
    bsz: Float,
    s: Int,
    targetOnlyRow: Ballistics.TrajectoryRow? = null,
    magFactor: Double = 1.0,
    showName: Boolean = true,
    rangeColors: Map<Int, Int>? = null
) {
    val r   = (sectionH * 0.40f).toInt()
    val cx  = w * 0.26f
    val cy  = sectionTop + sectionH * 0.50f
    val ppu = r / reticle.vertExtent.toFloat()

    // ---- scope circle ----
    cv.drawCircle(cx, cy, r.toFloat(),
        ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.WHITE })
    cv.drawCircle(cx, cy, r.toFloat(),
        ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 3f
        })
    // RING_BDC: draw the full ring outside clip
    if (reticle.style == Ballistics.ReticleStyle.RING_BDC) {
        val circleR = reticle.majorSpacing.toFloat() * ppu
        cv.drawCircle(cx, cy, circleR, ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 2f
        })
    }

    // FIREFIELD_CIRCLE_DOT: ring open at the bottom. The opening is one IPSC shoulder
    // width (18") at 300 yd = 5.73 MOA across, so its half-angle follows from the radius.
    if (reticle.style == Ballistics.ReticleStyle.FIREFIELD_CIRCLE_DOT) {
        val circleR = reticle.majorSpacing.toFloat() * ppu
        val gapHalfDeg = (kotlin.math.asin((FF_CIRCLE_DOT_GAP_HW / reticle.majorSpacing).coerceIn(0.0, 1.0)) *
            180.0 / kotlin.math.PI).toFloat()
        val oval = ChartRect(cx - circleR, cy - circleR, cx + circleR, cy + circleR)
        cv.drawArc(oval, 90f + gapHalfDeg, 360f - 2f * gapHalfDeg, false, ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK
            strokeWidth = (FF_CIRCLE_DOT_LINE * ppu).coerceAtLeast(s * 1.5f)
        })
    }

    // BALLISTIC_3X: broken circle, 300° arc with a 60° gap at the bottom
    if (reticle.style == Ballistics.ReticleStyle.BALLISTIC_3X) {
        val circleR = reticle.majorSpacing.toFloat() * ppu
        val oval = ChartRect(cx - circleR, cy - circleR, cx + circleR, cy + circleR)
        cv.drawArc(oval, 120f, 300f, false, ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 2f
        })
    }

    // AR-BDC3: horseshoe (large top arc + two side hooks) drawn outside clip
    if (reticle.style == Ballistics.ReticleStyle.AR_BDC3) {
        val circleR = reticle.majorSpacing.toFloat() * ppu
        val oval    = ChartRect(cx - circleR, cy - circleR, cx + circleR, cy + circleR)
        val pArc    = ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK
            strokeWidth = (AR_BDC3_BAND * ppu).coerceAtLeast(s * 1.5f)
        }
        // Measured at the band centerline (Android angles, 0° = 3 o'clock, clockwise):
        // top arc ±39.8° about 12 o'clock; side arcs from 20° above to 16.9° below horizontal.
        cv.drawArc(oval, 230.2f, 79.6f, false, pArc)
        cv.drawArc(oval, 340.0f, 36.9f, false, pArc)
        cv.drawArc(oval, 163.1f, 36.9f, false, pArc)
    }

    // DRT reticle: draw both rings outside clip for guaranteed visibility
    if (reticle.style == Ballistics.ReticleStyle.DRT) {
        val innerR      = reticle.majorSpacing.toFloat() * ppu           // ~25 MOA
        val outerR      = reticle.postStart.toFloat()   * ppu            // ~71.5 MOA
        val innerStroke = (6f * ppu).coerceAtLeast(s * 2f)               // 6 MOA thick
        val outerStroke = (3f * ppu).coerceAtLeast(s * 1.5f)             // 3 MOA thick
        cv.drawCircle(cx, cy, innerR, ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = innerStroke
        })
        cv.drawCircle(cx, cy, outerR, ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = outerStroke
        })
    }

    // Circle-dot reticles: draw the large ring + cardinal tick marks outside the clip
    if (reticle.style == Ballistics.ReticleStyle.HOLOSUN_510C ||
        reticle.style == Ballistics.ReticleStyle.HOLOSUN_507COMP ||
        reticle.style == Ballistics.ReticleStyle.HOLOSUN_507K) {
        val rings = reticle.holdoverMarks.ifEmpty { listOf(reticle.majorSpacing) }
        val outerR   = rings.last().toFloat() * ppu
        val halfTick = outerR * 0.10f
        val pRing = ChartPaint().apply {
            style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 4f
        }
        val pTick = ChartPaint().apply {
            color = ChartColor.BLACK; strokeWidth = s * 3f
        }
        for (rMoa in rings) cv.drawCircle(cx, cy, rMoa.toFloat() * ppu, pRing)
        // cardinal ticks on outermost ring only
        cv.drawLine(cx, cy - outerR - halfTick, cx, cy - outerR + halfTick, pTick)
        cv.drawLine(cx, cy + outerR - halfTick, cx, cy + outerR + halfTick, pTick)
        cv.drawLine(cx + outerR - halfTick, cy, cx + outerR + halfTick, cy, pTick)
        cv.drawLine(cx - outerR - halfTick, cy, cx - outerR + halfTick, cy, pTick)
    }

    // reticle name label above circle
    val pLbl = ChartPaint().apply {
        color = ChartColor.DKGRAY; textSize = bsz * 0.72f; bold = true
    }
    val lText = if (reticle.sfpMagnification > 0.0)
        "Reticle: ${reticle.name} @ ${formatNum(magFactor * reticle.sfpMagnification)}×"
    else
        "Reticle: ${reticle.name}"
    // Centered over the circle, but long names would run off the left edge (cx is only
    // ~26% across): shrink to fit the image width, then clamp inside the margins.
    val lblMargin = s * 6f
    val lblMaxW   = w - 2 * lblMargin
    if (showName) {
        // Text width isn't exactly proportional to text size, so one scaling step can leave
        // the label a few pixels too wide: repeat it, and never let the clamp's range invert.
        repeat(3) { cv.measureText(lText, pLbl).let { if (it > lblMaxW) pLbl.textSize *= lblMaxW / it } }
        val lblW = cv.measureText(lText, pLbl)
        val lblX = (cx - lblW / 2f).coerceIn(lblMargin, (w - lblMargin - lblW).coerceAtLeast(lblMargin))
        cv.drawText(lText, lblX, sectionTop + s * 8f + bsz * 0.72f, pLbl)
    }

    // ---- pre-compute visible callouts before entering clip ----
    val visible = visibleCallouts(result, reticle, ReticleGeometry(sectionH.toInt(), s, bsz), magFactor, targetOnlyRow)
    val colors  = rangeColors ?: rangeColorMap(listOf(visible.map { it.first.rangeYards }.toSet()))
    val callouts = visible.map { (row, dx, dy) ->
        val hold = if (reticle.unit == Ballistics.ReticleUnit.MIL) row.holdoverMil else row.holdoverMoa
        val unitStr = if (reticle.unit == Ballistics.ReticleUnit.MIL) "%.2f mil".fmt(hold) else "%.1f MOA".fmt(hold)
        ReticleCallout(cx + dx, cy + dy, colors[row.rangeYards] ?: CALLOUT_COLORS[0], "${row.rangeYards} yd  ($unitStr)")
    }

    // ---- clip to circle, draw reticle + trajectory hash marks ----
    val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
    val pMaj  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }
    val pDot  = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }

    cv.withClip(ChartPath().apply {
        addCircle(cx, cy, r.toFloat(), PathDirection.CW)
    }) {
        when (reticle.style) {

            Ballistics.ReticleStyle.BDC -> {
                cv.drawLine(cx, sectionTop, cx, sectionTop + sectionH, pLine)
                if (reticle.postStart > 0.0) {
                    val postPx = (reticle.postStart * ppu).toFloat()
                    cv.drawLine(cx - postPx, cy, cx + postPx, cy, pLine)
                    val pPost = ChartPaint().apply {
                        color = ChartColor.BLACK; strokeWidth = s * 5f
                    }
                    cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pPost)
                    cv.drawLine(cx + postPx,      cy, cx + r.toFloat(), cy, pPost)
                } else {
                    cv.drawLine(cx - r.toFloat(), cy, cx + r.toFloat(), cy, pLine)
                }
                val wh    = ppu * 0.65f   // proportional to unit spacing, not circle size
                val pWind = ChartPaint().apply {
                    color = ChartColor.BLACK; strokeWidth = s * 2f
                }
                for (wm in reticle.windageMarks) {
                    val wx = (wm * ppu).toFloat()
                    for (sign in listOf(1f, -1f)) {
                        cv.drawLine(cx + sign * wx, cy - wh, cx + sign * wx, cy + wh, pWind)
                    }
                }
                val hmHW   = ppu * 0.65f  // proportional to unit spacing
                val pHMark = ChartPaint().apply {
                    color = ChartColor.BLACK; strokeWidth = s * 2f
                }
                for (h in reticle.holdoverMarks) {
                    val hy = cy + (h * ppu).toFloat()
                    cv.drawLine(cx - hmHW, hy, cx + hmHW, hy, pHMark)
                }
            }

            Ballistics.ReticleStyle.BALLISTIC_E3 -> {
                // Burris Ballistic E3: duplex horizontal posts, short upper stadia,
                // three lower BDC bars, and cascading 10 mph wind dots.
                val gap    = reticle.majorSpacing.toFloat() * ppu   // 4 MOA thin section half-width
                val barHH  = reticle.minorSpacing.toFloat() * ppu   // horizontal bar half-height
                val topLen = 3.2f * ppu
                val topSub = 1.0f * ppu
                val tickH  = (barHH * 0.70f).coerceAtLeast(s * 3f)
                val bdcHW  = listOf(1.5f, 2.5f, 3.5f)
                val wdMoa  = listOf(1.54f, 2.42f, 3.38f)
                val dotR   = (ppu * 0.13f).coerceAtLeast(s * 1.2f)

                val pBlk  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.15f }
                val pFill = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val pTick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pBdc  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }
                val pDot  = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val pNum  = ChartPaint().apply {
                    color = ChartColor.BLACK
                    textSize = (ppu * 0.72f).coerceAtLeast(s * 6f)
                    bold = true
                    textAlign = TextAlign.CENTER
                }

                // Short upper vertical stadia with the small D = 1 MOA subtension bar.
                cv.drawLine(cx, cy - topLen, cx, cy - s * 0.5f, pBlk)
                cv.drawLine(cx - ppu * 0.35f, cy - topSub, cx + ppu * 0.35f, cy - topSub, pBdc)

                // Heavy horizontal duplex posts taper into the fine center section.
                cv.drawPath(ChartPath().apply {
                    moveTo(cx - r.toFloat(), cy - barHH)
                    lineTo(cx - gap, cy - s * 0.55f)
                    lineTo(cx - gap, cy + s * 0.55f)
                    lineTo(cx - r.toFloat(), cy + barHH)
                    close()
                }, pFill)
                cv.drawPath(ChartPath().apply {
                    moveTo(cx + gap, cy - s * 0.55f)
                    lineTo(cx + r.toFloat(), cy - barHH)
                    lineTo(cx + r.toFloat(), cy + barHH)
                    lineTo(cx + gap, cy + s * 0.55f)
                    close()
                }, pFill)

                // Thin horizontal line through the 4 MOA gap, with interior ticks at 1/2/3 MOA.
                cv.drawLine(cx - gap, cy, cx + gap, cy, pBlk)
                for (t in 1 until reticle.majorSpacing.toInt()) {
                    val tx = t * ppu
                    cv.drawLine(cx + tx, cy - tickH, cx + tx, cy + tickH, pTick)
                    cv.drawLine(cx - tx, cy - tickH, cx - tx, cy + tickH, pTick)
                }
                cv.drawText("4", cx - gap * 0.52f, cy - tickH - s * 2f, pNum)
                cv.drawText("4", cx + gap * 0.52f, cy - tickH - s * 2f, pNum)

                // Thin vertical from center to first BDC mark
                cv.drawLine(cx, cy, cx, cy + reticle.holdoverMarks[0].toFloat() * ppu, pBlk)

                // Three BDC marks: horizontal line + windage dot each side, connected by thin vertical
                reticle.holdoverMarks.forEachIndexed { idx, h ->
                    val hy  = cy + h.toFloat() * ppu
                    val hw  = bdcHW.getOrElse(idx) { 2f } * ppu
                    val wdx = wdMoa.getOrElse(idx) { 2f } * ppu
                    cv.drawLine(cx - hw, hy, cx + hw, hy, pBdc)
                    cv.drawCircle(cx + wdx, hy, dotR, pDot)
                    cv.drawCircle(cx - wdx, hy, dotR, pDot)
                    if (idx < reticle.holdoverMarks.size - 1)
                        cv.drawLine(cx, hy, cx, cy + reticle.holdoverMarks[idx + 1].toFloat() * ppu, pBlk)
                }

                // Thick bottom post from below last BDC to scope edge
                val bottomStart = cy + reticle.holdoverMarks.last().toFloat() * ppu + ppu * 0.5f
                cv.drawPath(ChartPath().apply {
                    moveTo(cx - s * 0.75f, bottomStart)
                    lineTo(cx + s * 0.75f, bottomStart)
                    lineTo(cx + barHH * 0.60f, cy + r.toFloat())
                    lineTo(cx - barHH * 0.60f, cy + r.toFloat())
                    close()
                }, pFill)
            }

            Ballistics.ReticleStyle.DUPLEX -> {
                // Plex/duplex: large rectangular posts with a small notch at the inner tip.
                // Horizontal posts are taller than vertical posts are wide (classic Burris look).
                val gapPx  = reticle.majorSpacing.toFloat() * ppu   // center to inner post tip
                val postHH = reticle.minorSpacing.toFloat() * ppu    // all posts same half-thickness
                val notch  = postHH * 0.60f  // notch depth on inner tip (the pointed cutout)
                val pFill   = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val pThin   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }

                // Top post: rectangle with a small V-notch at the inner (bottom) tip
                cv.drawPath(ChartPath().apply {
                    moveTo(cx - postHH, cy - r.toFloat())
                    lineTo(cx + postHH, cy - r.toFloat())
                    lineTo(cx + postHH, cy - gapPx - notch)
                    lineTo(cx,           cy - gapPx)          // notch tip
                    lineTo(cx - postHH, cy - gapPx - notch)
                    close()
                }, pFill)
                // Bottom post
                cv.drawPath(ChartPath().apply {
                    moveTo(cx - postHH, cy + r.toFloat())
                    lineTo(cx + postHH, cy + r.toFloat())
                    lineTo(cx + postHH, cy + gapPx + notch)
                    lineTo(cx,           cy + gapPx)          // notch tip
                    lineTo(cx - postHH, cy + gapPx + notch)
                    close()
                }, pFill)
                // Left post: rectangle with V-notch at the inner (right) tip
                cv.drawPath(ChartPath().apply {
                    moveTo(cx - r.toFloat(), cy - postHH)
                    lineTo(cx - r.toFloat(), cy + postHH)
                    lineTo(cx - gapPx - notch, cy + postHH)
                    lineTo(cx - gapPx,         cy)            // notch tip
                    lineTo(cx - gapPx - notch, cy - postHH)
                    close()
                }, pFill)
                // Right post
                cv.drawPath(ChartPath().apply {
                    moveTo(cx + r.toFloat(), cy - postHH)
                    lineTo(cx + r.toFloat(), cy + postHH)
                    lineTo(cx + gapPx + notch, cy + postHH)
                    lineTo(cx + gapPx,         cy)            // notch tip
                    lineTo(cx + gapPx + notch, cy - postHH)
                    close()
                }, pFill)

                // Thin center crosshair (the fine lines spanning the open center area)
                cv.drawLine(cx - gapPx, cy, cx + gapPx, cy, pThin)
                cv.drawLine(cx, cy - gapPx, cx, cy + gapPx, pThin)
            }

            Ballistics.ReticleStyle.FIREFIELD_CIRCLE_DOT -> {
                // Firefield RapidStrike 1-6x24 "Circle Dot" (FF13070K manual pp.11-12, vector
                // diagram measured at 2400 dpi; scale fixed by the three hashes, which are
                // IPSC 18" shoulder widths at 400/500/600 yd). The 1-10x24's "CR1" is the
                // same artwork: its FF13075 manual diagram measures within 1% on every
                // dimension once scaled by its own hashes, so both presets share this style. The open ring is drawn outside
                // the clip. Inside: center dot; a thin post whose tip (the 300 yd hold) sits
                // in the ring's opening; one hash per holdoverMarks entry with its own
                // half-width from windageMarks; the post runs on past the last hash, then a
                // gap, then the thick bottom post from postStart. No horizontal crosshair.
                val dotR  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f)
                val lineW = (FF_CIRCLE_DOT_LINE * ppu).coerceAtLeast(s * 1.5f)
                val pFill = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val pLine = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }

                cv.drawCircle(cx, cy, dotR, pFill)

                cv.drawLine(cx, cy + FF_CIRCLE_DOT_POST_TIP * ppu, cx, cy + FF_CIRCLE_DOT_POST_END * ppu, pLine)

                reticle.holdoverMarks.forEachIndexed { i, h ->
                    val hy = cy + h.toFloat() * ppu
                    val hw = (reticle.windageMarks.getOrNull(i) ?: 1.5).toFloat() * ppu
                    cv.drawLine(cx - hw, hy, cx + hw, hy, pLine)
                }

                val thickHW = FF_CIRCLE_DOT_THICK_HW * ppu
                cv.drawRect(cx - thickHW, cy + reticle.postStart.toFloat() * ppu,
                    cx + thickHW, cy + r.toFloat(), pFill)
            }

            Ballistics.ReticleStyle.BALLISTIC_3X -> {
                // Arc drawn outside clip; inside: center dot, thin post through the arc gap
                // down to BDC crossbars, plus graduated windage arms. windageMarks[i] is the
                // half-width of holdoverMarks[i]'s crossbar (parallel arrays, same convention
                // as FIREFIELD_CIRCLE_DOT) since Burris's own diagrams give a different half-width
                // per row rather than one constant. postStart is the windage arm half-span;
                // arm ticks are auto-graduated at 1-unit intervals out to that span.
                val dotR    = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f)
                val circleR = reticle.majorSpacing.toFloat() * ppu
                val armSpan = reticle.postStart.toFloat()
                val defaultHW = ppu * 1.0f
                val postW   = (1.0f * ppu).coerceAtLeast(s.toFloat())
                val barH    = (0.175f * ppu).coerceAtLeast(s.toFloat())
                val pFill   = ChartPaint().apply { style = PaintStyle.FILL;   color = ChartColor.BLACK }
                val pPost   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = postW }
                val pBar    = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = barH }
                val pArm    = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pTick   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }

                cv.drawCircle(cx, cy, dotR, pFill)

                // Faint reference above arc for trajectory callouts
                cv.drawLine(cx, cy - r.toFloat(), cx, cy - circleR, ChartPaint().apply {
                    color = ChartColor.LTGRAY; strokeWidth = s.toFloat()
                })

                // Thin post from arc gap bottom, through all crossbars, to a short tail below
                val lastHy = if (reticle.holdoverMarks.isNotEmpty())
                    cy + reticle.holdoverMarks.last().toFloat() * ppu else cy + circleR
                cv.drawLine(cx, cy + circleR, cx, lastHy + ppu * 0.5f, pPost)

                reticle.holdoverMarks.forEachIndexed { i, h ->
                    val hy = cy + h.toFloat() * ppu
                    val hw = if (i < reticle.windageMarks.size)
                        reticle.windageMarks[i].toFloat() * ppu else defaultHW
                    cv.drawLine(cx - hw, hy, cx + hw, hy, pBar)
                }

                // Graduated windage arms: thin line out to the tip, ticks every 1 unit, bold outer tick
                if (armSpan > 0f) {
                    val steps = armSpan.roundToInt()
                    for (sign in listOf(-1f, 1f)) {
                        cv.drawLine(cx + sign * circleR, cy, cx + sign * armSpan * ppu, cy, pArm)
                        for (i in 1..steps) {
                            val wx = cx + sign * i * ppu
                            val th = if (i == steps) ppu * 1.0f else ppu * 0.5f
                            cv.drawLine(wx, cy - th, wx, cy + th, pTick)
                        }
                    }
                }
            }

            Ballistics.ReticleStyle.AR_BDC3 -> {
                // Horseshoe is drawn outside the clip (above). Inside: center dot, open center,
                // vertical stadia with hashes from the 300 yd row down, sparse 5/10/15 mph wind
                // dots with 4/5/6 row numbers, and — beyond the default view (vertExtent 25) —
                // the ranging ladder, a short dash and three tapered edge posts.
                val pFill  = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val lw     = (AR_BDC3_LINE * ppu).coerceAtLeast(s.toFloat())
                val pLine  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lw }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = (2.3f * ppu).coerceAtLeast(bsz * 0.45f)
                    bold = true; textAlign = TextAlign.CENTER
                }
                fun hLine(yMoa: Float, hw: Float) =
                    cv.drawLine(cx - hw * ppu, cy + yMoa * ppu, cx + hw * ppu, cy + yMoa * ppu, pLine)
                fun num(text: String, xMoa: Float, yMoa: Float) =
                    cv.drawText(text, cx + xMoa * ppu, cy + yMoa * ppu + pNum.textSize * 0.36f, pNum)

                cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f), pFill)

                // Stadia, BDC hashes and the short ticks between them.
                cv.drawLine(cx, cy + AR_BDC3_STADIA_TOP * ppu, cx, cy + AR_BDC3_STADIA_BOTTOM * ppu, pLine)
                reticle.holdoverMarks.forEachIndexed { idx, h -> hLine(h.toFloat(), AR_BDC3_HASH_HW.getOrElse(idx) { 0.7f }) }
                for (t in AR_BDC3_TICKS) hLine(t, AR_BDC3_TICK_HW)

                // Wind dots and row numbers.
                val wDotR = (0.25f * ppu).coerceAtLeast(s * 1.5f)
                reticle.holdoverMarks.forEachIndexed { idx, h ->
                    val hy = cy + h.toFloat() * ppu
                    for (wx in AR_BDC3_WIND_DOTS.getOrElse(idx) { emptyList() }) {
                        cv.drawCircle(cx + wx * ppu, hy, wDotR, pFill)
                        cv.drawCircle(cx - wx * ppu, hy, wDotR, pFill)
                    }
                    AR_BDC3_ROW_LABELS.getOrNull(idx)?.let { (label, lx) ->
                        num(label, lx, h.toFloat()); num(label, -lx, h.toFloat())
                    }
                }
                // "10" (mph) under the 600 yd row's 10 mph dots.
                num("10", 9.05f, 17.55f); num("10", -9.05f, 17.55f)

                // Ranging ladder and dash above center.
                cv.drawLine(cx, cy - 36.98f * ppu, cx, cy - 30.31f * ppu, pLine)
                for ((yUp, hw, lbl) in AR_BDC3_RANGE_BARS) {
                    hLine(-yUp, hw)
                    num(lbl.first, lbl.second, -yUp - 0.3f)
                }
                hLine(-AR_BDC3_DASH, 1.0f)

                // Tapered posts (left, right, bottom), tip inward, running past the scope edge.
                val edge = r.toFloat() / ppu + 2f
                fun post(dirX: Float, dirY: Float) {
                    val tip = AR_BDC3_POST_TIP; if (edge <= tip) return
                    val hwEnd = (edge - tip) * AR_BDC3_POST_SLOPE
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx + dirX * tip * ppu, cy + dirY * tip * ppu)
                        lineTo(cx + (dirX * edge - dirY * hwEnd) * ppu, cy + (dirY * edge - dirX * hwEnd) * ppu)
                        lineTo(cx + (dirX * edge + dirY * hwEnd) * ppu, cy + (dirY * edge + dirX * hwEnd) * ppu)
                        close()
                    }, pFill)
                }
                post(-1f, 0f); post(1f, 0f); post(0f, 1f)
            }

        Ballistics.ReticleStyle.BRC -> {
                // BRC: center dot, two holdunder dots below center, inward-pointing chevrons
                val dotR  = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 3f)  // center 3 MOA dot
                val holdR = dotR * 0.65f                                                    // smaller holdunder dots

                val pFill  = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val pChev  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }

                // Center dot
                cv.drawCircle(cx, cy, dotR, pFill)
                // Holdunder dots below center
                for (h in reticle.holdoverMarks) {
                    cv.drawCircle(cx, cy + h.toFloat() * ppu, holdR, pFill)
                }
                // Chevrons < > (tip inward, arms flare outward ~±35 MOA horiz, ±10 MOA vert)
                val tipX  = ppu * 20f
                val armX  = ppu * 35f
                val armY  = ppu * 10f
                cv.drawLine(cx - tipX, cy, cx - armX, cy - armY, pChev)
                cv.drawLine(cx - tipX, cy, cx - armX, cy + armY, pChev)
                cv.drawLine(cx + tipX, cy, cx + armX, cy - armY, pChev)
                cv.drawLine(cx + tipX, cy, cx + armX, cy + armY, pChev)
                // Faint vertical reference for trajectory callouts
                cv.drawLine(cx, sectionTop, cx, sectionTop + sectionH,
                    ChartPaint().apply { color = ChartColor.LTGRAY; strokeWidth = s.toFloat() })
            }

            Ballistics.ReticleStyle.DRT -> {
                // Both rings drawn outside clip above; center dot + faint vertical reference
                val dotR = (reticle.minorSpacing * ppu).toFloat().coerceAtLeast(s * 2f)
                cv.drawCircle(cx, cy, dotR, ChartPaint().apply {
                    style = PaintStyle.FILL; color = ChartColor.BLACK
                })
                cv.drawLine(cx, sectionTop, cx, sectionTop + sectionH,
                    ChartPaint().apply {
                        color = ChartColor.LTGRAY; strokeWidth = s.toFloat()
                    })
            }

            Ballistics.ReticleStyle.HOLOSUN_510C,
            Ballistics.ReticleStyle.HOLOSUN_507COMP,
            Ballistics.ReticleStyle.HOLOSUN_507K -> {
                // Ring drawn outside clip above; here just the center dot + faint reference line
                if (reticle.minorSpacing > 0) {
                    val aDotR = reticle.minorSpacing.toFloat() * ppu
                    cv.drawCircle(cx, cy, aDotR.coerceAtLeast(s * 3f), ChartPaint().apply {
                        style = PaintStyle.FILL; color = ChartColor.BLACK
                    })
                }
                cv.drawLine(cx, sectionTop, cx, sectionTop + sectionH,
                    ChartPaint().apply {
                        color = ChartColor.LTGRAY; strokeWidth = s.toFloat()
                    })
            }

            Ballistics.ReticleStyle.EOTECH_HC1 -> {
                // EOTech HC1 (Vudu 3-9x32 SFP, values at 9x): center dot, open center --
                // every arm starts one hash spacing out -- short hashes every
                // majorSpacing, arms ending in long bars (left/right/top at postStart,
                // bottom at the last holdover mark) plus a long bar at postStart below.
                // Sell sheet EOTKC02 at 9x: 0.4 MOA lines, 2.5/5 MOA short/long hashes.
                val lineW   = (0.4f * ppu).coerceAtLeast(s.toFloat())
                val pArm    = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
                val pFill   = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
                val gap     = reticle.majorSpacing.toFloat() * ppu
                val arm     = reticle.postStart.toFloat() * ppu
                val bottom  = (reticle.holdoverMarks.lastOrNull() ?: reticle.postStart).toFloat() * ppu
                val shortH  = 1.25f * ppu
                val longH   = 2.5f * ppu
                cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f), pFill)
                cv.drawLine(cx + gap, cy, cx + arm, cy, pArm)
                cv.drawLine(cx - gap, cy, cx - arm, cy, pArm)
                cv.drawLine(cx, cy - gap, cx, cy - arm, pArm)
                cv.drawLine(cx, cy + gap, cx, cy + bottom, pArm)
                // Windage arms + top arm share the same hash positions
                for (wm in reticle.windageMarks) {
                    val d = wm.toFloat() * ppu
                    val h = if (wm >= reticle.postStart) longH else shortH
                    cv.drawLine(cx + d, cy - h, cx + d, cy + h, pArm)
                    cv.drawLine(cx - d, cy - h, cx - d, cy + h, pArm)
                    cv.drawLine(cx - h, cy - d, cx + h, cy - d, pArm)
                }
                for (hm in reticle.holdoverMarks) {
                    val d = hm.toFloat() * ppu
                    val long = hm == reticle.postStart || hm == reticle.holdoverMarks.last()
                    val h = if (long) longH else shortH
                    cv.drawLine(cx - h, cy + d, cx + h, cy + d, pArm)
                }
            }

            Ballistics.ReticleStyle.VORTEX_DEADHOLD_2A -> {
                // Vortex Illuminated Dead-Hold 2A BDC MOA (Crossfire HD 1-4x24, values at 4x):
                // center dot, open center (arms start majorSpacing out), windage hashes at
                // windageMarks, BDC hashes at holdoverMarks (all but the last), tapered thick
                // posts from postStart (left/right/top) and the last holdover mark (bottom).
                // Subtension sheet: 0.5 MOA lines, 1.5 MOA posts, 1.9 MOA windage hashes.
                val lineW    = (0.5f * ppu).coerceAtLeast(s.toFloat())
                val pArm     = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
                val pFill    = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
                val gap      = reticle.majorSpacing.toFloat() * ppu
                val hPost    = reticle.postStart.toFloat() * ppu
                val bPost    = (reticle.holdoverMarks.lastOrNull() ?: reticle.postStart).toFloat() * ppu
                val postHalf = 0.75f * ppu
                val taper    = 0.6f * ppu
                val edge     = r.toFloat() + s * 4f
                val windH    = 0.95f * ppu
                val bdcHW    = 1.0f * ppu

                cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f), pFill)
                cv.drawLine(cx + gap, cy, cx + hPost, cy, pArm)
                cv.drawLine(cx - gap, cy, cx - hPost, cy, pArm)
                cv.drawLine(cx, cy - gap, cx, cy - hPost, pArm)
                cv.drawLine(cx, cy + gap, cx, cy + bPost, pArm)
                for (wm in reticle.windageMarks) {
                    val d = wm.toFloat() * ppu
                    cv.drawLine(cx + d, cy - windH, cx + d, cy + windH, pArm)
                    cv.drawLine(cx - d, cy - windH, cx - d, cy + windH, pArm)
                }
                for (hm in reticle.holdoverMarks.dropLast(1)) {
                    val d = hm.toFloat() * ppu
                    cv.drawLine(cx - bdcHW, cy + d, cx + bdcHW, cy + d, pArm)
                }
                // Thick post along unit direction (ux, uy) from `start` px to the scope edge,
                // tapering from line width to full post width over `taper`.
                fun post(ux: Float, uy: Float, start: Float) {
                    val px = -uy; val py = ux
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx + ux * start - px * lineW / 2f, cy + uy * start - py * lineW / 2f)
                        lineTo(cx + ux * (start + taper) - px * postHalf, cy + uy * (start + taper) - py * postHalf)
                        lineTo(cx + ux * edge - px * postHalf, cy + uy * edge - py * postHalf)
                        lineTo(cx + ux * edge + px * postHalf, cy + uy * edge + py * postHalf)
                        lineTo(cx + ux * (start + taper) + px * postHalf, cy + uy * (start + taper) + py * postHalf)
                        lineTo(cx + ux * start + px * lineW / 2f, cy + uy * start + py * lineW / 2f)
                        close()
                    }, pFill)
                }
                post( 1f, 0f, hPost)
                post(-1f, 0f, hPost)
                post( 0f, -1f, hPost)
                post( 0f, 1f, bPost)
            }

            Ballistics.ReticleStyle.EOTECH_MD6 -> {
                // EOTech MD6 (Vudu 3-9x32 SFP, values at 9x): thin full crosshair, no
                // center dot. Each graduated arm: short hashes at odd multiples of
                // minorSpacing, long hashes every majorSpacing, 1-unit fine marks over
                // the last 4 units before a tapered thick post. H posts start at
                // postStart, the bottom post at 2 x postStart; top arm is plain.
                // Sell sheet EOTKC02 at 9x: 0.2 MOA line, 1/2 MOA short/long hash length,
                // post 0.75 MOA thick (measured from the sheet artwork).
                val lineW  = (0.2f * ppu).coerceAtLeast(s.toFloat())
                val pLineM = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }
                val pFill  = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
                val hPost  = reticle.postStart.toFloat()
                val vPost  = 2f * hPost
                val shortH = 0.5f * ppu
                val longH  = 1.0f * ppu
                val postHalf = 0.38f * ppu
                val edge   = r.toFloat() + s * 4f

                cv.drawLine(cx, cy - edge, cx, cy + vPost * ppu, pLineM)
                cv.drawLine(cx - hPost * ppu, cy, cx + hPost * ppu, cy, pLineM)

                // Hash marks along one arm out to `post` units; `mark(d, half)` draws one
                fun gradArm(post: Float, mark: (Float, Float) -> Unit) {
                    val major = reticle.majorSpacing.toFloat()
                    val minor = reticle.minorSpacing.toFloat()
                    var v = minor
                    while (v < post - 4f - 0.01f) {
                        val isLong = abs(v / major - mathRound(v / major)) < 0.01f
                        mark(v * ppu, if (isLong) longH else shortH)
                        v += minor
                    }
                    for (k in 1..4) mark((post - 5f + k) * ppu, shortH)
                    mark(post * ppu, longH)
                }
                for (sign in listOf(1f, -1f)) {
                    gradArm(hPost) { d, h -> cv.drawLine(cx + sign * d, cy - h, cx + sign * d, cy + h, pLineM) }
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx + sign * hPost * ppu, cy - lineW / 2f)
                        lineTo(cx + sign * (hPost + 1f) * ppu, cy - postHalf)
                        lineTo(cx + sign * edge, cy - postHalf)
                        lineTo(cx + sign * edge, cy + postHalf)
                        lineTo(cx + sign * (hPost + 1f) * ppu, cy + postHalf)
                        lineTo(cx + sign * hPost * ppu, cy + lineW / 2f)
                        close()
                    }, pFill)
                }
                gradArm(vPost) { d, h -> cv.drawLine(cx - h, cy + d, cx + h, cy + d, pLineM) }
                cv.drawPath(ChartPath().apply {
                    moveTo(cx - lineW / 2f, cy + vPost * ppu)
                    lineTo(cx - postHalf, cy + (vPost + 1f) * ppu)
                    lineTo(cx - postHalf, cy + edge)
                    lineTo(cx + postHalf, cy + edge)
                    lineTo(cx + postHalf, cy + (vPost + 1f) * ppu)
                    lineTo(cx + lineW / 2f, cy + vPost * ppu)
                    close()
                }, pFill)
            }

            Ballistics.ReticleStyle.EOTECH_MR5_TREE -> {
                // EOTech MR5 (MRAD), measured from EOTech's own vector artwork
                // (eotechinc.com/cdn/shop/files/EOTECH-Vudu-Reticle-MR5.svg) and the
                // Vudu 3-9x32 sell sheet (EOTKC02) reticle table. Same etched design on
                // the 4-12x36 FFP and the 3-9x32 SFP (calibrated at 9x):
                //  - 0.2 MRAD center dot, open center: every arm starts at 1 MRAD with a cap
                //  - 4-segment speed ring, radius 1.9, gaps of +-19 deg at the cardinals
                //  - H arms 1..8 MRAD: +-0.25 ticks every 1 (numbered 2..8), 0.15 half-MRAD
                //    ticks hanging below the line; tapered thick posts from 8 to ~9.1
                //    (0.5 half-height) with a thin cross tick at 10 MRAD
                //  - top stub 1..3 MRAD, capped at 1 and 3 with a tick at 2 (labelled "3")
                //  - below: no continuous line -- a T cap at 1, crosses at 2..7, a cap at 8,
                //    dots at every half MRAD between
                //  - dot tree: row 1 only +-2, row 2 +-1..2, rows 3-4 +-1..3, rows 5-8
                //    +-1..4, 1 MRAD pitch; rows 2..8 numbered one column past the last dot
                val majorPx = ppu   // 1 MRAD
                val postPx  = reticle.postStart.toFloat() * ppu
                val pThin = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pTick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
                val pNum  = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = majorPx * 0.48f
                    bold = true; textAlign = TextAlign.CENTER
                }
                val bigTick  = 0.25f * ppu
                val halfTick = 0.15f * ppu
                val capW     = 0.27f * ppu

                // Center dot (0.2 MRAD)
                cv.drawCircle(cx, cy, (0.1f * ppu).coerceAtLeast(s * 2f), pFill)

                // Speed ring: four arcs centered on the diagonals
                val ringR = 1.9f * ppu
                val pRing = ChartPaint().apply {
                    color = ChartColor.BLACK; style = PaintStyle.STROKE
                    strokeWidth = (0.2f * ppu).coerceAtLeast(s * 2f)
                }
                val oval = ChartRect(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
                for (q in 0..3) cv.drawArc(oval, 19f + 90f * q, 52f, false, pRing)

                // Horizontal arms with tapered outer posts and the 10-MRAD cross tick
                val taperEnd = postPx + 1.1f * ppu
                val postHalf = 0.5f * ppu
                for (sign in listOf(1f, -1f)) {
                    cv.drawLine(cx + sign * ppu, cy, cx + sign * postPx, cy, pThin)
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx + sign * postPx, cy - s * 0.5f)
                        lineTo(cx + sign * taperEnd, cy - postHalf)
                        lineTo(cx + sign * (r.toFloat() + s * 4f), cy - postHalf)
                        lineTo(cx + sign * (r.toFloat() + s * 4f), cy + postHalf)
                        lineTo(cx + sign * taperEnd, cy + postHalf)
                        lineTo(cx + sign * postPx, cy + s * 0.5f)
                        close()
                    }, pFill)
                    val x10 = cx + sign * 10f * ppu
                    cv.drawLine(x10, cy - 0.6f * ppu, x10, cy + 0.6f * ppu, pThin)
                    val hSteps = (reticle.postStart * 2).roundToInt()
                    for (h in 2..hSteps) {
                        val hx = cx + sign * h * 0.5f * ppu
                        if (h % 2 == 0) {
                            cv.drawLine(hx, cy - bigTick, hx, cy + bigTick, pTick)
                            if (h >= 4) cv.drawText((h / 2).toString(), hx,
                                cy - bigTick - majorPx * 0.08f, pNum)
                        } else {
                            cv.drawLine(hx, cy, hx, cy + halfTick, pThin)
                        }
                    }
                }

                // Top stub: 1..3 MRAD, caps at 1 and 3, tick at 2
                cv.drawLine(cx, cy - ppu, cx, cy - 3f * ppu, pThin)
                for (m in 1..3) cv.drawLine(cx - bigTick, cy - m * ppu, cx + bigTick, cy - m * ppu, pTick)
                cv.drawText("3", cx + bigTick + majorPx * 0.22f, cy - 3f * ppu + pNum.textSize * 0.35f, pNum)

                // Below center: T cap at 1, crosses at 2..7, cap at 8, half-MRAD dots
                val treeDepth = reticle.postStart.toInt()          // 8
                val crossV    = 0.22f * ppu
                val dotRad    = (0.06f * ppu).coerceAtLeast(s * 1.2f)
                cv.drawLine(cx - capW, cy + ppu, cx + capW, cy + ppu, pTick)
                cv.drawLine(cx, cy + ppu, cx, cy + ppu + crossV, pTick)
                for (m in 2 until treeDepth) {
                    val my = cy + m * ppu
                    cv.drawLine(cx - capW, my, cx + capW, my, pTick)
                    cv.drawLine(cx, my - crossV, cx, my + crossV, pTick)
                }
                val by = cy + treeDepth * ppu
                cv.drawLine(cx - capW, by, cx + capW, by, pTick)
                cv.drawLine(cx, by - crossV, cx, by, pTick)
                for (m in 1 until treeDepth) cv.drawCircle(cx, cy + (m + 0.5f) * ppu, dotRad, pFill)

                // Dot tree
                val treeDot = (0.06f * ppu).coerceAtLeast(s * 1.2f)
                for (row in 1..treeDepth) {
                    val ry = cy + row * ppu
                    val maxCol = when (row) { 1 -> 2; 2 -> 2; 3, 4 -> 3; else -> 4 }
                    val minCol = if (row == 1) 2 else 1
                    for (col in minCol..maxCol) {
                        cv.drawCircle(cx + col * ppu, ry, treeDot, pFill)
                        cv.drawCircle(cx - col * ppu, ry, treeDot, pFill)
                    }
                    if (row >= 2) {
                        val lx = (maxCol + 1) * ppu
                        val ly = ry + pNum.textSize * 0.35f
                        cv.drawText(row.toString(), cx + lx, ly, pNum)
                        cv.drawText(row.toString(), cx - lx, ly, pNum)
                    }
                }
            }

            Ballistics.ReticleStyle.VORTEX_EBR7C_MRAD_TREE,
            Ballistics.ReticleStyle.VORTEX_EBR7C_MOA_TREE ->
                drawEbr7c(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_EBR2C_MRAD_TREE,
            Ballistics.ReticleStyle.VORTEX_EBR2C_MOA_TREE ->
                drawEbr2c(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_VMR3 ->
                drawVmr3(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.LEUPOLD_DUPLEX ->
                drawLeupoldDuplex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.LEUPOLD_HUNT_PLEX ->
                drawLeupoldHuntPlex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.LEUPOLD_TRI_MOA ->
                drawLeupoldTriMoa(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.LEUPOLD_WIND_PLEX ->
                drawLeupoldWindPlex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_V_PLEX ->
                drawVortexVPlex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.LEUPOLD_TMR ->
                drawLeupoldTmr(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.LEUPOLD_BOONE_CROCKETT ->
                drawLeupoldBooneCrockett(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_EBR4 ->
                drawVortexEbr4(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_AR_BDC4 ->
                drawVortexArBdc4(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_EBR8 ->
                drawVortexEbr8(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_TRIANGLE_POST ->
                drawTrijiconTrianglePost(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_ACCUPOINT_DUPLEX ->
                drawTrijiconAccuPointCrosshair(cv, cx, cy, r.toFloat(), ppu, s, reticle, topPost = true)

            Ballistics.ReticleStyle.TRIJICON_ACCUPOINT_GERMAN4 ->
                drawTrijiconAccuPointCrosshair(cv, cx, cy, r.toFloat(), ppu, s, reticle, topPost = false)

            Ballistics.ReticleStyle.TRIJICON_ACOG_CROSSHAIR,
            Ballistics.ReticleStyle.TRIJICON_ACOG_CROSSHAIR_308 ->
                drawTrijiconAcogCrosshair(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_ACOG_HORSESHOE ->
                drawTrijiconAcogHorseshoe(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_VCOG_HORSESHOE ->
                drawTrijiconVcogHorseshoe(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_VCOG_SEGMENTED_CIRCLE ->
                drawTrijiconVcogSegmentedCircle(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_VCOG_CROSSHAIR ->
                drawTrijiconVcogCrosshair(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_VCOG16_SEGMENTED_CIRCLE ->
                drawTrijiconVcog16SegmentedCircle(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_CREDO_BDC_SEGMENTED_CIRCLE ->
                drawTrijiconCredoBdcSegmentedCircle(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON,
            Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_RCO_A4,
            Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_RCO_M4,
            Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_M193,
            Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON_308 ->
                drawTrijiconAcogChevron(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_ACOG_TA11_CROSSHAIR ->
                drawTrijiconAcogTa11Crosshair(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_ACOG_TA11_HORSESHOE ->
                drawTrijiconAcogTa11Horseshoe(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.EOTECH_HWS ->
                drawEotechHws(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_DEADHOLD_BDC ->
                drawVortexDeadHoldBdc(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIKON_BDC ->
                drawNikonBdc(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIKON_NIKOPLEX ->
                drawNikonNikoplex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.SB_P4FL ->
                drawSbP4fl(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.KAHLES_SKMR ->
                drawKahlesSkmr(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.SCR_MIL ->
                drawScrMil(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.BUSHNELL_DEPLOY_MOA ->
                drawBushnellDeployMoa(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ATHLON_APLR2 ->
                drawAthlonAplr2(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ATHLON_APMR ->
                drawAthlonApmr(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ATHLON_BDC600 ->
                drawAthlonBdc600(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.PA_ACSS_NOVA ->
                drawPaAcssNova(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ATHLON_APRS2 ->
                drawAthlonAprs(cv, cx, cy, r.toFloat(), ppu, s)

            Ballistics.ReticleStyle.ATHLON_APRS3 ->
                drawAthlonAprs(cv, cx, cy, r.toFloat(), ppu, s, rows = { if (it in 1..10) apmrRowHalfWidth(it) else 0 })

            Ballistics.ReticleStyle.ATHLON_APRS1 ->
                drawAthlonAprs(cv, cx, cy, r.toFloat(), ppu, s, rows = ::aprs6RowHalfWidth, postThick = 0.5f, everyRow = true)

            Ballistics.ReticleStyle.ATHLON_APRS6 ->
                drawAthlonMilLadder(cv, cx, cy, r.toFloat(), ppu, s, ATHLON_APRS6)

            Ballistics.ReticleStyle.ATHLON_APRS11 ->
                drawAthlonMilLadder(cv, cx, cy, r.toFloat(), ppu, s, ATHLON_APRS11)

            Ballistics.ReticleStyle.ATHLON_APRS13 ->
                drawAthlonMilLadder(cv, cx, cy, r.toFloat(), ppu, s, ATHLON_APRS13)

            Ballistics.ReticleStyle.ATHLON_APRS14 ->
                drawAthlonMilLadder(cv, cx, cy, r.toFloat(), ppu, s, ATHLON_APRS14)

            Ballistics.ReticleStyle.ATHLON_APRS10 ->
                drawAthlonAprs10(cv, cx, cy, r.toFloat(), ppu, s)

            Ballistics.ReticleStyle.ATHLON_APLR4 ->
                drawAthlonAplr4(cv, cx, cy, r.toFloat(), ppu, s, reticle, eleven = false)

            Ballistics.ReticleStyle.ATHLON_APLR11 ->
                drawAthlonAplr4(cv, cx, cy, r.toFloat(), ppu, s, reticle, eleven = true)

            Ballistics.ReticleStyle.ATHLON_APLR6 ->
                drawAthlonAplr6(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ATHLON_APLR2_MIL ->
                drawAthlonAplr2Mil(cv, cx, cy, r.toFloat(), ppu, s)

            Ballistics.ReticleStyle.PA_ACSS_GRIFFIN_X_MIL ->
                drawPaAcssGriffinXMil(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.PA_ACSS_RAPTOR ->
                drawPaAcssRaptor(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.PA_ACSS_RAPTOR_G2 ->
                drawPaAcssRaptorG2(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.PA_ACSS_GRIFFIN_MIL_G2 ->
                drawPaAcssGriffinMilG2(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIGHTFORCE_MIL_R ->
                drawNightforceMilR(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIGHTFORCE_MIL_XT ->
                drawNightforceMilXt(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIGHTFORCE_MIL_C ->
                drawNightforceMilC(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIGHTFORCE_MOAR ->
                drawNightforceMoar(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ZEISS_Z_PLEX ->
                drawZeissZPlex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ZEISS_60 ->
                drawZeiss60(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ZEISS_ZMOA1 ->
                drawZeissZmoa1(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.SIG_BDC6 ->
                drawSigBdc6(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.SIG_BALLISTIC_CIRCLE_DOT ->
                drawSigBallisticCircleDot(cv, cx, cy, ppu, s, reticle)

            // A plain dot sight: nothing but the dot, minorSpacing = its radius.
            Ballistics.ReticleStyle.RED_DOT ->
                cv.drawCircle(cx, cy, (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 1.2f),
                    ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL })

            Ballistics.ReticleStyle.BURRIS_BALLISTIC_PLEX ->
                drawBurrisBallisticPlex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.BURRIS_BALLISTIC_CQ ->
                drawBurrisBallisticCq(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_VMR1 ->
                drawVortexVmr1(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_VMR2 ->
                drawVortexVmr2(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_JM1_BDC ->
                drawVortexJm1(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_VMR4_MRAD_TREE -> {
                // Real VMR-4 MRAD reticle (Vortex manual M-00359-0): ladder crosshair with
                // DOTTED windage drop-lines hanging from each major tick (dots growing in
                // size with distance — not a dot-grid Christmas tree; that assumption from
                // an earlier session was wrong). Thick posts begin right after the last
                // labeled tick (postStart). Top arm length is an estimate — not clearly
                // legible in the source scan.
                val stepsPerMaj = (reticle.majorSpacing / reticle.minorSpacing).roundToInt()
                val minorPx     = (reticle.minorSpacing * ppu).toFloat()
                val majorPx     = (reticle.majorSpacing * ppu).toFloat()
                val postPx      = reticle.postStart.toFloat() * ppu
                val major       = reticle.majorSpacing.toFloat()
                val topArmMrad  = 4f   // estimate — see note above

                val pThick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 6f }
                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pTick  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = majorPx * 0.48f
                    bold = true; textAlign = TextAlign.CENTER
                }
                val pDot = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }

                cv.drawLine(cx - postPx, cy, cx + postPx, cy, pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pThick)
                cv.drawLine(cx + postPx, cy, cx + r.toFloat(), cy, pThick)
                cv.drawLine(cx, cy - topArmMrad * ppu, cx, cy, pThin)
                cv.drawLine(cx, cy, cx, cy + postPx, pThin)
                cv.drawLine(cx, cy + postPx, cx, cy + r.toFloat(), pThick)

                val majTickH  = majorPx * 0.45f
                val minTickH  = majorPx * 0.22f
                fun tickRow(axisIsY: Boolean, sign: Int, maxV: Float) {
                    var v = reticle.minorSpacing.toFloat()
                    while (v <= maxV + 0.001f) {
                        val isMaj = (mathRound(v / reticle.minorSpacing.toFloat()) % stepsPerMaj) == 0
                        val th = if (isMaj) majTickH else minTickH
                        val pos = v * ppu * sign
                        if (axisIsY) cv.drawLine(cx - th, cy + pos, cx + th, cy + pos, pTick)
                        else cv.drawLine(cx + pos, cy - th, cx + pos, cy + th, pTick)
                        if (isMaj) {
                            val label = mathRound(v).toString()
                            if (axisIsY) cv.drawText(label, cx + th + majorPx * 0.3f, cy + pos + pNum.textSize * 0.35f, pNum)
                            else { cv.drawText(label, cx + pos, cy - th - majorPx * 0.08f, pNum); cv.drawText(label, cx + pos, cy + th + pNum.textSize, pNum) }
                        }
                        v += reticle.minorSpacing.toFloat()
                    }
                }
                tickRow(false, 1, reticle.postStart.toFloat())
                tickRow(false, -1, reticle.postStart.toFloat())
                tickRow(true, -1, topArmMrad)
                tickRow(true, 1, reticle.postStart.toFloat())

                // Dotted windage drop-lines from each major tick, dots growing with depth
                val steps = mathRound(reticle.postStart.toFloat() / major)
                for (i in 1..steps) {
                    val gx = i * major * ppu
                    for (sign in listOf(1f, -1f)) {
                        var dv = reticle.minorSpacing.toFloat()
                        while (dv <= reticle.postStart.toFloat() + 0.001f) {
                            val frac = dv / reticle.postStart.toFloat()
                            val dotRad = (majorPx * (0.05f + 0.10f * frac)).coerceAtLeast(s * 1.5f)
                            cv.drawCircle(cx + sign * gx, cy + dv * ppu, dotRad, pDot)
                            dv += reticle.minorSpacing.toFloat()
                        }
                    }
                }
            }

            Ballistics.ReticleStyle.VORTEX_VMR4_MOA_TREE -> {
                // Real VMR-4 MOA reticle (Vortex manual M-00358-0): ladder crosshair with
                // DOTTED windage drop-lines hanging from each major tick (dots growing in
                // size with distance — not a dot-grid Christmas tree; that assumption from
                // an earlier session was wrong, same fix as the MRAD variant). Thick posts
                // begin right after the last labeled tick (postStart = 24). Top arm length
                // is an estimate — not clearly legible in the source scan.
                val stepsPerMaj = (reticle.majorSpacing / reticle.minorSpacing).roundToInt()
                val majorPx     = (reticle.majorSpacing * ppu).toFloat()
                val postPx      = reticle.postStart.toFloat() * ppu
                val major       = reticle.majorSpacing.toFloat()
                val topArmMoa   = 8f   // estimate — see note above

                val pThick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 6f }
                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pTick  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = majorPx * 0.55f
                    bold = true; textAlign = TextAlign.CENTER
                }
                val pDot = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }

                cv.drawLine(cx - postPx, cy, cx + postPx, cy, pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pThick)
                cv.drawLine(cx + postPx, cy, cx + r.toFloat(), cy, pThick)
                cv.drawLine(cx, cy - topArmMoa * ppu, cx, cy, pThin)
                cv.drawLine(cx, cy, cx, cy + postPx, pThin)
                cv.drawLine(cx, cy + postPx, cx, cy + r.toFloat(), pThick)

                val majTickH  = majorPx * 0.45f
                val minTickH  = majorPx * 0.22f
                fun tickRow(axisIsY: Boolean, sign: Int, maxV: Float) {
                    var v = reticle.minorSpacing.toFloat()
                    while (v <= maxV + 0.001f) {
                        val isMaj = (mathRound(v / reticle.minorSpacing.toFloat()) % stepsPerMaj) == 0
                        val th = if (isMaj) majTickH else minTickH
                        val pos = v * ppu * sign
                        if (axisIsY) cv.drawLine(cx - th, cy + pos, cx + th, cy + pos, pTick)
                        else cv.drawLine(cx + pos, cy - th, cx + pos, cy + th, pTick)
                        if (isMaj) {
                            val label = mathRound(v).toString()
                            if (axisIsY) cv.drawText(label, cx + th + majorPx * 0.3f, cy + pos + pNum.textSize * 0.35f, pNum)
                            else { cv.drawText(label, cx + pos, cy - th - majorPx * 0.08f, pNum); cv.drawText(label, cx + pos, cy + th + pNum.textSize, pNum) }
                        }
                        v += reticle.minorSpacing.toFloat()
                    }
                }
                tickRow(false, 1, reticle.postStart.toFloat())
                tickRow(false, -1, reticle.postStart.toFloat())
                tickRow(true, -1, topArmMoa)
                tickRow(true, 1, reticle.postStart.toFloat())

                // Dotted windage drop-lines from each major tick, dots growing with depth
                val steps = mathRound(reticle.postStart.toFloat() / major)
                for (i in 1..steps) {
                    val gx = i * major * ppu
                    for (sign in listOf(1f, -1f)) {
                        var dv = reticle.minorSpacing.toFloat()
                        while (dv <= reticle.postStart.toFloat() + 0.001f) {
                            val frac = dv / reticle.postStart.toFloat()
                            val dotRad = (majorPx * (0.05f + 0.10f * frac)).coerceAtLeast(s * 1.5f)
                            cv.drawCircle(cx + sign * gx, cy + dv * ppu, dotRad, pDot)
                            dv += reticle.minorSpacing.toFloat()
                        }
                    }
                }
            }

            Ballistics.ReticleStyle.PA_ACSS_CQB_M5 -> {
                // Primary Arms ACSS CQB-M5 5.56/.308/5.45 (GLx 2X Prism). No crosshair at all:
                // a thick horseshoe centered on the chevron tip and open over the bottom 90°
                // (ends cut radially at 45° below horizontal), a solid ∧ chevron whose tip is
                // the zero, two BDC dots below it (400/500 yd; diameters range a 6" target at
                // those distances) and, well below the horseshoe, the plain ranging bars.
                val pFill = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val ringR = reticle.majorSpacing.toFloat() * ppu
                cv.drawArc(ChartRect(cx - ringR, cy - ringR, cx + ringR, cy + ringR), 135f, 270f, false,
                    ChartPaint().apply {
                        style = PaintStyle.STROKE; color = ChartColor.BLACK
                        strokeWidth = (PA_CQB_M5_RING_THICK * ppu).coerceAtLeast(s * 2f)
                    })

                // Chevron: tip at center, outer corners at (±hw, hw), leg bottoms' inner corners
                // at (±legHW, leg), inner apex at notch.
                val hw    = reticle.minorSpacing.toFloat() * ppu
                val leg   = PA_CQB_M5_CHEV_LEG * ppu
                val legHW = PA_CQB_M5_CHEV_LEG_HW * ppu
                cv.drawPath(ChartPath().apply {
                    moveTo(cx, cy)
                    lineTo(cx + hw, cy + hw)
                    lineTo(cx + legHW, cy + leg)
                    lineTo(cx, cy + PA_CQB_M5_CHEV_NOTCH * ppu)
                    lineTo(cx - legHW, cy + leg)
                    lineTo(cx - hw, cy + hw)
                    close()
                }, pFill)

                reticle.holdoverMarks.forEachIndexed { i, h ->
                    val dotR = (reticle.windageMarks.getOrNull(i) ?: 0.6).toFloat() * ppu
                    cv.drawCircle(cx, cy + h.toFloat() * ppu, dotR.coerceAtLeast(s * 1.5f), pFill)
                }

                val barHT = (PA_CQB_M5_BAR_THICK * ppu / 2f).coerceAtLeast(s * 0.75f)
                for ((depth, barHW) in PA_CQB_M5_BARS) {
                    val by = cy + depth * ppu
                    cv.drawRect(cx - barHW * ppu, by - barHT, cx + barHW * ppu, by + barHT, pFill)
                }
            }

            Ballistics.ReticleStyle.ACOG_CHEVRON -> {
                // majorSpacing = 2.77: chevron base half-width (MOA) — 19" at 300m
                // minorSpacing = 3.5:  chevron depth tip-to-base (MOA)
                // holdoverMarks: BDC stadia depths below tip (MOA) for 400–800m
                val chevHW = reticle.majorSpacing.toFloat() * ppu   // chevron base half-width
                val chevH  = reticle.minorSpacing.toFloat() * ppu   // chevron tip-to-base depth
                val baseY  = cy + chevH                              // y of chevron base
                // Stadia half-widths for 400–800m (19" ranging, scale = 300m/range)
                val stadiaHW = floatArrayOf(2.08f, 1.66f, 1.39f, 1.19f, 1.04f)
                val pChev = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 3f; strokeCap = StrokeCap.ROUND }
                val pSta  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }
                // Thin vertical post above chevron tip (to scope top)
                cv.drawLine(cx, sectionTop, cx, cy, pLine)
                // Chevron arms: tip at (cx, cy), open downward
                cv.drawLine(cx, cy, cx - chevHW, baseY, pChev)
                cv.drawLine(cx, cy, cx + chevHW, baseY, pChev)
                // Vertical BDC stadia arm from chevron base to scope bottom
                cv.drawLine(cx, baseY, cx, sectionTop + sectionH, pLine)
                // BDC stadia marks (widths decrease with distance — ranging feature)
                reticle.holdoverMarks.forEachIndexed { idx, h ->
                    val hy = cy + h.toFloat() * ppu
                    val hw = if (idx < stadiaHW.size) stadiaHW[idx] * ppu else 1.0f * ppu
                    cv.drawLine(cx - hw, hy, cx + hw, hy, pSta)
                }
            }

            Ballistics.ReticleStyle.ACOG_DONUT -> {
                // majorSpacing = 2.0: donut ring radius (MOA)
                // minorSpacing = 0.3: center dot radius (MOA)
                // holdoverMarks: BDC stadia depths below center (MOA) for 400–800m
                val ringR  = reticle.majorSpacing.toFloat() * ppu
                val dotR   = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f)
                val stadiaHW = floatArrayOf(2.08f, 1.66f, 1.39f, 1.19f, 1.04f)
                val pRing  = ChartPaint().apply { style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 2f }
                val pFill  = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                val pSta   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }
                // Thin vertical crosshair above and below ring
                cv.drawLine(cx, sectionTop, cx, cy - ringR, pLine)
                cv.drawLine(cx, cy + ringR, cx, sectionTop + sectionH, pLine)
                // Donut ring and center dot
                cv.drawCircle(cx, cy, ringR, pRing)
                cv.drawCircle(cx, cy, dotR, pFill)
                // BDC stadia (widths narrow with distance — 19" ranging)
                reticle.holdoverMarks.forEachIndexed { idx, h ->
                    val hy = cy + h.toFloat() * ppu
                    val hw = if (idx < stadiaHW.size) stadiaHW[idx] * ppu else 1.0f * ppu
                    cv.drawLine(cx - hw, hy, cx + hw, hy, pSta)
                }
            }

            Ballistics.ReticleStyle.CHEVRON_BDC -> {
                // UUQ Ranger ER Arrow BDC: separated sidebars, red arrow, and lower BDC ladder.
                // windageMarks: [innerEdge, interiorTick..., outerEdge] for H arm segments each side
                // holdoverMarks: labeled BDC tick positions (MOA below center); etched as numbers in glass
                val chevHW   = reticle.majorSpacing.toFloat() * ppu
                val chevH    = reticle.minorSpacing.toFloat() * ppu
                val tipY     = cy - chevH
                val baseY    = cy + ppu * 0.15f
                val stemTop  = cy + ppu * 0.55f
                val armTHH   = ppu * 0.48f
                val armSHH   = ppu * 0.28f
                val bdcMHW   = ppu * 0.58f
                val bdcMinHW = ppu * 0.42f
                val pChev   = ChartPaint().apply {
                    color = ChartColor.rgb(225, 35, 35)
                    strokeWidth = (s * 2.2f).coerceAtLeast(ppu * 0.10f)
                    strokeCap = StrokeCap.SQUARE
                    strokeJoin = StrokeJoin.MITER
                }
                val pArm    = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.4f }
                val pPost   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.35f }
                val pLbl    = ChartPaint().apply {
                    color = ChartColor.BLACK
                    textSize = (ppu * 0.58f).coerceAtLeast(s * 5f)
                    textAlign = TextAlign.LEFT
                }
                // Two separate H arm segments with no line through the arrow.
                if (reticle.windageMarks.size >= 2) {
                    val innerMoa = reticle.windageMarks.first().toFloat()
                    val outerMoa = reticle.windageMarks.last().toFloat()
                    for (sign in listOf(1f, -1f)) {
                        cv.drawLine(cx + sign * innerMoa * ppu, cy, cx + sign * outerMoa * ppu, cy, pArm)
                        reticle.windageMarks.forEachIndexed { idx, wm ->
                            val wx = cx + sign * wm.toFloat() * ppu
                            val halfH = if (idx == 0 || idx == 2) armTHH else armSHH
                            cv.drawLine(wx, cy - halfH, wx, cy + halfH, pArm)
                        }
                    }
                }

                // BDC stem starts below the red arrow. The visible ladder begins at 4 MOA.
                val maxTick = 11
                cv.drawLine(cx, stemTop, cx, cy + maxTick * ppu, pPost)
                val labelSet = reticle.holdoverMarks.map { it.toInt() }.toHashSet()
                for (i in 4..maxTick) {
                    val ty = cy + i * ppu
                    val hw = if (i in labelSet) bdcMHW else bdcMinHW
                    cv.drawLine(cx - hw, ty, cx + hw, ty, pPost)
                    if (i in labelSet) cv.drawText(i.toString(), cx + bdcMHW + s * 2f, ty + pLbl.textSize * 0.35f, pLbl)
                }

                // Red arrow/chevron above the stem, open at the bottom.
                cv.drawLine(cx, tipY, cx - chevHW, baseY, pChev)
                cv.drawLine(cx, tipY, cx + chevHW, baseY, pChev)
            }

            Ballistics.ReticleStyle.LEAD_RINGS -> {
                // holdoverMarks: ring radii in MOA for each lead ring (10/20/30/40 mph, or custom)
                // majorSpacing: mph per ring step — used to generate "N mph" labels (10 = 10/20/30/40)
                val pRing = ChartPaint().apply {
                    style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 2f
                }
                val pLbl = ChartPaint().apply {
                    color = ChartColor.BLACK
                    textSize = (ppu * 8f).coerceAtLeast(s * 5f).coerceAtMost(ppu * 18f)
                    textAlign = TextAlign.LEFT
                }
                val mphStep = reticle.majorSpacing.toInt().coerceAtLeast(1)
                // Thin full crosshair
                cv.drawLine(cx - r.toFloat(), cy, cx + r.toFloat(), cy, pLine)
                cv.drawLine(cx, sectionTop, cx, sectionTop + sectionH, pLine)
                // Concentric lead rings with speed labels at top-right of each ring
                reticle.holdoverMarks.forEachIndexed { idx, rm ->
                    val rr = rm.toFloat() * ppu
                    cv.drawCircle(cx, cy, rr, pRing)
                    val mph = (idx + 1) * mphStep
                    val lx = cx + rr * 0.707f + s * 2f
                    val ly = cy - rr * 0.707f - s * 2f
                    cv.drawText("$mph mph", lx, ly, pLbl)
                }
            }

            Ballistics.ReticleStyle.SPIDER_SIGHT -> {
                // majorSpacing = outer ring radius (MOA)
                // minorSpacing = center ring radius (MOA)
                // windageMarks[0] = bead position on all 4 spokes (MOA from center)
                val outerR  = reticle.majorSpacing.toFloat() * ppu
                val innerR  = reticle.minorSpacing.toFloat() * ppu
                val beadR   = (ppu * 4f).coerceAtLeast(s * 2.5f)
                val tickLen = outerR * 0.09f
                val diagonal = 0.70711f   // cos/sin(45°)
                val pOuter  = ChartPaint().apply { style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 4f }
                val pInner  = ChartPaint().apply { style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s * 2f }
                val pSpoke  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }
                val pBead   = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                // Outer ring (outside clip so it's always fully visible)
                cv.drawCircle(cx, cy, outerR, pOuter)
                // 4 diagonal tick marks at 45°/135°/225°/315° (pointing inward)
                for (dx in listOf(diagonal, -diagonal)) {
                    for (dy in listOf(diagonal, -diagonal)) {
                        cv.drawLine(cx + dx * outerR, cy + dy * outerR,
                                    cx + dx * (outerR - tickLen), cy + dy * (outerR - tickLen), pSpoke)
                    }
                }
                // 4 crosshair spokes from inner ring to outer ring
                cv.drawLine(cx + innerR, cy, cx + outerR, cy, pSpoke)
                cv.drawLine(cx - innerR, cy, cx - outerR, cy, pSpoke)
                cv.drawLine(cx, cy - innerR, cx, cy - outerR, pSpoke)
                cv.drawLine(cx, cy + innerR, cx, cy + outerR, pSpoke)
                // Center ring
                cv.drawCircle(cx, cy, innerR, pInner)
                // Beads on all 4 spokes at windageMarks[0] radius
                if (reticle.windageMarks.isNotEmpty()) {
                    val br = reticle.windageMarks[0].toFloat() * ppu
                    cv.drawCircle(cx + br, cy, beadR, pBead)
                    cv.drawCircle(cx - br, cy, beadR, pBead)
                    cv.drawCircle(cx, cy - br, beadR, pBead)
                    cv.drawCircle(cx, cy + br, beadR, pBead)
                }
            }

            Ballistics.ReticleStyle.SIG_FL4 -> {
                // SIG manual p.17: dimensions are MOA at max magnification unless marked degrees.
                // Open outlines/arcs in the source diagram are measurement callouts, not reticle lines.
                val crossW    = (0.25f * ppu).coerceAtLeast(s.toFloat())
                val lineW     = (0.45f * ppu).coerceAtLeast(s * 1.25f)
                val markerHW  = 0.75f * ppu
                val bdcStart  = 1.59f * ppu
                val triLen    = 0.75f * ppu
                val triHH     = 0.38f * ppu
                val lowerTip  = cy + 5.73f * ppu
                val lowerEnd  = cy + 20.22f * ppu
                val horizontalTriangles = listOf(3.13f, 5.95f)
                val horizontalHashes = listOf(9.37f, 13.48f)
                val bdcRows = listOf(2.86f, 3.44f, 4.30f, 5.73f)
                val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
                val pCross = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = crossW }
                val pRow  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = lineW }

                cv.drawLine(cx - r.toFloat(), cy, cx + r.toFloat(), cy, pCross)
                cv.drawLine(cx, cy - r.toFloat(), cx, cy + lowerTip, pCross)

                // Two filled horizontal reference triangles per side.
                for (triMoa in horizontalTriangles) {
                    val tx = triMoa * ppu
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx - tx + triLen * 0.5f, cy)
                        lineTo(cx - tx - triLen * 0.5f, cy - triHH)
                        lineTo(cx - tx - triLen * 0.5f, cy + triHH)
                        close()
                    }, pFill)
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx + tx - triLen * 0.5f, cy)
                        lineTo(cx + tx + triLen * 0.5f, cy - triHH)
                        lineTo(cx + tx + triLen * 0.5f, cy + triHH)
                        close()
                    }, pFill)
                }

                // One outer horizontal hash per side; other nearby lines in the manual are dimension leaders.
                for (hashMoa in horizontalHashes) {
                    val wx = hashMoa * ppu
                    cv.drawLine(cx + wx, cy - markerHW, cx + wx, cy + markerHW, pRow)
                    cv.drawLine(cx - wx, cy - markerHW, cx - wx, cy + markerHW, pRow)
                }

                for (yMoa in bdcRows) {
                    val hy = cy + yMoa * ppu
                    cv.drawLine(cx - markerHW, hy, cx + markerHW, hy, pRow)
                }
                cv.drawLine(cx, cy + bdcStart, cx, lowerTip, pCross)

                val lowerH = lowerEnd - lowerTip
                val lowerHalf = kotlin.math.tan(7.5 * (PI / 180.0)).toFloat() * lowerH
                cv.drawPath(ChartPath().apply {
                    moveTo(cx, lowerTip)
                    lineTo(cx - lowerHalf, lowerEnd)
                    lineTo(cx + lowerHalf, lowerEnd)
                    close()
                }, pFill)
            }

            Ballistics.ReticleStyle.RING_BDC -> {
                // Ring drawn outside clip; inside: full crosshair, center circle,
                // lead tick marks on H arm, fine BDC ticks, tapered thick post below postStart
                val cRingR = (reticle.minorSpacing.toFloat() * ppu).coerceAtLeast(s * 2f)
                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pMed   = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2f }
                val pPost  = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }

                // Full thin crosshair
                cv.drawLine(cx, cy - r.toFloat(), cx, cy + r.toFloat(), pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx + r.toFloat(), cy, pThin)

                // Small center circle (open)
                cv.drawCircle(cx, cy, cRingR, ChartPaint().apply {
                    style = PaintStyle.STROKE; color = ChartColor.BLACK; strokeWidth = s.toFloat()
                })

                // Lead/moving-target tick marks on H arm
                val leadHW = ppu * 0.65f
                for (wm in reticle.windageMarks) {
                    val wx = wm.toFloat() * ppu
                    cv.drawLine(cx + wx, cy - leadHW, cx + wx, cy + leadHW, pMed)
                    cv.drawLine(cx - wx, cy - leadHW, cx - wx, cy + leadHW, pMed)
                }

                // Fine BDC ticks (0.8 MOA half-width each side)
                val fineHW = 0.8f * ppu
                for (h in reticle.holdoverMarks) {
                    val hy = cy + h.toFloat() * ppu
                    cv.drawLine(cx - fineHW, hy, cx + fineHW, hy, pMed)
                }

                // Tapered thick post: 4.5 MOA half-width at postStart, 8.9 MOA at scope edge
                if (reticle.postStart > 0.0) {
                    val postY  = cy + reticle.postStart.toFloat() * ppu
                    val topHW  = 4.5f * ppu
                    val botHW  = 8.9f * ppu
                    val edgeY  = cy + r.toFloat()
                    cv.drawPath(ChartPath().apply {
                        moveTo(cx - topHW, postY)
                        lineTo(cx + topHW, postY)
                        lineTo(cx + botHW, edgeY)
                        lineTo(cx - botHW, edgeY)
                        close()
                    }, pPost)
                }
            }

            Ballistics.ReticleStyle.SIG_MRAD_MILLING -> {
                // SIG Tango-MSR MRAD Milling 2.0: fine ladder crosshair (numbered every
                // 2 MRAD), short 4-MRAD top post, thick outer posts beyond postStart, and
                // thin vertical drop-lines hanging straight down from each major windage
                // tick (no horizontal rungs — verified against manual diagram, not a mesh).
                // Source: TANGO-MSR Operator's Manual p.28.
                val minor      = reticle.minorSpacing.toFloat()   // 0.2 MRAD
                val major      = reticle.majorSpacing.toFloat()   // 2 MRAD
                val postPx     = reticle.postStart.toFloat() * ppu
                val topArmMrad = major * 2f                       // short top post, 4 MRAD

                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pMaj2  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pThick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 6f }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = ppu * major * 0.30f
                    bold = true; textAlign = TextAlign.CENTER
                }

                // Thin crosshair core + thick outer posts (H) and bottom post (V)
                cv.drawLine(cx - postPx, cy, cx + postPx, cy, pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pThick)
                cv.drawLine(cx + postPx, cy, cx + r.toFloat(), cy, pThick)
                cv.drawLine(cx, cy - topArmMrad * ppu, cx, cy, pThin)
                cv.drawLine(cx, cy, cx, cy + postPx, pThin)
                cv.drawLine(cx, cy + postPx, cx, cy + r.toFloat(), pThick)

                // Fine ladder ticks every minorSpacing, longer + numbered every majorSpacing
                fun tickRow(axisIsY: Boolean, sign: Int, maxMrad: Float) {
                    var v = minor
                    while (v <= maxMrad + 0.001f) {
                        val isMaj = (mathRound(v / minor) % mathRound(major / minor)) == 0
                        val len = if (isMaj) ppu * major * 0.14f else ppu * major * 0.07f
                        val pos = v * ppu * sign
                        val paint = if (isMaj) pMaj2 else pThin
                        if (axisIsY) cv.drawLine(cx - len, cy + pos, cx + len, cy + pos, paint)
                        else cv.drawLine(cx + pos, cy - len, cx + pos, cy + len, paint)
                        if (isMaj) {
                            val label = mathRound(v).toString()
                            if (axisIsY) cv.drawText(label, cx - len - ppu * major * 0.28f, cy + pos + ppu * major * 0.10f, pNum)
                            else cv.drawText(label, cx + pos, cy - len - ppu * major * 0.10f, pNum)
                        }
                        v += minor
                    }
                }
                tickRow(false,  1, reticle.postStart.toFloat())
                tickRow(false, -1, reticle.postStart.toFloat())
                tickRow(true,  -1, topArmMrad)
                tickRow(true,   1, reticle.postStart.toFloat())

                // Thin vertical drop-lines from each major windage tick, straight down
                // to the same depth as the elevation post — no horizontal connectors.
                val steps = mathRound(reticle.postStart.toFloat() / major)
                for (i in 1..steps) {
                    val gx = i * major * ppu
                    cv.drawLine(cx + gx, cy, cx + gx, cy + postPx, pThin)
                    cv.drawLine(cx - gx, cy, cx - gx, cy + postPx, pThin)
                }
            }

            Ballistics.ReticleStyle.SIG_MOA_MILLING -> {
                // SIG Tango-MSR MOA Milling 2.0: plain 4-way ladder/comb crosshair,
                // numbered every 2 MOA, no drop-lines or mesh (distinct from the MRAD
                // version). Top post is short (10 MOA); bottom post is long (32 MOA);
                // thick outer posts beyond ±30 MOA horizontally / 32 MOA below center.
                // Source: TANGO-MSR Operator's Manual p.30.
                val minor     = reticle.minorSpacing.toFloat()   // 0.5 MOA
                val major     = reticle.majorSpacing.toFloat()   // 2 MOA
                val postPx    = reticle.postStart.toFloat() * ppu  // ±30 MOA H thick-post threshold
                val topArmMoa = 10f                                // hardcoded from manual diagram
                val botDepth  = 32f                                // hardcoded from manual diagram
                val botPx     = botDepth * ppu

                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pMaj2  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 2.5f }
                val pThick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 6f }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = ppu * major * 0.55f
                    bold = true; textAlign = TextAlign.CENTER
                }

                cv.drawLine(cx - postPx, cy, cx + postPx, cy, pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pThick)
                cv.drawLine(cx + postPx, cy, cx + r.toFloat(), cy, pThick)
                cv.drawLine(cx, cy - topArmMoa * ppu, cx, cy, pThin)
                cv.drawLine(cx, cy, cx, cy + botPx, pThin)
                cv.drawLine(cx, cy + botPx, cx, cy + r.toFloat(), pThick)

                fun tickRow(axisIsY: Boolean, sign: Int, maxMoa: Float) {
                    var v = minor
                    while (v <= maxMoa + 0.001f) {
                        val isMaj = (mathRound(v / minor) % mathRound(major / minor)) == 0
                        val len = if (isMaj) ppu * major * 0.55f else ppu * major * 0.30f
                        val pos = v * ppu * sign
                        val paint = if (isMaj) pMaj2 else pThin
                        if (axisIsY) cv.drawLine(cx - len, cy + pos, cx + len, cy + pos, paint)
                        else cv.drawLine(cx + pos, cy - len, cx + pos, cy + len, paint)
                        if (isMaj) {
                            val label = mathRound(v).toString()
                            if (axisIsY) cv.drawText(label, cx - len - ppu * major * 0.32f, cy + pos + ppu * major * 0.16f, pNum)
                            else cv.drawText(label, cx + pos, cy - len - ppu * major * 0.16f, pNum)
                        }
                        v += minor
                    }
                }
                tickRow(false,  1, reticle.postStart.toFloat())
                tickRow(false, -1, reticle.postStart.toFloat())
                tickRow(true,  -1, topArmMoa)
                tickRow(true,   1, botDepth)
            }

            else -> {
                // Hash / Dot / Christmas tree
                cv.drawLine(cx, sectionTop, cx, sectionTop + sectionH, pLine)
                cv.drawLine(cx - r.toFloat(), cy, cx + r.toFloat(), cy, pLine)

                val stepSz        = if (reticle.minorSpacing > 0) reticle.minorSpacing else reticle.majorSpacing
                val stepsPerMajor = if (reticle.minorSpacing > 0) (reticle.majorSpacing / reticle.minorSpacing).roundToInt() else 1
                val stepCount     = (reticle.vertExtent / stepSz).roundToInt()
                val pMin = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }

                for (i in 1..stepCount) {
                    val isMaj = i % stepsPerMajor == 0
                    val hw    = if (isMaj) r * 0.44f else r * 0.22f
                    val paint = if (isMaj) pMaj else pMin
                    for (sign in listOf(1f, -1f)) {
                        val y = cy + sign * i * stepSz.toFloat() * ppu
                        when (reticle.style) {
                            Ballistics.ReticleStyle.DOT ->
                                if (isMaj) cv.drawCircle(cx, y,
                                    (ppu * stepSz * 0.28f).toFloat().coerceAtLeast(s * 2f), pDot)
                            Ballistics.ReticleStyle.HASH ->
                                cv.drawLine(cx - hw, y, cx + hw, y, paint)
                            Ballistics.ReticleStyle.CHRISTMAS_TREE -> {
                                val extra = if (sign > 0) i * stepSz.toFloat() * ppu * 0.20f else 0f
                                cv.drawLine(cx - hw - extra, y, cx + hw + extra, y, paint)
                            }
                        }
                    }
                }
            }
        }

        // Colored trajectory hash marks on the vertical stadia — drawn inside the circle
        // so they appear as horizontal tick marks crossing the crosshair at each holdover position
        val dotR = (r * 0.045f).coerceAtLeast(s * 3f)
        for (c in callouts) {
            cv.drawCircle(c.x, c.y, dotR,
                ChartPaint().apply { style = PaintStyle.FILL; this.color = c.color })
        }
    }

    // ---- colored leader lines + labels (outside circle) ----
    val lineStartX = cx + r + s * 10f
    val textX      = w * 0.65f
    for (c in callouts) {
        cv.drawLine(lineStartX, c.y, textX - s * 6f, c.y, ChartPaint(antiAlias = false).apply {
            this.color = c.color; strokeWidth = s * 1.5f
            dash = floatArrayOf(s * 5f, s * 3f)
        })
        cv.drawText(c.label, textX, c.y + bsz * 0.33f,
            ChartPaint().apply {
                this.color = c.color; textSize = bsz * 0.80f; bold = true
            })
    }
}

/**
 * Renders just the reticle illustration for on-screen display (2× scale, 1100×560 px).
 * [newCanvas] is called once with the image size and must return a canvas over a fresh
 * image of that size; the caller owns the image.
 */
fun renderReticle(
    newCanvas: (width: Int, height: Int) -> ChartCanvas,
    result: Ballistics.MpbrResult,
    reticle: Ballistics.ReticlePreset,
    targetOnlyRow: Ballistics.TrajectoryRow? = null,
    magFactor: Double = 1.0,
    rangeColors: Map<Int, Int>? = null
) {
    val w   = 1100
    val g   = SCREEN_RETICLE
    val cv  = newCanvas(w, g.sectionH)
    cv.drawColor(ChartColor.WHITE)
    drawReticleSection(cv, w, result, reticle, 0f, g.sectionH.toFloat(), g.bsz, g.s, targetOnlyRow, magFactor,
        rangeColors = rangeColors ?: dopeChartRangeColors(result, reticle, magFactor))
}

/**
 * Splits [text] into lines no wider than [maxW]: first at "  |  " field separators,
 * then at spaces, and as a last resort mid-word. Blank input yields one empty line.
 */
private fun wrapText(text: String, maxW: Float, width: (String) -> Float): List<String> {
    if (width(text) <= maxW) return listOf(text)
    fun greedy(tokens: List<String>, sep: String, breakToken: (String) -> List<String>): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        for (tok in tokens) {
            val joined = if (cur.isEmpty()) tok else cur + sep + tok
            when {
                width(joined) <= maxW -> cur = joined
                width(tok) <= maxW -> { if (cur.isNotEmpty()) out += cur; cur = tok }
                else -> {
                    if (cur.isNotEmpty()) out += cur
                    val pieces = breakToken(tok)
                    out += pieces.dropLast(1)
                    cur = pieces.last()
                }
            }
        }
        out += cur
        return out
    }
    fun chars(word: String): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        for (ch in word) {
            if (cur.isNotEmpty() && width(cur + ch) > maxW) { out += cur; cur = "" }
            cur += ch
        }
        return out + cur
    }
    fun words(seg: String) = greedy(seg.split(' ').filter { it.isNotEmpty() }.ifEmpty { listOf("") }, " ", ::chars)
    return greedy(text.split("  |  "), "  |  ", ::words)
}

/**
 * Renders a DOPE card, 1200 px wide (3× scale so text is sharp when viewed or printed).
 * Height depends on content (long header lines and notes wrap), so [newCanvas] is called
 * twice: first at 1×1 purely to measure text, then with the final size; the last canvas
 * requested is the image. [dateText] is the "Date:" header
 * value (formatted by the caller, since common code has no date formatting).
 */
fun renderDopeChart(
    newCanvas: (width: Int, height: Int) -> ChartCanvas,
    dateText: String,
    result: Ballistics.MpbrResult,
    ammoLabel: String,
    altFt: Double,
    tempF: Double,
    rhPct: Double,
    windMph: Double,
    vitalZoneIn: Double,
    showEnergy: Boolean,
    showDrift: Boolean,
    reticle: Ballistics.ReticlePreset? = null,
    cardTitle: String = "MPBR DOPE CARD",
    metricMode: Boolean = false,
    notes: String = "",
    magFactor: Double = 1.0,
    headwindMph: Double = 0.0,
    rangeColors: Map<Int, Int>? = null
) {
    val s   = DOPE_RETICLE.s
    val w   = 400 * s
    val pad = 14 * s
    val tsz = 18f * s
    val bsz = DOPE_RETICLE.bsz
    val lnH = (bsz + 12).toInt()
    val rwH = (bsz + 16).toInt()

    // Wind description: crosswind and headwind/tailwind are independent inputs,
    // so name each component present; "calm" only when both are zero.
    fun windLabel(fmt: (Double) -> String): String {
        val parts = buildList {
            if (windMph != 0.0) add("${fmt(windMph)} cross")  // sign preserved: + is L→R
            if (headwindMph > 0.0) add("${fmt(headwindMph)} head")
            if (headwindMph < 0.0) add("${fmt(-headwindMph)} tail")
        }
        return if (parts.isEmpty()) "calm" else parts.joinToString(", ")
    }
    val info = if (metricMode) {
        val windStr = windLabel { "%.0f km/h".fmt(it * Units.MPH_TO_KMH) }
        listOf(
            ammoLabel,
            "Near Zero: %.0f m  |  Far Zero: %.0f m  |  MPBR: %.0f m"
                .fmt(result.nearZeroYards * Units.YD_TO_M, result.farZeroYards * Units.YD_TO_M, result.mpbrYards * Units.YD_TO_M),
            "Max Ordinate: %.2f cm @ %.0f m  |  Bore Angle: %.2f MOA  |  Vital Zone: %.1f cm"
                .fmt(result.maxOrdinateInches * Units.IN_TO_CM, result.maxOrdinateRangeYards * Units.YD_TO_M, result.boreAngleMoa, vitalZoneIn * Units.IN_TO_CM),
            "Alt: %.0f m  |  Temp: %.1f°C  |  RH: %.0f%%  |  Wind: %s"
                .fmt(altFt * Units.FT_TO_M, (tempF - 32.0) * 5.0 / 9.0, rhPct, windStr),
            "Date: $dateText"
        )
    } else {
        val windStr = windLabel { "%.0f mph".fmt(it) }
        listOf(
            ammoLabel,
            "Near Zero: %.0f yd  |  Far Zero: %.0f yd  |  MPBR: %.0f yd"
                .fmt(result.nearZeroYards, result.farZeroYards, result.mpbrYards),
            "Max Ordinate: %.2f\" @ %.0f yd  |  Bore Angle: %.2f MOA  |  Vital Zone: %.1f\""
                .fmt(result.maxOrdinateInches, result.maxOrdinateRangeYards, result.boreAngleMoa, vitalZoneIn),
            "Alt: %.0f ft  |  Temp: %.0f°F  |  RH: %.0f%%  |  Wind: %s"
                .fmt(altFt, tempF, rhPct, windStr),
            "Date: $dateText"
        )
    }
    val showMoa = reticle == null || reticle.unit == Ballistics.ReticleUnit.MOA
    val showMil = reticle == null || reticle.unit == Ballistics.ReticleUnit.MIL
    val cols = buildList {
        add(if (metricMode) "Rng (m)" else "Rng (yd)")
        add(if (metricMode) "Drop (cm)" else "Drop (in)")
        if (showMoa) add("MOA")
        if (showMil) add("MIL")
        if (showDrift) {
            if (showMoa) add("W.MOA")
            if (showMil) add("W.MIL")
        }
        add(if (metricMode) "Vel (m/s)" else "Vel (fps)")
        if (showEnergy) add(if (metricMode) "E (J)" else "E (ft·lb)")
    }

    val rows = result.trajectoryTable.map { row ->
        buildList {
            add(if (metricMode) "%.0f".fmt(row.rangeYards * Units.YD_TO_M)  else "${row.rangeYards}")
            add(if (metricMode) "%.1f".fmt(row.dropInches  * Units.IN_TO_CM)   else "%.1f".fmt(row.dropInches))
            if (showMoa) add("%.1f".fmt(row.holdoverMoa))
            if (showMil) add("%.2f".fmt(row.holdoverMil))
            if (showDrift) {
                if (showMoa) add("%.1f".fmt(row.driftMoa))
                if (showMil) add("%.2f".fmt(row.driftMil))
            }
            add(if (metricMode) "%.0f".fmt(row.velocityFps * Units.FT_TO_M) else "%.0f".fmt(row.velocityFps))
            if (showEnergy) add(if (metricMode) "%.0f".fmt(row.energyFtLb * Units.FTLB_TO_J) else "%.0f".fmt(row.energyFtLb))
        }
    }

    val pTitle  = ChartPaint().apply {
        color = ChartColor.BLACK; textSize = tsz; bold = true
    }
    val pBody   = ChartPaint().apply {
        color = ChartColor.BLACK; textSize = bsz
    }
    val pHdr    = ChartPaint().apply {
        color = ChartColor.BLACK; textSize = bsz; bold = true
    }
    val pRule   = ChartPaint(antiAlias = false).apply { color = 0xFFCCCCCC.toInt() }
    val pStripe = ChartPaint(antiAlias = false).apply { color = 0xFFF0F0F0.toInt() }

    // ---- measure (on a throwaway canvas) so nothing runs off the right edge ----
    val maxW = (w - 2 * pad).toFloat()
    val mcv  = newCanvas(1, 1)
    val titleLines = wrapText(cardTitle.ifBlank { "MPBR DOPE CARD" }, maxW) { mcv.measureText(it, pTitle) }
    val infoLines  = info.flatMap { line -> wrapText(line, maxW) { mcv.measureText(it, pBody) } }
    val noteLines  = if (notes.isBlank()) emptyList()
                     else notes.lines().flatMap { line -> wrapText(line, maxW) { mcv.measureText(it, pBody) } }

    // Table columns: equal widths when every column fits (the usual case), otherwise
    // widths follow content, and if even that is too wide the table text shrinks.
    val colGap = pad / 2f
    val need = cols.indices.map { i ->
        maxOf(mcv.measureText(cols[i], pHdr), rows.maxOfOrNull { mcv.measureText(it[i], pBody) } ?: 0f) + colGap
    }
    val equalW = maxW / cols.size
    var tblSize = bsz
    val colW: List<Float> = when {
        need.all { it <= equalW } -> List(cols.size) { equalW }
        need.sum() <= maxW -> (maxW - need.sum()).let { extra -> need.map { it + extra / cols.size } }
        else -> {
            val k = maxW / need.sum()
            tblSize *= k
            need.map { it * k }
        }
    }
    val tblHdr  = ChartPaint().apply { color = ChartColor.BLACK; textSize = tblSize; bold = true }
    val tblBody = ChartPaint().apply { color = ChartColor.BLACK; textSize = tblSize }
    val colX = colW.runningFold(pad.toFloat()) { x, cw -> x + cw }

    val reticleH = if (reticle != null) DOPE_RETICLE.sectionH else 0
    val headerH  = pad + tsz.toInt() + (titleLines.size - 1) * (tsz + 12).toInt() + 14 + infoLines.size * lnH + pad
    val tableH   = pad + (bsz * 0.2f).toInt() + s * 2 + s + (bsz * 0.8f).toInt() + s * 2 + rwH * rows.size + pad
    val notesH   = if (noteLines.isEmpty()) 0 else s + pad + lnH + noteLines.size * lnH + pad
    val h        = headerH + s + (if (reticle != null) reticleH + s else 0) + tableH + notesH

    val cv  = newCanvas(w, h)
    cv.drawColor(ChartColor.WHITE)

    var y = pad.toFloat() + tsz
    titleLines.forEachIndexed { i, line ->
        if (i > 0) y += (tsz + 12).toInt()
        cv.drawText(line, pad.toFloat(), y, pTitle)
    }
    y += 14f
    for (line in infoLines) { y += lnH; cv.drawText(line, pad.toFloat(), y, pBody) }
    y += pad

    cv.drawRect(0f, y, w.toFloat(), y + s, pRule)
    y += s.toFloat()

    if (reticle != null) {
        drawReticleSection(cv, w, result, reticle, y, reticleH.toFloat(), bsz, s, magFactor = magFactor,
            rangeColors = rangeColors ?: dopeChartRangeColors(result, reticle, magFactor))
        y += reticleH
        cv.drawRect(0f, y, w.toFloat(), y + s, pRule)
        y += s.toFloat()
    }
    y += pad

    cols.forEachIndexed { i, col -> cv.drawText(col, colX[i], y, tblHdr) }
    y += bsz * 0.2f + s * 2   // descent + equal gap
    cv.drawRect(0f, y, w.toFloat(), y + s, pRule)
    y += s + bsz * 0.8f + s * 2  // skip divider + equal gap + ascent

    rows.forEachIndexed { idx, cells ->
        if (idx % 2 == 1) cv.drawRect(0f, y - bsz * 0.9f, w.toFloat(), y + bsz * 0.3f, pStripe)
        cells.forEachIndexed { i, cell -> cv.drawText(cell, colX[i], y, tblBody) }
        y += rwH
    }

    if (noteLines.isNotEmpty()) {
        cv.drawRect(0f, y, w.toFloat(), y + s, pRule)
        y += s.toFloat() + pad
        y += lnH
        cv.drawText("Notes:", pad.toFloat(), y, pHdr)
        y += lnH * 0.2f
        for (line in noteLines) { y += lnH; cv.drawText(line, pad.toFloat(), y, pBody) }
    }
}

// ---- SFP holdovers-by-magnification page ----

/** Most reticle panels the magnification page holds (2 columns × 5 rows ≈ one letter page). */
const val SFP_PAGE_MAX_PANELS = 10

/**
 * Magnifications for the SFP page: [minMag] to [maxMag] in 0.5× steps when that fits
 * [SFP_PAGE_MAX_PANELS], otherwise the smallest wider step that does. [maxMag] (the
 * calibrated power) is always the last entry even when it isn't on the step grid.
 */
fun sfpMagnificationSteps(minMag: Double, maxMag: Double): List<Double> {
    for (step in listOf(0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 10.0)) {
        val mags = mutableListOf<Double>()
        var m = minMag
        while (m < maxMag - 1e-6) { mags += m; m += step }
        mags += maxMag
        if (mags.size <= SFP_PAGE_MAX_PANELS) return mags
    }
    return listOf(minMag, maxMag)
}

/**
 * Second DOPE chart page for SFP reticles: the reticle with this load's holdover dots at
 * each magnification from the scope's minimum to its calibrated maximum (see
 * [sfpMagnificationSteps]), 2 panels per row, sized so 10 panels fit a letter page.
 * 1200 px wide like the DOPE card; [newCanvas] is called twice (1×1 to measure text,
 * then the final size).
 */
fun renderSfpMagnificationPage(
    newCanvas: (width: Int, height: Int) -> ChartCanvas,
    dateText: String,
    result: Ballistics.MpbrResult,
    reticle: Ballistics.ReticlePreset,
    ammoLabel: String,
    rangeColors: Map<Int, Int>? = null
) {
    val w      = 1200
    val pad    = 42
    val tsz    = 54f
    val bsz    = 36f
    val lnH    = (bsz + 12).toInt()
    val cols   = 2
    val panelW = w / cols
    val panelH = SFP_PANEL.sectionH
    val calMag = reticle.sfpMagnification
    val mags   = sfpMagnificationSteps(reticle.sfpMinMagnification, calMag)
    val rows   = (mags.size + cols - 1) / cols
    val colors = rangeColors ?: dopeChartRangeColors(result, reticle)

    val pTitle = ChartPaint().apply { color = ChartColor.BLACK; textSize = tsz; bold = true }
    val pBody  = ChartPaint().apply { color = ChartColor.BLACK; textSize = bsz }
    val pMag   = ChartPaint().apply { color = ChartColor.BLACK; textSize = 34f; bold = true }
    val pCal   = ChartPaint().apply { color = ChartColor.DKGRAY; textSize = 22f }
    val pRule  = ChartPaint(antiAlias = false).apply { color = 0xFFCCCCCC.toInt() }

    val maxW = (w - 2 * pad).toFloat()
    val mcv  = newCanvas(1, 1)
    val unit = if (reticle.unit == Ballistics.ReticleUnit.MIL) "mil" else "MOA"
    val titleLines = wrapText("Holdovers by Magnification", maxW) { mcv.measureText(it, pTitle) }
    val info = listOf(
        "$ammoLabel  |  $dateText",
        "${reticle.name}, marks calibrated at ${formatNum(calMag)}×",
        "Dots: where to hold at each power. Labels: true holdover ($unit)."
    ).flatMap { line -> wrapText(line, maxW) { mcv.measureText(it, pBody) } }

    val headerH = pad + tsz.toInt() + (titleLines.size - 1) * (tsz + 12).toInt() + 14 + info.size * lnH + pad
    val h = headerH + 3 + rows * panelH + pad

    val cv = newCanvas(w, h)
    cv.drawColor(ChartColor.WHITE)

    var y = pad.toFloat() + tsz
    titleLines.forEachIndexed { i, line ->
        if (i > 0) y += (tsz + 12).toInt()
        cv.drawText(line, pad.toFloat(), y, pTitle)
    }
    y += 14f
    for (line in info) { y += lnH; cv.drawText(line, pad.toFloat(), y, pBody) }
    y += pad
    cv.drawRect(0f, y, w.toFloat(), y + 3, pRule)
    val gridTop = y + 3

    mags.forEachIndexed { i, mag ->
        val px = (i % cols) * panelW.toFloat()
        val py = gridTop + (i / cols) * panelH
        val saved = cv.save()
        cv.translate(px, py)
        // bsz 24 → 19 px callout labels; s 2 → the same line weights as the on-screen reticle.
        drawReticleSection(cv, panelW, result, reticle, 0f, panelH.toFloat(), bsz = SFP_PANEL.bsz, s = SFP_PANEL.s,
            magFactor = mag / calMag, showName = false, rangeColors = colors)
        cv.drawText("${formatNum(mag)}×", panelW * 0.65f, 44f, pMag)
        if (abs(mag - calMag) < 1e-6) cv.drawText("calibrated", panelW * 0.65f, 72f, pCal)
        cv.restoreToCount(saved)
    }
    // Light grid between panels.
    for (row in 1 until rows) {
        val ry = gridTop + row * panelH
        cv.drawRect(0f, ry, w.toFloat(), ry + 1, pRule)
    }
    cv.drawRect(panelW - 0.5f, gridTop, panelW + 0.5f, gridTop + rows * panelH, pRule)
}
