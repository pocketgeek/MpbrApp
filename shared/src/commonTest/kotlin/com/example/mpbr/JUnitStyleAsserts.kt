package com.example.mpbr

import kotlin.math.abs
import kotlin.test.fail

// JUnit 4-style assertions (message first, delta last) on top of kotlin.test,
// so BallisticsTest kept its original assertion calls when it moved from a
// JVM-only JUnit test to commonTest. Same semantics as org.junit.Assert.

fun assertEquals(expected: Any?, actual: Any?) =
    kotlin.test.assertEquals(expected, actual)

fun assertEquals(message: String, expected: Any?, actual: Any?) =
    kotlin.test.assertEquals(expected, actual, message)

fun assertEquals(expected: Double, actual: Double, delta: Double) =
    assertEquals(null, expected, actual, delta)

fun assertEquals(message: String?, expected: Double, actual: Double, delta: Double) {
    if (expected == actual) return
    if (!(abs(expected - actual) <= delta)) {
        val prefix = if (message != null) "$message: " else ""
        fail("${prefix}expected:<$expected> but was:<$actual> (delta $delta)")
    }
}

fun assertTrue(condition: Boolean) = kotlin.test.assertTrue(condition)

fun assertTrue(message: String, condition: Boolean) =
    kotlin.test.assertTrue(condition, message)

fun assertNull(actual: Any?) = kotlin.test.assertNull(actual)

fun assertNotNull(actual: Any?) {
    kotlin.test.assertNotNull(actual)
}
