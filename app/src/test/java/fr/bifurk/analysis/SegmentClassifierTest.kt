package fr.bifurk.analysis

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.routing.BRouterGeoJson
import fr.bifurk.model.SafetyClass
import fr.bifurk.model.SafetyClass.CYCLING
import fr.bifurk.model.SafetyClass.OFF_ROAD
import fr.bifurk.model.SafetyClass.QUIET
import fr.bifurk.model.WaySpan
import fr.bifurk.model.WayType
import fr.bifurk.model.WayType.GREENWAY
import fr.bifurk.model.WayType.LANE
import fr.bifurk.model.WayType.PATH
import fr.bifurk.model.WayType.PEDESTRIAN
import fr.bifurk.model.WayType.ROAD
import fr.bifurk.model.WayType.SHARED
import fr.bifurk.model.WayType.TRACK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

/** Vérifie les vraies règles embarquées dans l'application. */
class SegmentClassifierTest {
    private val json = NetworkModule.provideJson()
    private val classifier = SegmentClassifier.parse(json, File("src/main/assets/segment-classification.json").readText())

    private fun check(type: WayType, safety: SafetyClass, tags: String, reversed: Boolean = false) {
        val parsed = BRouterGeoJson.parseTags(tags)
        assertEquals("type : $tags (à rebours : $reversed)", type, classifier.type(parsed, reversed))
        assertEquals("sécurité : $tags (à rebours : $reversed)", safety, classifier.safety(parsed, reversed))
    }

    @Test
    fun `pistes cyclables`() {
        check(TRACK, CYCLING, "highway=cycleway")
        check(TRACK, CYCLING, "highway=cycleway foot=no")
        check(TRACK, CYCLING, "highway=cycleway foot=designated segregated=yes")
        check(TRACK, CYCLING, "highway=path bicycle=designated foot=designated segregated=yes")
        check(TRACK, CYCLING, "highway=secondary cycleway=track maxspeed=80")
        check(TRACK, CYCLING, "highway=primary cycleway:both=track")
    }

    @Test
    fun `voie verte, quelle que soit la façon de noter l'accès des piétons`() {
        // Tronçons successifs de la véloroute du canal du Nivernais, entre Cercy-la-Tour et Decize.
        check(GREENWAY, CYCLING, "highway=cycleway foot=yes surface=asphalt route_bicycle_ncn=yes")
        check(GREENWAY, CYCLING, "highway=cycleway foot=designated segregated=no surface=paved motor_vehicle=no")
        check(GREENWAY, CYCLING, "highway=cycleway bicycle=designated foot=designated surface=asphalt access=no")
        check(GREENWAY, CYCLING, "highway=path bicycle=designated foot=designated segregated=no")
        check(GREENWAY, CYCLING, "highway=track bicycle=designated")
    }

    @Test
    fun `aménagement d'un seul côté, compté seulement dans son sens`() {
        check(TRACK, CYCLING, "highway=secondary cycleway:right=track maxspeed=70")
        check(ROAD, SafetyClass.OTHER, "highway=secondary cycleway:right=track maxspeed=70", reversed = true)
        check(LANE, CYCLING, "highway=tertiary cycleway:left=lane maxspeed=50 estimated_traffic_class=5", reversed = true)
        check(ROAD, SafetyClass.OTHER, "highway=tertiary cycleway:left=lane maxspeed=50 estimated_traffic_class=5")
        // Piste bidirectionnelle à gauche : elle sert les deux sens.
        check(TRACK, CYCLING, "highway=secondary cycleway:left=track cycleway:left:oneway=no")
        check(TRACK, CYCLING, "highway=secondary cycleway:left=track cycleway:left:oneway=no", reversed = true)
        // Bande à gauche d'une rue à sens unique.
        check(LANE, CYCLING, "highway=secondary oneway=yes cycleway:left=lane")
        // Une bande compte quelle que soit la vitesse.
        check(LANE, CYCLING, "highway=secondary cycleway=lane maxspeed=80")
    }

    @Test
    fun `double-sens cyclable, à contresens seulement`() {
        for (tags in listOf(
            "highway=residential oneway=yes oneway:bicycle=no maxspeed=30",
            "highway=residential oneway=yes cycleway=opposite maxspeed=30",
            "highway=residential oneway=yes cycleway=opposite_lane maxspeed=30",
            "highway=residential oneway=yes cycleway:left=lane cycleway:left:oneway=-1 oneway:bicycle=no maxspeed=30",
        )) {
            check(LANE, CYCLING, tags, reversed = true)
            check(ROAD, QUIET, tags)
        }
        check(LANE, CYCLING, "highway=residential oneway=-1 oneway:bicycle=no maxspeed=30")
        // Contresens interdit aux vélos, puis rue à double sens pour tous : pas d'aménagement.
        check(ROAD, QUIET, "highway=residential oneway=yes maxspeed=30", reversed = true)
        check(ROAD, QUIET, "highway=residential oneway=no oneway:bicycle=no maxspeed=30", reversed = true)
    }

