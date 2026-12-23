// Nur für die lokale Prüfung ohne Maven: kleiner Ersatz für JUnit 4 (gleiche Namen und Signaturen).
@file:JvmName("JunitErsatz")
package org.junit

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Test

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class After

object Assert {
    @JvmStatic fun fail(msg: String?): Nothing = throw AssertionError(msg)
    @JvmStatic fun assertTrue(c: Boolean) { if (!c) fail("erwartet: wahr") }
    @JvmStatic fun assertTrue(m: String?, c: Boolean) { if (!c) fail(m) }
    @JvmStatic fun assertFalse(c: Boolean) { if (c) fail("erwartet: falsch") }
    @JvmStatic fun assertFalse(m: String?, c: Boolean) { if (c) fail(m) }
    @JvmStatic fun assertNull(o: Any?) { if (o != null) fail("erwartet null, war $o") }
    @JvmStatic fun assertNull(m: String?, o: Any?) { if (o != null) fail("$m: $o") }
    @JvmStatic fun assertNotNull(o: Any?) { if (o == null) fail("erwartet nicht null") }
    @JvmStatic fun assertNotNull(m: String?, o: Any?) { if (o == null) fail(m) }
    @JvmStatic fun assertEquals(e: Any?, a: Any?) { if (e != a) fail("erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(m: String?, e: Any?, a: Any?) { if (e != a) fail("$m: erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(e: Long, a: Long) { if (e != a) fail("erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(m: String?, e: Long, a: Long) { if (e != a) fail("$m: erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(e: Double, a: Double, d: Double) { if (Math.abs(e - a) > d) fail("erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(m: String?, e: Double, a: Double, d: Double) { if (Math.abs(e - a) > d) fail("$m: erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(e: Float, a: Float, d: Float) { if (Math.abs(e - a) > d) fail("erwartet <$e>, war <$a>") }
    @JvmStatic fun assertEquals(m: String?, e: Float, a: Float, d: Float) { if (Math.abs(e - a) > d) fail("$m: erwartet <$e>, war <$a>") }
    @JvmStatic fun assertNotEquals(e: Any?, a: Any?) { if (e == a) fail("erwartet ungleich <$a>") }
}
