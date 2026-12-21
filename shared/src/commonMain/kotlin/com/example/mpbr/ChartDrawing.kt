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
    var lastDy = Float.NEGATIVE_INFINITY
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
        if (abs(dy - lastDy) < g.bsz * 0.82f) continue
        out += Triple(row, dx, dy)
        lastDy = dy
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
    cv.measureText(lText, pLbl).let { if (it > lblMaxW) pLbl.textSize *= lblMaxW / it }
    val lblW = cv.measureText(lText, pLbl)
    val lblX = (cx - lblW / 2f).coerceIn(lblMargin, w - lblMargin - lblW)
    if (showName) cv.drawText(lText, lblX, sectionTop + s * 8f + bsz * 0.72f, pLbl)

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
