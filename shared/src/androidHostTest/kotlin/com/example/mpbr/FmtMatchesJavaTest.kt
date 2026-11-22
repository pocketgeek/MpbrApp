package com.example.mpbr

import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * JVM-only: checks the common-code formatter (Fmt.kt) against java.util.Formatter
 * with Locale.US, which is what the drawing/UI code used before it moved to common
 * code. Any mismatch would change a rendered DOPE chart or a field's text.
 */
class FmtMatchesJavaTest {

    private val specs = listOf("%.0f", "%.1f", "%.2f", "%.3f", "%f", "%g")

    private fun check(x: Double) {
        for (spec in specs) {
            assertEquals(spec.format(Locale.US, x), spec.fmt(x), "$spec of $x (${x.toRawBits()})")
        }
        // formatNum as it was implemented in MainActivity (Java %g, then strip)
        val javaFormatNum = if (x == x.toLong().toDouble()) x.toLong().toString()
            else "%g".format(Locale.US, x).trimEnd('0').trimEnd('.')
        assertEquals(javaFormatNum, formatNum(x), "formatNum of $x")
    }

    @Test
    fun edgeCases() {
        listOf(
            0.0, -0.0, 0.5, -0.5, 1.5, 2.5, 0.125, 0.375, 1.005, 2.675, 1.45, -1.45,
            0.05, -0.05, 0.04, -0.04, 0.0049, 0.0051, 9.995, 99.95, 999.95, 0.95, -0.95,
            1e-7, 1.5e-5, 1e-4, 0.0001234, 123456.5, 999999.5, 1e6, 1.0000005e6, 1e15, 3.14159e20,
            2750.0, 0.398, 6.75, 838.2, 147.0, 2231.0, 70.0, 25.0, 1.60934, 7.13, 3.0149999999999997,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MIN_VALUE,
        ).forEach(::check)
    }

    @Test
    fun randomValuesInDopeChartRanges() {
        val rnd = Random(20261122)
        repeat(20_000) {
            // Typical chart magnitudes (MOA/MIL/inches/fps/ft·lb), positive and negative
            check((rnd.nextDouble() - 0.5) * 2.0 * listOf(1.0, 10.0, 100.0, 5000.0).random(rnd))
            // Values sitting exactly on or next to a rounding tie at 0–3 decimals
            val tie = (rnd.nextInt(-200000, 200000) + 0.5) / listOf(1.0, 10.0, 100.0, 1000.0).random(rnd)
            check(tie); check(Math.nextUp(tie)); check(Math.nextDown(tie))
        }
    }

    @Test
    fun formatStringsWithTextAndMultipleArgs() {
        assertEquals("%.1f MOA".format(Locale.US, 2.95), "%.1f MOA".fmt(2.95))
        assertEquals("%.2f mil".format(Locale.US, -0.335), "%.2f mil".fmt(-0.335))
        assertEquals(
            "RH: %.0f%%  |  Wind: %s".format(Locale.US, 25.0, "calm"),
            "RH: %.0f%%  |  Wind: %s".fmt(25.0, "calm"))
        assertEquals(
            "Near Zero: %.0f yd  |  Far Zero: %.0f yd".format(Locale.US, 40.4, 244.5),
            "Near Zero: %.0f yd  |  Far Zero: %.0f yd".fmt(40.4, 244.5))
    }
}
