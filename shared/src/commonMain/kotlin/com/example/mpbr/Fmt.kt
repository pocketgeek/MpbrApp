package com.example.mpbr

import kotlin.math.abs

/*
 * Locale-independent number formatting for common code, which has no String.format.
 * Output always uses '.' as the decimal separator (the UI round-trips these strings
 * through toDouble()), and matches java.util.Formatter with Locale.US for the subset
 * used here, so moving a `"%.1f".format(Locale.US, x)` call to `"%.1f".fmt(x)` does not
 * change a single rendered character:
 *   - Java formats from the double's shortest decimal representation (the digits of
 *     Double.toString) and rounds those digits HALF_UP — so 0.125 → "0.13" and
 *     1.005 → "1.01", unlike rounding the exact binary value.
 *   - Negative values keep their sign even when they round to zero ("-0.0").
 */

/**
 * printf-style formatting supporting `%.Nf` / `%f` (fixed, default 6 places), `%g`
 * (general, 6 significant digits), `%d`, `%s` and `%%`. Flags and widths are not
 * supported and throw, rather than silently formatting differently from Java.
 */
fun String.fmt(vararg args: Any?): String {
    val out = StringBuilder()
    var argIdx = 0
    var i = 0
    while (i < length) {
        val ch = this[i]
        if (ch != '%') { out.append(ch); i++; continue }
        require(i + 1 < length) { "dangling % in format \"$this\"" }
        var j = i + 1
        var precision = -1
        if (this[j] == '.') {
            j++
            val start = j
            while (j < length && this[j].isDigit()) j++
            require(j > start) { "missing precision in format \"$this\"" }
            precision = substring(start, j).toInt()
        }
        require(j < length) { "dangling % in format \"$this\"" }
        when (val conv = this[j]) {
            '%' -> out.append('%')
            'f' -> out.append(formatFixed((args[argIdx++] as Number).toDouble(), if (precision < 0) 6 else precision))
            'g' -> out.append(formatGeneral((args[argIdx++] as Number).toDouble(), if (precision < 0) 6 else precision))
            'd' -> out.append(args[argIdx++].toString())
            's' -> out.append(args[argIdx++].toString())
            else -> throw IllegalArgumentException("unsupported conversion %$conv in format \"$this\"")
        }
        i = j + 1
    }
    return out.toString()
}

/**
 * Format a Double as a clean integer string when whole, else trim trailing zeros
 * (Java `%g`, then strip). Always '.' decimal — see the file comment.
 */
fun formatNum(d: Double): String =
    if (d == d.toLong().toDouble()) d.toLong().toString()
    else "%g".fmt(d).trimEnd('0').trimEnd('.')

// ---- implementation ----

/** Non-negative decimal: value = 0.[digits] × 10^[exp10]; digits has no leading zeros ("0" for zero). */
private class Dec(val digits: String, val exp10: Int) {
    val isZero get() = digits == "0"
}

private fun decOf(nonNegative: Double): Dec {
    val s = nonNegative.toString()
    val eIdx = s.indexOfFirst { it == 'E' || it == 'e' }
    val mant = if (eIdx >= 0) s.substring(0, eIdx) else s
    val exp  = if (eIdx >= 0) s.substring(eIdx + 1).toInt() else 0
    val dot  = mant.indexOf('.')
    val intLen = if (dot >= 0) dot else mant.length
    var raw = mant.replace(".", "")
    var exp10 = intLen + exp
    while (raw.length > 1 && raw[0] == '0') { raw = raw.substring(1); exp10-- }
    raw = raw.trimEnd('0')
    return if (raw.isEmpty()) Dec("0", 1) else Dec(raw, exp10)
}

/** Keep the first [n] significant digits, rounding HALF_UP on the next digit. */
private fun Dec.roundTo(n: Int): Dec {
    if (isZero || n >= digits.length) return this
    if (n < 0) return Dec("0", 1)
    val roundUp = digits[n] >= '5'
    var kept = digits.substring(0, n)
    var e = exp10
    if (roundUp) {
        val chars = kept.toCharArray()
        var k = chars.size - 1
        while (k >= 0 && chars[k] == '9') { chars[k] = '0'; k-- }
        if (k >= 0) {
            chars[k] = chars[k] + 1
            kept = chars.concatToString()
        } else {
            kept = "1" + chars.concatToString()   // all nines (or nothing kept): carry out
            e++
        }
    }
    kept = kept.trimEnd('0')
    return if (kept.isEmpty()) Dec("0", 1) else Dec(kept, e)
}

private fun Dec.digitAt(i: Int): Char = if (i < 0 || i >= digits.length) '0' else digits[i]

private fun renderFixed(d: Dec, precision: Int): String {
    val sb = StringBuilder()
    if (d.isZero || d.exp10 <= 0) sb.append('0')
    else for (i in 0 until d.exp10) sb.append(d.digitAt(i))
    if (precision > 0) {
        sb.append('.')
        val base = if (d.isZero) Int.MAX_VALUE / 2 else d.exp10
        for (i in 0 until precision) sb.append(d.digitAt(base + i))
    }
    return sb.toString()
}

private fun signOf(x: Double): String = if (x < 0.0 || (x == 0.0 && 1.0 / x < 0.0)) "-" else ""

private fun formatFixed(x: Double, precision: Int): String {
    if (x.isNaN()) return "NaN"
    if (x.isInfinite()) return if (x > 0) "Infinity" else "-Infinity"
    val d = decOf(abs(x))
    return signOf(x) + renderFixed(d.roundTo(d.exp10 + precision), precision)
}

private fun formatGeneral(x: Double, precision: Int): String {
    if (x.isNaN()) return "NaN"
    if (x.isInfinite()) return if (x > 0) "Infinity" else "-Infinity"
    val p = if (precision == 0) 1 else precision
    val sign = signOf(x)
    val r = decOf(abs(x)).roundTo(p)
    if (r.isZero) return sign + renderFixed(r, p - 1)
    val sciExp = r.exp10 - 1
    return if (sciExp >= -4 && sciExp < p) {
        sign + renderFixed(r, p - 1 - sciExp)
    } else {
        val mant = StringBuilder().append(r.digitAt(0))
        if (p > 1) { mant.append('.'); for (i in 1 until p) mant.append(r.digitAt(i)) }
        val es = abs(sciExp).toString().padStart(2, '0')
        sign + mant + "e" + (if (sciExp < 0) "-" else "+") + es
    }
}
