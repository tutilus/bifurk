package fr.bifurk.analysis

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.routing.BRouterGeoJson
import fr.bifurk.model.CyclingClass
import fr.bifurk.model.CyclingClass.DEDICATED
import fr.bifurk.model.CyclingClass.OFF_ROAD
import fr.bifurk.model.CyclingClass.SHARED
import fr.bifurk.model.CyclingClass.SLOW
import fr.bifurk.model.CyclingClass.TRACK
import fr.bifurk.model.SurfaceClass
import fr.bifurk.model.WaySpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

/** Vérifie les vraies règles embarquées dans l'application. */
class SegmentClassifierTest {
    private val json = NetworkModule.provideJson()
    private val classifier = SegmentClassifier.parse(json, File("src/main/assets/segment-classification.json").readText())

    private fun check(expected: CyclingClass, tags: String, reversed: Boolean = false) =
        assertEquals("$tags (à rebours : $reversed)", expected, classifier.cycling(BRouterGeoJson.parseTags(tags), reversed))

    private fun check(expected: SurfaceClass, tags: String) =
        assertEquals(tags, expected, classifier.surface(BRouterGeoJson.parseTags(tags)))

    @Test
    fun `pistes cyclables`() {
        check(TRACK, "highway=cycleway")
        check(TRACK, "highway=cycleway foot=no")
        check(TRACK, "highway=cycleway foot=designated segregated=yes")
        check(TRACK, "highway=path bicycle=designated foot=designated segregated=yes")
        check(TRACK, "highway=secondary cycleway=track maxspeed=50")
        check(TRACK, "highway=primary cycleway:both=track")
    }

    @Test
    fun `aménagement d'un seul côté, compté seulement dans son sens`() {
        check(TRACK, "highway=secondary cycleway:right=track maxspeed=70")
        check(CyclingClass.OTHER, "highway=secondary cycleway:right=track maxspeed=70", reversed = true)
        check(DEDICATED, "highway=tertiary cycleway:left=lane maxspeed=50", reversed = true)
        check(SLOW, "highway=tertiary cycleway:left=lane maxspeed=50")
        // Piste bidirectionnelle à gauche : elle sert les deux sens.
        check(TRACK, "highway=secondary cycleway:left=track cycleway:left:oneway=no")
        check(TRACK, "highway=secondary cycleway:left=track cycleway:left:oneway=no", reversed = true)
        // Bande à gauche d'une rue à sens unique.
        check(DEDICATED, "highway=secondary oneway=yes cycleway:left=lane")
    }

    @Test
    fun `double-sens cyclable, voie dédiée à contresens seulement`() {
        for (tags in listOf(
            "highway=residential oneway=yes oneway:bicycle=no maxspeed=30",
            "highway=residential oneway=yes cycleway=opposite maxspeed=30",
            "highway=residential oneway=yes cycleway=opposite_lane maxspeed=30",
            "highway=residential oneway=yes cycleway:left=lane cycleway:left:oneway=-1 oneway:bicycle=no maxspeed=30",
        )) {
            check(DEDICATED, tags, reversed = true)
            check(SLOW, tags)
        }
        check(DEDICATED, "highway=residential oneway=-1 oneway:bicycle=no maxspeed=30")
        // Contresens interdit aux vélos : pas un aménagement.
        check(SLOW, "highway=residential oneway=yes maxspeed=30", reversed = true)
        // Rue à double sens pour tous.
        check(SLOW, "highway=residential oneway=no oneway:bicycle=no maxspeed=30", reversed = true)
    }

    @Test
    fun `voies cyclables partagées`() {
        check(SHARED, "highway=path bicycle=designated foot=designated segregated=no")
        check(SHARED, "highway=cycleway foot=designated segregated=no")
        check(SHARED, "highway=track bicycle=designated foot=designated")
        check(SHARED, "highway=residential bicycle_road=yes maxspeed=30")
        check(SHARED, "highway=residential cyclestreet=yes maxspeed=30")
        check(SHARED, "highway=living_street")
        check(SHARED, "highway=secondary cycleway:right=share_busway maxspeed=50")
        check(SHARED, "highway=secondary busway:right=lane bicycle=yes maxspeed=50")
        check(SHARED, "highway=tertiary cycleway:both=shared_lane maxspeed=30")
        check(SHARED, "highway=pedestrian bicycle=yes")
    }

