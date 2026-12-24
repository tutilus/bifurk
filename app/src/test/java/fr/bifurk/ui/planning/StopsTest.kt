package fr.bifurk.ui.planning

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class StopsTest {
    private fun place(name: String, lon: Double = 2.0) = Place(name, "", LatLon(48.0, lon))
    private val a = place("A", 2.0)
    private val b = place("B", 2.1)
    private val c = place("C", 2.2)
    private val d = place("D", 2.3)

    /** A, B, C, D d'ouest en est. */
    private val four = listOf(b, c).fold(Stops().set(0, a).set(1, d)) { s, p -> s.addStep().let { it.set(it.items[it.items.lastIndex - 1].id, p) } }
    private fun Stops.names() = items.map { it.place?.title }

    @Test
    fun `étapes ajoutées avant l'arrivée, avec leur rôle et leur numéro`() {
        assertEquals(listOf("A", "B", "C", "D"), four.names())
        assertEquals(listOf(StopRole.START, StopRole.STEP, StopRole.STEP, StopRole.END), four.items.map { four.role(it.id) })
        assertEquals(2, four.number(four.items[2].id))
        assertEquals("identifiants uniques", 4, four.items.map { it.id }.distinct().size)
    }

    @Test
    fun `une étape vide est ignorée, un départ manquant bloque le calcul`() {
        assertEquals(listOf(a, d).map { it.position }, Stops().set(0, a).set(1, d).addStep().waypoints())
        assertNull(Stops().set(1, d).waypoints())
    }

    @Test
    fun `déplacer, inverser, retirer`() {
        assertEquals(listOf("B", "C", "A", "D"), four.move(0, 2).names())
        assertEquals(listOf("D", "A", "B", "C"), four.move(3, 0).names())
        assertEquals(four, four.move(0, 9))
        assertEquals(listOf("D", "C", "B", "A"), four.reversed().names())
        assertEquals("l'étape suivante devient le départ", listOf("B", "C", "D"), four.remove(four.start.id).names())
    }

    @Test
    fun `il reste toujours deux points`() {
        val two = Stops().set(0, a).set(1, d)
        assertEquals(listOf("A", null), two.remove(1).names())
    }

    @Test
    fun `point de la carte, départ puis arrivée puis étape au plus court`() {
        val two = Stops().addFromMap(a).addFromMap(d)
        assertEquals(listOf("A", "D"), two.names())
        assertEquals(listOf("A", "C", "D"), two.addFromMap(c).names())
        assertEquals(listOf("A", "B", "C", "D"), two.addFromMap(c).addFromMap(b).names())
        assertEquals("étape vide laissée en place", listOf("A", null, "C", "D"), two.addStep().addFromMap(c).names())
    }

    @Test
    fun `étape insérée avant un point donné, jamais avant le départ`() {
        val two = Stops().set(0, a).set(1, d)
        assertEquals(listOf("A", "B", "D"), two.insertBefore(two.end.id, b).names())
        assertEquals(two, two.insertBefore(two.start.id, b))
        assertEquals(two, two.insertBefore(99, b))
    }

    @Test
    fun `nombre de points limité`() {
        val full = generateSequence(Stops().set(0, a).set(1, d)) { it.addStep() }.first { !it.canAdd }
        assertEquals(Stops.MAX, full.items.size)
        assertFalse(full.addStep().canAdd)
        assertEquals(full, full.addFromMap(b))
        assertEquals(full, full.insertBefore(full.end.id, b))
    }
}
