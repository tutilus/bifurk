package fr.bifurk.gpx

import fr.bifurk.analysis.ElevationAnalyzer
import fr.bifurk.model.LatLon
import fr.bifurk.model.TrackPoint
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2
import java.io.IOException
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory

/** Fichier refusé ; le message s'adresse à l'utilisateur. */
class GpxException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * @property name nom écrit dans le fichier, s'il y en a un ;
 * @property waypoints points de repère nommés ;
 * @property trackCount nombre de tracés du fichier : seul le premier est lu.
 */
data class GpxContent(
    val name: String?,
    val points: List<TrackPoint>,
    val waypoints: List<Pair<String, LatLon>>,
    val trackCount: Int,
)

/**
 * Lit un fichier GPX, sans dépendance à Android. Tolérant : version 1.0 ou 1.1, avec ou sans espace de noms, points
 * abîmés ignorés. Le fichier vient d'ailleurs : ni DTD ni entité, et des tailles limitées.
 */
object GpxReader {
    /** Au-delà, le tracé est simplifié : l'écart reste invisible, et la carte reste fluide. */
    const val MAX_POINTS = 20_000
    private const val MAX_READ_POINTS = 500_000
    private const val MAX_WAYPOINTS = 5_000
    private const val MAX_NAME = 100

    /** @throws GpxException si le fichier ne contient pas de tracé lisible. */
    fun read(input: InputStream): GpxContent {
        val handler = Handler()
        try {
            val reader = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
            reader.contentHandler = handler
            reader.errorHandler = handler
            reader.entityResolver = handler
            reader.parse(InputSource(input))
        } catch (e: SAXException) {
            throw e.exception as? GpxException ?: GpxException("Ce fichier n'est pas un GPX lisible.", e)
        }
        if (!handler.isGpx) throw GpxException("Ce fichier n'est pas un GPX.")
        // Un itinéraire (<rte>) ne sert que sans trace : il se réduit souvent à quelques points.
        val lines = handler.tracks.filter { it.points.size >= 2 }.ifEmpty { handler.routes.filter { it.points.size >= 2 } }
        val line = lines.firstOrNull() ?: throw GpxException("Ce fichier ne contient aucun tracé.")
        if (ElevationAnalyzer.cumulativeDistances(line.points).last() < 1) throw GpxException("Le tracé de ce fichier est vide.")
        return GpxContent(
            name = line.name ?: handler.name,
            points = TrackSimplifier.simplify(line.points, MAX_POINTS),
            waypoints = handler.waypoints,
            trackCount = lines.size,
        )
    }

    private class Line {
        var name: String? = null
        val points = mutableListOf<TrackPoint>()
    }

    private class Handler : DefaultHandler2() {
        var isGpx = false
        var name: String? = null
        val tracks = mutableListOf<Line>()
        val routes = mutableListOf<Line>()
        val waypoints = mutableListOf<Pair<String, LatLon>>()

        private val path = ArrayDeque<String>()
        private val text = StringBuilder()
        private var position: LatLon? = null
        private var elevation: Double? = null
        private var waypointName: String? = null
        private var total = 0

        private fun refuse(message: String): Nothing = throw SAXException(GpxException(message))

        override fun startDTD(name: String?, publicId: String?, systemId: String?) = refuse("Ce fichier n'est pas un GPX lisible.")

        override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?) = InputSource("".reader())

        override fun startElement(uri: String?, localName: String, qName: String, attributes: Attributes) {
            val tag = localName.ifEmpty { qName.substringAfter(':') }
            if (path.isEmpty()) isGpx = tag == "gpx"
            path.addLast(tag)
            text.setLength(0)
            when (tag) {
                "trk" -> tracks += Line()
                "rte" -> routes += Line()
                "trkpt", "rtept", "wpt" -> {
                    position = position(attributes.getValue("lat"), attributes.getValue("lon"))
                    elevation = null
                    waypointName = null
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            // Seuls les textes courts servent ; les extensions des compteurs peuvent être longues.
            if (text.length < MAX_TEXT) text.appendRange(ch, start, start + length.coerceAtMost(MAX_TEXT))
        }

        override fun endElement(uri: String?, localName: String, qName: String) {
            val tag = path.removeLast()
            val parent = path.lastOrNull()
            when (tag) {
                "ele" -> if (parent == "trkpt" || parent == "rtept") elevation = text.trim().toString().toDoubleOrNull()?.takeIf { it in -500.0..9_000.0 }
                "name" -> named(parent)
                "trkpt" -> tracks.lastOrNull()?.let(::add)
                "rtept" -> routes.lastOrNull()?.let(::add)
                "wpt" -> position?.let { p -> waypointName?.let { if (waypoints.size < MAX_WAYPOINTS) waypoints += it to p } }
            }
            text.setLength(0)
        }

        private fun named(parent: String?) {
            val value = text.replace(Regex("\\s+"), " ").trim().take(MAX_NAME).ifEmpty { null } ?: return
            when (parent) {
                "trk" -> tracks.last().name = value
                "rte" -> routes.last().name = value
                "metadata", "gpx" -> name = value
                "wpt" -> waypointName = value
            }
        }

        private fun add(line: Line) {
            val p = position ?: return
            if (++total > MAX_READ_POINTS) refuse("Ce tracé contient trop de points.")
            val last = line.points.lastOrNull()
            // À l'arrêt, un enregistrement répète la même position.
            if (last == null || last.lat != p.lat || last.lon != p.lon) line.points += TrackPoint(p.lat, p.lon, elevation)
        }

        private fun position(lat: String?, lon: String?): LatLon? {
            val a = lat?.trim()?.toDoubleOrNull() ?: return null
            val b = lon?.trim()?.toDoubleOrNull() ?: return null
            return if (a in -90.0..90.0 && b in -180.0..180.0) LatLon(a, b) else null
        }
    }

    private const val MAX_TEXT = 1_000
}
