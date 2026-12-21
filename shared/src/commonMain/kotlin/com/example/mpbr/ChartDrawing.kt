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

/**
 * Trijicon ACOG 4x32 ".223 Chevron Reticle" (TA31F and the other models Trijicon's sheet
 * lists; fixed 4x). Every dimension is printed, in MOA, on Trijicon's dimension sheet
 * (trijicon.com/uploads/product-uploads/product-downloads/223_Chevron_Reticle_Dimensions4x32.pdf):
 * the chevron's tip is the 100 m zero; it is 5.5 wide at its base (majorSpacing = half of
 * that) and 4.1 tall (minorSpacing), with legs 1.1 thick — which puts the inner apex the
 * printed 2.0 below the tip; a 0.4 thick post runs from 4.4 below the tip down to the last
 * stadia; stadia at holdoverMarks (7.8 / 12.6 / 18.7 / 26.4 / 35.8) with half-widths
 * windageMarks (printed widths 4.2 / 3.3 / 2.8 / 2.4 / 2.1); "4" and "6" beside the first and
 * third. Nothing is etched above the chevron. The sheet says it is not drawn to scale, so
 * only the numbers are used; the numerals' size and place are taken from its picture.
 */
private fun drawTrijiconAcogChevron(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val hw = reticle.majorSpacing.toFloat() * ppu
    val h  = reticle.minorSpacing.toFloat() * ppu
    // Inner edge: the leg's 1.1 MOA thickness measured square to the leg.
    val legLen = kotlin.math.sqrt(hw * hw + h * h)
    val apex = (1.1f * ppu) * legLen / hw            // inner apex below the tip
    val innerHw = (h - apex) * hw / h
    cv.drawPath(ChartPath().apply {
        moveTo(cx, cy); lineTo(cx + hw, cy + h); lineTo(cx + innerHw, cy + h); lineTo(cx, cy + apex)
        lineTo(cx - innerHw, cy + h); lineTo(cx - hw, cy + h); close()
    }, pFill)
    val postHalf = (0.2f * ppu).coerceAtLeast(s * 0.6f)
    val last = (reticle.holdoverMarks.lastOrNull() ?: 35.8).toFloat() * ppu
    cv.drawRect(cx - postHalf, cy + 4.4f * ppu, cx + postHalf, cy + last + postHalf, pFill)
    val numSz = (3.0f * ppu).coerceAtLeast(s * 5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; textAlign = TextAlign.LEFT }
    reticle.holdoverMarks.forEachIndexed { i, d ->
        val y = cy + d.toFloat() * ppu
        val half = (reticle.windageMarks.getOrNull(i) ?: 1.0).toFloat() * ppu
        cv.drawRect(cx - half, y - postHalf, cx + half, y + postHalf, pFill)
        val label = when (i) { 0 -> "4"; 2 -> "6"; else -> null }
        if (label != null) cv.drawText(label, cx + 4.4f * ppu, y + 1.6f * ppu, pNum)
    }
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
 * Trijicon ACOG 4x32 ".223 Crosshair Reticle" (TA01NSN and the TA31 / TA02 crosshair models on
 * Trijicon's sheet; fixed 4x). Every value is printed, in MOA, on the dimension sheet
 * (trijicon.com/uploads/product-uploads/product-downloads/, .223 Crosshair Reticle 4x32):
 * 0.4 thick crosshair (minorSpacing); 2.8 thick bars (majorSpacing) left and right whose
 * inner ends are 37.9 apart (postStart = half); stadia 1.7 / 4.6 / 8.3 / 13.0 below the
 * crosshair, 8.3 / 5.5 / 4.1 / 3.3 wide — 19 in at 200 to 500 m — and the top of the heavy
 * bottom post at 18.9, the 600 m hold (holdoverMarks, the post last; windageMarks = stadia
 * half-widths); "4" beside the 400 m stadia and "6" at the post. A plain thin line runs to
 * the top. The sheet is not drawn to scale; only its numbers are used.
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
}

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
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    val edgeU = (r + s * 4f) / ppu
    val pitch = reticle.minorSpacing.toFloat()
    val perMil = (reticle.majorSpacing / reticle.minorSpacing).roundToInt().coerceAtLeast(2)
    val numSz = (0.2f * ppu).coerceAtLeast(s * 4.5f)
    val pNum = ChartPaint().apply { color = ChartColor.BLACK; textSize = numSz; bold = true }
    cv.drawCircle(cx, cy, (0.025f * ppu).coerceAtLeast(lineW * 0.8f), pFill)
    for ((ux, uy) in RETICLE_ARMS) {
        val end = if (uy > 0f) edgeU else 5f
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
                val label = (n / perMil).toString()
                if (uy == 0f) { pNum.textAlign = TextAlign.CENTER; cv.drawText(label, x, y - h - s * 1.5f, pNum) }
                else if (uy > 0f) { pNum.textAlign = TextAlign.RIGHT; cv.drawText(label, x - h - s * 2f, y + numSz * 0.35f, pNum) }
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
 */
private fun drawPaAcssRaptor(
    cv: ChartCanvas, cx: Float, cy: Float, ppu: Float, s: Int, reticle: Ballistics.ReticlePreset
) {
    val pFill = ChartPaint().apply { color = ChartColor.BLACK; style = PaintStyle.FILL }
    drawRingArcs(cv, cx, cy, reticle.majorSpacing.toFloat() * ppu, (PA_RAPTOR_RING_THICK * ppu).coerceAtLeast(s * 2f),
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

            Ballistics.ReticleStyle.TRIJICON_ACOG_CROSSHAIR ->
                drawTrijiconAcogCrosshair(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.TRIJICON_ACOG_CHEVRON ->
                drawTrijiconAcogChevron(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.EOTECH_HWS ->
                drawEotechHws(cv, cx, cy, ppu, s, reticle)

            Ballistics.ReticleStyle.VORTEX_DEADHOLD_BDC ->
                drawVortexDeadHoldBdc(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIKON_BDC ->
                drawNikonBdc(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.NIKON_NIKOPLEX ->
                drawNikonNikoplex(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.ATHLON_BDC600 ->
                drawAthlonBdc600(cv, cx, cy, r.toFloat(), ppu, s, reticle)

            Ballistics.ReticleStyle.PA_ACSS_RAPTOR ->
                drawPaAcssRaptor(cv, cx, cy, ppu, s, reticle)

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

            Ballistics.ReticleStyle.VORTEX_EBR2C_MOA_TREE -> {
                // Vortex EBR-2C MOA: open-center ladder crosshair + fine dot-grid tree below,
                // thick posts on left/right/bottom only (no top post). majorSpacing = vertical
                // numbered-tick AND dot-row spacing (4 MOA); minorSpacing = horizontal
                // numbered-tick spacing (8 MOA, double the vertical — a real asymmetry, not a
                // typo); postStart = left/right half-width AND bottom-post depth (37 MOA).
                val vMajPx  = reticle.majorSpacing.toFloat() * ppu
                val hMajPx  = reticle.minorSpacing.toFloat() * ppu
                val postPx  = reticle.postStart.toFloat() * ppu
                val openGap = (0.25f * ppu).coerceAtLeast(s.toFloat())
                val treeStep  = reticle.majorSpacing.toInt()
                val treeDepth = reticle.postStart.toInt() - 1 // last row just short of the post

                val pThick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 6f }
                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pTick  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = vMajPx * 0.5f
                    bold = true; textAlign = TextAlign.CENTER
                }
                val pNumL  = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = vMajPx * 0.5f
                    bold = true; textAlign = TextAlign.LEFT
                }

                // Horizontal stadia: thin from the open-center gap to the posts, thick posts to the edge
                cv.drawLine(cx - postPx, cy, cx - openGap, cy, pThin)
                cv.drawLine(cx + openGap, cy, cx + postPx, cy, pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pThick)
                cv.drawLine(cx + postPx, cy, cx + r.toFloat(), cy, pThick)

                // Vertical stadia: thin all the way above center (no top post), thin through
                // the tree, thick bottom post
                cv.drawLine(cx, cy - r.toFloat(), cx, cy - openGap, pThin)
                cv.drawLine(cx, cy + openGap, cx, cy + treeDepth * ppu, pThin)
                cv.drawLine(cx, cy + treeDepth * ppu, cx, cy + r.toFloat(), pThick)

                // Horizontal numbered ticks
                val hTickH = vMajPx * 0.4f
                var hMoa = reticle.minorSpacing
                while (hMoa.toFloat() * ppu < postPx) {
                    val hx = hMoa.toFloat() * ppu
                    cv.drawLine(cx + hx, cy - hTickH, cx + hx, cy + hTickH, pTick)
                    cv.drawLine(cx - hx, cy - hTickH, cx - hx, cy + hTickH, pTick)
                    val label = hMoa.toInt().toString()
                    cv.drawText(label, cx + hx, cy - hTickH - vMajPx * 0.1f, pNum)
                    cv.drawText(label, cx - hx, cy - hTickH - vMajPx * 0.1f, pNum)
                    hMoa += reticle.minorSpacing
                }

                // Vertical numbered ticks above center
                val vTickH = vMajPx * 0.4f
                var vMoa = reticle.majorSpacing
                while (vMoa.toFloat() * ppu < r) {
                    val vy = vMoa.toFloat() * ppu
                    cv.drawLine(cx - vTickH, cy - vy, cx + vTickH, cy - vy, pTick)
                    cv.drawText(vMoa.toInt().toString(), cx + vTickH + vMajPx * 0.15f, cy - vy + pNumL.textSize * 0.35f, pNumL)
                    vMoa += reticle.majorSpacing
                }

                // Dot-grid tree: rows every treeStep MOA, fine dots at 0.3 MOA pitch, widening pyramid
                val dotRad = (ppu * 0.03f).coerceAtLeast(s.toFloat())
                val pDot   = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                var rowMoa = treeStep
                while (rowMoa <= treeDepth) {
                    val ry = cy + rowMoa * ppu
                    var colMoa = -rowMoa.toFloat()
                    while (colMoa <= rowMoa) {
                        cv.drawCircle(cx + colMoa * ppu, ry, dotRad, pDot)
                        colMoa += 0.3f
                    }
                    rowMoa += treeStep
                }
            }

            Ballistics.ReticleStyle.VORTEX_EBR2C_MRAD_TREE -> {
                // Vortex EBR-2C MRAD: same design as the MOA version, but with a real
                // asymmetry of its own — dot-tree rows are twice as dense as the numbered
                // ticks (rows every 1 mil = majorSpacing, ticks every 2 mil = minorSpacing,
                // used for BOTH axes here since horizontal and vertical numbering match,
                // unlike the MOA version's 2x horizontal spacing). postStart = left/right
                // half-width AND bottom-post depth (9.1 mil).
                val tickPx  = reticle.minorSpacing.toFloat() * ppu
                val postPx  = reticle.postStart.toFloat() * ppu
                val openGap = (0.06f * ppu).coerceAtLeast(s.toFloat())
                val treeStep  = reticle.majorSpacing.toFloat()
                val treeDepth = reticle.postStart.toInt() // last row (9) is < postStart (9.1)

                val pThick = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 6f }
                val pThin  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s.toFloat() }
                val pTick  = ChartPaint().apply { color = ChartColor.BLACK; strokeWidth = s * 1.5f }
                val pNum   = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = tickPx * 0.6f
                    bold = true; textAlign = TextAlign.CENTER
                }
                val pNumL  = ChartPaint().apply {
                    color = ChartColor.BLACK; textSize = tickPx * 0.6f
                    bold = true; textAlign = TextAlign.LEFT
                }

                cv.drawLine(cx - postPx, cy, cx - openGap, cy, pThin)
                cv.drawLine(cx + openGap, cy, cx + postPx, cy, pThin)
                cv.drawLine(cx - r.toFloat(), cy, cx - postPx, cy, pThick)
                cv.drawLine(cx + postPx, cy, cx + r.toFloat(), cy, pThick)

                cv.drawLine(cx, cy - r.toFloat(), cx, cy - openGap, pThin)
                cv.drawLine(cx, cy + openGap, cx, cy + treeDepth * ppu, pThin)
                cv.drawLine(cx, cy + treeDepth * ppu, cx, cy + r.toFloat(), pThick)

                val tickH = tickPx * 0.4f
                var hMil = reticle.minorSpacing
                while (hMil.toFloat() * ppu < postPx) {
                    val hx = hMil.toFloat() * ppu
                    cv.drawLine(cx + hx, cy - tickH, cx + hx, cy + tickH, pTick)
                    cv.drawLine(cx - hx, cy - tickH, cx - hx, cy + tickH, pTick)
                    val label = hMil.toInt().toString()
                    cv.drawText(label, cx + hx, cy - tickH - tickPx * 0.15f, pNum)
                    cv.drawText(label, cx - hx, cy - tickH - tickPx * 0.15f, pNum)
                    hMil += reticle.minorSpacing
                }
                var vMil = reticle.minorSpacing
                while (vMil.toFloat() * ppu < r) {
                    val vy = vMil.toFloat() * ppu
                    cv.drawLine(cx - tickH, cy - vy, cx + tickH, cy - vy, pTick)
                    cv.drawText(vMil.toInt().toString(), cx + tickH + tickPx * 0.2f, cy - vy + pNumL.textSize * 0.35f, pNumL)
                    vMil += reticle.minorSpacing
                }

                // Dot-grid tree: rows every treeStep (1) mil, fine dots at .075 mil pitch
                val dotRad = (ppu * 0.03f).coerceAtLeast(s.toFloat())
                val pDot   = ChartPaint().apply { style = PaintStyle.FILL; color = ChartColor.BLACK }
                var rowMil = treeStep
                while (rowMil <= treeDepth) {
                    val ry = cy + rowMil * ppu
                    var colMil = -rowMil
                    while (colMil <= rowMil) {
                        cv.drawCircle(cx + colMil * ppu, ry, dotRad, pDot)
                        colMil += 0.075f
                    }
                    rowMil += treeStep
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
