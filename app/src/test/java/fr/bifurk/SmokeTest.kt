package fr.bifurk

import org.junit.Assert.assertEquals
import org.junit.Test

/** Vérifie seulement que la chaîne de tests JVM fonctionne. */
class SmokeTest {
    @Test
    fun jvmTestsRun() {
        assertEquals(4, 2 + 2)
    }
}
