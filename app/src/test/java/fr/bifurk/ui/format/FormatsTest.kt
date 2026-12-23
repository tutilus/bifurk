package fr.bifurk.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatsTest {
    private val nb = '\u00A0'

    @Test
    fun distances() {
        assertEquals("850${nb}m", formatDistance(847))
        assertEquals("1,7${nb}km", formatDistance(1654))
        assertEquals("14,3${nb}km", formatDistance(14348))
        assertEquals("128${nb}km", formatDistance(127_600))
    }

    @Test
    fun pourcentages() {
        assertEquals("78${nb}%", formatPercent(0.776))
        assertEquals("0${nb}%", formatPercent(0.0))
        assertEquals("<${nb}1${nb}%", formatShare(0.002))
        assertEquals("1${nb}%", formatShare(0.005))
        assertEquals("0${nb}%", formatShare(0.0))
    }

    @Test
    fun échelle() {
        assertEquals("500${nb}m", formatScale(500))
        assertEquals("2${nb}km", formatScale(2_000))
    }

    @Test
    fun pentes() {
        assertEquals("+4${nb}%", formatGrade(3.6))
        assertEquals("−2${nb}%", formatGrade(-2.1))
        assertEquals("0${nb}%", formatGrade(-0.3))
    }

    @Test
    fun jour() = assertEquals("23 décembre", formatDay(1_798_041_600_000, java.time.ZoneOffset.UTC))

    @Test
    fun position() = assertEquals("48.8443, -2.3733", formatPosition(fr.bifurk.model.LatLon(48.84431, -2.37329)))

    @Test
    fun durées() {
        assertEquals("1${nb}min", formatDuration(10))
        assertEquals("4${nb}min", formatDuration(269))
        assertEquals("44${nb}min", formatDuration(2652))
        assertEquals("1${nb}h${nb}05", formatDuration(3900))
    }
}