    @Test
    fun `voies partagées`() {
        check(SHARED, CYCLING, "highway=residential bicycle_road=yes maxspeed=30")
        check(SHARED, CYCLING, "highway=residential cyclestreet=yes maxspeed=30")
        check(SHARED, CYCLING, "highway=living_street")
        check(SHARED, CYCLING, "highway=secondary cycleway:right=share_busway maxspeed=50")
        check(SHARED, CYCLING, "highway=secondary busway:right=lane bicycle=yes maxspeed=50")
        check(SHARED, CYCLING, "highway=tertiary cycleway:both=shared_lane maxspeed=30")
        check(SHARED, CYCLING, "highway=pedestrian bicycle=yes")
    }

    @Test
    fun `hors chaussée, chemins et voies piétonnes`() {
        for (h in listOf("track", "path", "bridleway")) check(PATH, OFF_ROAD, "highway=$h")
        for (h in listOf("footway", "pedestrian", "steps")) check(PEDESTRIAN, OFF_ROAD, "highway=$h")
        check(PATH, OFF_ROAD, "highway=path bicycle=yes")
    }

    @Test
    fun `faible circulation, petites routes et trafic estimé faible`() {
        check(ROAD, QUIET, "highway=unclassified surface=asphalt")
        check(ROAD, QUIET, "highway=residential maxspeed=30")
        check(ROAD, QUIET, "highway=service")
        check(ROAD, QUIET, "highway=tertiary estimated_traffic_class=1")
        check(ROAD, QUIET, "highway=secondary maxspeed=50 estimated_traffic_class=3")
        check(ROAD, QUIET, "highway=secondary maxspeed=70 maxspeed:backward=50 estimated_traffic_class=2", reversed = true)
    }

    @Test
    fun `autres voies, trafic plus fort ou plus de 50`() {
        check(ROAD, SafetyClass.OTHER, "highway=secondary maxspeed=50 estimated_traffic_class=4")
        check(ROAD, SafetyClass.OTHER, "highway=primary maxspeed=30 estimated_traffic_class=6")
        check(ROAD, SafetyClass.OTHER, "highway=secondary maxspeed=80 estimated_traffic_class=1")
        check(ROAD, SafetyClass.OTHER, "highway=unclassified maxspeed=70")
        check(ROAD, SafetyClass.OTHER, "highway=secondary maxspeed=rural estimated_traffic_class=1")
        check(ROAD, SafetyClass.OTHER, "highway=tertiary")
        check(ROAD, SafetyClass.OTHER, "")
    }

    @Test
    fun `part sécurisée, aménagements et hors chaussée`() {
        fun way(m: Int, tags: String) = WaySpan(0, 1, m, BRouterGeoJson.parseTags(tags), false)
        val c = classifier.classify(
            listOf(way(400, "highway=cycleway"), way(200, "highway=path"), way(300, "highway=residential"), way(100, "highway=secondary")),
        )
        assertEquals(0.6, c.safeRatio!!, 1e-9)
        assertEquals(0.3, c.share(QUIET), 1e-9)
        assertEquals(1.0, SafetyClass.entries.sumOf { c.share(it) }, 1e-9)
        assertEquals(1.0, WayType.entries.sumOf { c.share(it) }, 1e-9)
        assertNull(classifier.classify(emptyList()).safeRatio)
    }

    @Test
    fun `vraie réponse BRouter, chaque portion est classée`() {
        val track = BRouterGeoJson.parse(json, javaClass.getResource("/brouter/gare-de-lyon-court.geojson")!!.readText())
        val c = classifier.classify(track.ways)
        assertEquals(track.ways.map { it.start to it.end }, c.spans.map { it.start to it.end })
        assertEquals(track.lengthM, c.spans.sumOf { it.lengthM })
    }

    @Test
    fun `règles invalides refusées`() {
        fun file(rule: String) = """{"wayType":{"default":"ROAD","rules":[$rule]},"safety":{"safeCategories":[],"default":"OTHER","rules":[]}}"""
        SegmentClassifier.parse(json, file("""{"category":"TRACK","name":"ok","all":[{"tag":"a","in":["b"]}]}"""))
        for (bad in listOf(
            """{"category":"TRACK","name":"vide"}""",
            """{"category":"TRACK","name":"condition vide","all":[{"tag":"a"}]}""",
            """{"category":"PISTE","name":"catégorie inconnue","all":[{"tag":"a","in":["b"]}]}""",
        )) assertThrows(bad, IllegalArgumentException::class.java) { SegmentClassifier.parse(json, file(bad)) }
    }
}
