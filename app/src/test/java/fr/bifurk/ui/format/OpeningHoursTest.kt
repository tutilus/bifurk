package fr.bifurk.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningHoursTest {
    @Test
    fun `jours, mois et fermetures sont traduits, une règle par ligne`() {
        assertEquals("lun.-ven. 08:00-12:00\ndim. fermé", formatOpeningHours("Mo-Fr 08:00-12:00; Su off"))
        assertEquals("avr.-oct. mar.,jeu. 09:00+", formatOpeningHours("Apr-Oct Tu,Th 09:00+"))
        assertEquals("jours fériés fermé", formatOpeningHours("PH closed;"))
        assertEquals("24 h/24, 7 j/7", formatOpeningHours("24/7"))
    }

    @Test
    fun `les commentaires et le reste ne changent pas`() {
        assertEquals("lun. 10:00-12:00 \"Mo; sur rendez-vous\"", formatOpeningHours("Mo 10:00-12:00 \"Mo; sur rendez-vous\""))
        assertEquals("sunrise-sunset", formatOpeningHours("sunrise-sunset"))
    }
}
