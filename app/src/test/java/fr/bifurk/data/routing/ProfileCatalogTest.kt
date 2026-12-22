package fr.bifurk.data.routing

import fr.bifurk.data.net.NetworkModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Vérifie les vrais fichiers de `profiles/`, partagés avec le serveur. */
class ProfileCatalogTest {
    private val dir = File("../profiles")
    private val json = NetworkModule.provideJson()
    private val catalogText = File(dir, "catalog.json").readText()
    private val bikesText = File(dir, "bikes.json").readText()
    private val catalog = ProfileCatalog.parse(json, catalogText, bikesText)

    private val declaration = Regex("""^assign\s+(\S+)\s*=\s*(\S+)\s+#\s*%(\w+)%""", RegexOption.MULTILINE)
    private fun variables(profile: String) = declaration.findAll(File(dir, "$profile.brf").readText())
        .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun `quatre variantes dans l'ordre, vélo de ville par défaut`() {
        assertEquals(listOf("SAFE", "SLOW", "SHORT", "TOURISTIC"), catalog.variants.map { it.id })
        assertEquals("CITY", catalog.defaultBike.id)
        assertEquals(listOf("CITY", "ROAD", "GRAVEL", "EBIKE"), catalog.bikes.map { it.id })
    }

    @Test
    fun `le profil reçoit les réglages de coût du vélo`() {
        val ref = catalog.resolve(catalog.variants.first(), catalog.bikes.first { it.id == "ROAD" })
        assertEquals("safe", ref.name)
        assertEquals("4", ref.overrides["unpaved_penalty"])
    }

    @Test
    fun `vitesses par vélo, l'assistance électrique aide surtout en montée`() {
        val (city, road, gravel, ebike) = catalog.bikes.map(catalog::speeds)
        assertTrue(city.speedKmh(0.0) < gravel.speedKmh(0.0) && gravel.speedKmh(0.0) < road.speedKmh(0.0))
        assertTrue(ebike.speedKmh(6.0) > road.speedKmh(6.0))
        for (s in listOf(city, road, gravel, ebike)) {
            assertEquals("facteur 1 sur le plat", s.flatKmh, s.speedKmh(0.0), 1e-9)
            val speeds = (-15..15).map { s.speedKmh(it.toDouble()) }
            assertEquals("jamais plus vite quand la pente augmente", speeds.sortedDescending(), speeds)
        }
    }

    @Test
    fun `chaque variable surchargée est déclarée dans chaque profil`() {
        for (variant in catalog.variants) for (bike in catalog.bikes) {
            val ref = catalog.resolve(variant, bike)
            val missing = ref.overrides.keys - variables(ref.name).keys
            assertTrue("${ref.name}.brf ne déclare pas $missing (${bike.id})", missing.isEmpty())
        }
    }

    @Test
    fun `les valeurs par défaut des profils sont celles du vélo de ville`() {
        for (variant in catalog.variants) {
            val ref = catalog.resolve(variant, catalog.defaultBike)
            val defaults = variables(ref.name)
            ref.overrides.forEach { (k, v) -> assertEquals("$k dans ${ref.name}.brf", v.toDouble(), defaults.getValue(k).toDouble(), 0.0) }
        }
    }

    @Test
    fun `les règles d'accès sont les mêmes dans tous les profils`() {
        val blocks = catalog.variants.map { v ->
            File(dir, catalog.resolve(v, catalog.defaultBike).name + ".brf").readText()
                .substringAfter("---context:way", "").substringBefore("# --- Virages et bacs", "")
        }
        assertTrue(blocks.first().contains("assign bikeaccess"))
        assertEquals(1, blocks.distinct().size)
    }

    @Test
    fun `fichiers incohérents refusés`() {
        val noDefault = bikesText.replace("\"default\": \"CITY\"", "\"default\": \"TANDEM\"")
        assertThrows(IllegalArgumentException::class.java) { ProfileCatalog.parse(json, catalogText, noDefault) }
        val unknownBike = catalogText.replace("\"ROAD\"", "\"TANDEM\"")
        assertThrows(IllegalArgumentException::class.java) { ProfileCatalog.parse(json, unknownBike, bikesText) }
    }
}