    @Test
    fun `voies lentes, routes sans aménagement à 50 ou moins`() {
        check(SLOW, "highway=residential maxspeed=30 zone:maxspeed=30")
        check(SLOW, "highway=tertiary zone:maxspeed=30")
        check(SLOW, "highway=secondary maxspeed=50")
        check(SLOW, "highway=primary maxspeed=50 cycleway:both=no")
        check(SLOW, "highway=unclassified maxspeed=urban")
        check(SLOW, "highway=secondary busway:right=lane maxspeed=50")
        check(SLOW, "highway=secondary maxspeed=70 maxspeed:backward=50", reversed = true)
        // Sans limitation indiquée : rues locales, et toute route en agglomération.
        check(SLOW, "highway=residential")
        check(SLOW, "highway=service")
        check(SLOW, "highway=tertiary estimated_town_class=2")
        check(SLOW, "")
    }

    @Test
    fun `hors chaussée, sans voitures ni aménagement cyclable`() {
        for (h in listOf("track", "footway", "path", "bridleway", "pedestrian", "steps")) check(OFF_ROAD, "highway=$h")
        check(OFF_ROAD, "highway=path bicycle=yes")
        check(OFF_ROAD, "highway=footway footway=sidewalk")
        // Un aménagement cyclable reste classé comme tel.
        check(SHARED, "highway=path bicycle=designated")
        check(SHARED, "highway=pedestrian bicycle=yes")
    }

    @Test
    fun `autres voies, seulement les routes sans aménagement à plus de 50`() {
        check(CyclingClass.OTHER, "highway=secondary maxspeed=80")
        check(CyclingClass.OTHER, "highway=secondary maxspeed=rural")
        check(CyclingClass.OTHER, "highway=secondary maxspeed=70 estimated_town_class=2")
        check(CyclingClass.OTHER, "highway=residential maxspeed=70")
        check(CyclingClass.OTHER, "highway=secondary maxspeed=50 maxspeed:forward=70")
        // Sans limitation indiquée hors agglomération : 80 km/h par défaut.
        check(CyclingClass.OTHER, "highway=tertiary")
        check(CyclingClass.OTHER, "highway=unclassified")
        // Une bande cyclable suffit à en sortir, quelle que soit la vitesse.
        check(DEDICATED, "highway=secondary cycleway=lane maxspeed=80")
    }

    @Test
    fun surfaces() {
        check(SurfaceClass.ROAD, "highway=path surface=asphalt")
        check(SurfaceClass.ROAD, "highway=secondary")
        check(SurfaceClass.ROAD, "highway=cycleway")
        check(SurfaceClass.ROAD, "highway=track surface=asphalt tracktype=grade3")
        check(SurfaceClass.PATH, "highway=track surface=compacted")
        check(SurfaceClass.PATH, "highway=cycleway surface=fine_gravel")
        check(SurfaceClass.PATH, "highway=track tracktype=grade2")
        check(SurfaceClass.ROUGH, "highway=track tracktype=grade4")
        check(SurfaceClass.ROUGH, "highway=path surface=dirt")
        check(SurfaceClass.ROUGH, "highway=residential surface=asphalt smoothness=bad")
        check(SurfaceClass.OTHER, "highway=residential surface=sett")
        check(SurfaceClass.OTHER, "highway=steps surface=asphalt")
        check(SurfaceClass.OTHER, "route=ferry")
        check(SurfaceClass.OTHER, "highway=path")
    }

    @Test
    fun `la part sécurisée compte le hors chaussée, pas les voies lentes`() {
        fun way(m: Int, tags: String) = WaySpan(0, 1, m, BRouterGeoJson.parseTags(tags), false)
        val c = classifier.classify(
            listOf(way(400, "highway=cycleway"), way(100, "highway=living_street"), way(100, "highway=path"), way(300, "highway=residential maxspeed=30"), way(100, "highway=secondary")),
        )
        assertEquals(0.6, c.safeRatio!!, 1e-9)
        assertEquals(0.3, c.share(SLOW), 1e-9)
        assertEquals(1.0, CyclingClass.entries.sumOf { c.share(it) }, 1e-9)
        assertEquals(1.0, SurfaceClass.entries.sumOf { c.share(it) }, 1e-9)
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
        fun file(rule: String) = """{"cycling":{"safeCategories":[],"default":"OTHER","rules":[$rule]},"surface":{"default":"OTHER","rules":[]}}"""
        SegmentClassifier.parse(json, file("""{"category":"TRACK","name":"ok","all":[{"tag":"a","in":["b"]}]}"""))
        for (bad in listOf(
            """{"category":"TRACK","name":"vide"}""",
            """{"category":"TRACK","name":"condition vide","all":[{"tag":"a"}]}""",
            """{"category":"PISTE","name":"catégorie inconnue","all":[{"tag":"a","in":["b"]}]}""",
        )) assertThrows(bad, IllegalArgumentException::class.java) { SegmentClassifier.parse(json, file(bad)) }
    }
}
