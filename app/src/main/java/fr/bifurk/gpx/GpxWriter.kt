package fr.bifurk.gpx

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Poi
import fr.bifurk.model.TrackPoint
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Structure du parcours dans le fichier : les compteurs ne lisent pas tous la même. */
enum class GpxFormat {
    /** `<trk>` : la suite de points à suivre, comprise partout. */
    TRACK,

    /** `<rte>` : les mêmes points, déclarés comme points de passage. */
    ROUTE,
}

/**
 * @property stops ajoute un `<wpt>` par point du trajet (départ, étapes, arrivée) ;
 * @property stays y compris logement et bivouac, qui disent où dort l'utilisateur ;
 * @property maxPoints simplifie le tracé au-delà de ce nombre de points ; `null` pour tout garder.
 */
data class GpxOptions(
    val format: GpxFormat = GpxFormat.TRACK,
    val stops: Boolean = true,
    val maxPoints: Int? = null,
    val stays: Boolean = false,
)

/** Retire d'un nom de fichier ou de tracé les lieux où dort l'utilisateur. */
fun hideStays(name: String, places: List<Place>): String =
    places.filter { it.stay?.private == true && it.title.isNotEmpty() }.fold(name) { n, place -> n.replace(place.title, "Arrêt") }

/** Produit un fichier GPX 1.1, sans dépendance à Android. */
object GpxWriter {
    /**
     * @param points au moins un point ;
     * @param places départ, étapes et arrivée, dans l'ordre ;
     * @param pois points d'intérêt à ajouter comme points de repère, dans l'ordre du trajet.
     */
    fun write(
        name: String,
        points: List<TrackPoint>,
        places: List<Place>,
        options: GpxOptions = GpxOptions(),
        time: Instant = Instant.now(),
        pois: List<Poi> = emptyList(),
    ): String {
        require(points.isNotEmpty()) { "un tracé vide ne s'exporte pas" }
        val kept = options.maxPoints?.let { TrackSimplifier.simplify(points, it) } ?: points
        val title = escape(name)
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<gpx version=\"1.1\" creator=\"Bifurk\" xmlns=\"http://www.topografix.com/GPX/1/1\"")
            append(" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"")
            append(" xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
            append("  <metadata>\n    <name>$title</name>\n")
            // Le tracé dérive des données OSM : l'attribution suit le fichier.
            append("    <copyright author=\"OpenStreetMap contributors\">\n")
            append("      <license>https://www.openstreetmap.org/copyright</license>\n    </copyright>\n")
            append("    <time>${time.truncatedTo(ChronoUnit.SECONDS)}</time>\n  </metadata>\n")
            // Ordre imposé par le schéma : wpt, puis rte, puis trk.
            if (options.stops) places.forEachIndexed { i, place ->
                if (place.stay?.private == true && !options.stays) return@forEachIndexed
                // Une coche dans Bryton Active : l'étape se distingue du départ, de l'arrivée et des points d'intérêt.
                waypoint(place.position, place.title, place.detail, "Checkpoint".takeIf { i in 1 until places.lastIndex })
            }
            pois.forEach { poi ->
                val detail = listOfNotNull("Potabilité non indiquée".takeIf { poi.uncertain }, poi.hours).joinToString(" – ")
                // L'icône de l'eau potable tromperait sur un robinet incertain ; tous les compteurs ne montrent pas la description.
                val title = if (poi.uncertain) "${poi.title} (à vérifier)" else poi.title
                val known = poi.category.takeIf { !poi.uncertain }
                waypoint(poi.position, title, detail, known?.gpxType ?: poi.category.name, known?.gpxSymbol)
            }
            when (options.format) {
                GpxFormat.TRACK -> {
                    append("  <trk>\n    <name>$title</name>\n    <trkseg>\n")
                    kept.forEach { point("      ", "trkpt", it) }
                    append("    </trkseg>\n  </trk>\n")
                }
                GpxFormat.ROUTE -> {
                    append("  <rte>\n    <name>$title</name>\n")
                    kept.forEach { point("    ", "rtept", it) }
                    append("  </rte>\n")
                }
            }
            append("</gpx>\n")
        }
    }

    private fun StringBuilder.waypoint(position: LatLon, name: String, detail: String, type: String? = null, symbol: String? = null) {
        append("  <wpt ${position(position.lat, position.lon)}>\n    <name>${escape(name)}</name>\n")
        if (detail.isNotBlank()) append("    <desc>${escape(detail)}</desc>\n")
        if (symbol != null) append("    <sym>${escape(symbol)}</sym>\n")
        if (type != null) append("    <type>${escape(type)}</type>\n")
        append("  </wpt>\n")
    }

    private fun StringBuilder.point(indent: String, tag: String, p: TrackPoint) {
        append(indent).append('<').append(tag).append(' ').append(position(p.lat, p.lon))
        if (p.ele == null) append("/>\n") else append("><ele>${decimal(p.ele, 1)}</ele></$tag>\n")
    }

    /** Six décimales : environ 10 cm, la précision de BRouter. */
    private fun position(lat: Double, lon: Double) = "lat=\"${decimal(lat, 6)}\" lon=\"${decimal(lon, 6)}\""

    // Point décimal quelle que soit la langue du téléphone.
    private fun decimal(value: Double, digits: Int) = String.format(Locale.ROOT, "%.${digits}f", value)

    /** Échappe le texte et retire les caractères que XML 1.0 interdit, même échappés. */
    private fun escape(text: String) = buildString {
        text.codePoints().forEach { c ->
            when (c) {
                '&'.code -> append("&amp;")
                '<'.code -> append("&lt;")
                '>'.code -> append("&gt;")
                '"'.code -> append("&quot;")
                0x9, 0xA, 0xD, in 0x20..0xD7FF, in 0xE000..0xFFFD, in 0x10000..0x10FFFF -> appendCodePoint(c)
            }
        }
    }
}

/** Nom de fichier accepté partout, à partir d'un nom libre. */
fun gpxFileName(name: String): String {
    val base = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]+"""), " ").replace(Regex("\\s+"), " ").trim(' ', '.')
    // Les systèmes de fichiers limitent les noms à 255 octets : 80 caractères laissent de la marge.
    return base.take(80).trimEnd().ifEmpty { "Trajet" } + ".gpx"
}
