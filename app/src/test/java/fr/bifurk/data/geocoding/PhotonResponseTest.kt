package fr.bifurk.data.geocoding

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotonResponseTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun fixture(name: String) = javaClass.getResource("/photon/$name")!!.readText()
    private val places = json.decodeFromString(PhotonResponse.serializer(), fixture("paris.json")).toPlaces()

    @Test
    fun `un lieu nommé garde sa rue et sa ville en détail`() {
        assertEquals(Place("Gare de Lyon", "Place Louis-Armand, 75012 Paris", LatLon(48.8443, 2.3733)), places[0])
    }

    @Test
    fun `une adresse sans nom prend le numéro et la rue pour titre`() {
        assertEquals(Place("12 Rue de Rivoli", "75004 Paris", LatLon(48.8534, 2.3488)), places[1])
    }

    @Test
    fun `une ville ne répète pas son nom dans le détail`() {
        assertEquals("75000", places[2].detail)
    }

    @Test
    fun `le pays n'apparaît que hors de France`() {
        assertEquals(Place("Genève", "Suisse", LatLon(46.2044, 6.1432)), places[3])
    }

    @Test
    fun `doublons, géométries invalides et lieux sans libellé sont écartés`() {
        assertEquals(4, places.size)
    }

    @Test
    fun `réponse vide`() {
        assertEquals(emptyList<Place>(), PhotonResponse().toPlaces())
    }
}
