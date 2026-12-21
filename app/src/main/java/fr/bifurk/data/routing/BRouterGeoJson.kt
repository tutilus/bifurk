package fr.bifurk.data.routing

import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.WaySpan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Lecture de la sortie GeoJSON de brouter-server (`format=geojson`).
 *
 * La géométrie donne les points `[lon, lat, ele]`. La propriété `messages` est un tableau dont la
 * première ligne nomme les colonnes ; chaque ligne suivante décrit une portion parcourue sur une
 * même voie et se termine au point de coordonnées (Longitude, Latitude) en micro-degrés, avec sa
 * longueur (Distance, en m) et ses tags (WayTags, « clé=valeur » séparés par des espaces).
 */
internal object BRouterGeoJson {
    private const val REVERSED = "reversedirection"

    fun parse(json: Json, body: String): RoutedTrack {
        val feature = json.parseToJsonElement(body).jsonObject["features"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw IllegalArgumentException("aucun tracé dans la réponse")
        val props = feature["properties"]?.jsonObject ?: JsonObject(emptyMap())
        val points = feature["geometry"]!!.jsonObject["coordinates"]!!.jsonArray.map { c ->
            val a = c.jsonArray
            TrackPoint(lat = a[1].jsonPrimitive.doubleOrNull!!, lon = a[0].jsonPrimitive.doubleOrNull!!, ele = a.getOrNull(2)?.jsonPrimitive?.doubleOrNull)
        }
        require(points.size >= 2) { "tracé trop court" }
        return RoutedTrack(
            points = points,
            ways = props["messages"]?.jsonArray?.let { spans(it, points) }.orEmpty(),
            lengthM = props.int("track-length") ?: 0,
            ascentM = props.int("filtered ascend"),
            durationS = props.int("total-time"),
        )
    }

    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()

    private fun spans(messages: JsonArray, points: List<TrackPoint>): List<WaySpan> {
        val header = messages.firstOrNull()?.jsonArray?.map { it.jsonPrimitive.content } ?: return emptyList()
        val lonCol = header.indexOf("Longitude")
        val latCol = header.indexOf("Latitude")
        val distCol = header.indexOf("Distance")
        val tagsCol = header.indexOf("WayTags")
        if (minOf(lonCol, latCol, distCol, tagsCol) < 0) return emptyList()

        val result = mutableListOf<WaySpan>()
        var start = 0
        for (row in messages.drop(1)) {
            val r = row.jsonArray.map { it.jsonPrimitive.content }
            val lon = r[lonCol].toLong()
            val lat = r[latCol].toLong()
            // Le point de fin est cherché en avançant depuis le début de la portion.
            val end = (start + 1 until points.size).firstOrNull { i ->
                abs(micro(points[i].lon) - lon) <= 1 && abs(micro(points[i].lat) - lat) <= 1
            } ?: continue
            val tags = parseTags(r[tagsCol])
            result += WaySpan(
                start = start,
                end = end,
                lengthM = r[distCol].toIntOrNull() ?: 0,
                tags = tags - REVERSED,
                reversed = tags[REVERSED] == "yes",
            )
            start = end
        }
        return result
    }

    private fun micro(deg: Double) = (deg * 1_000_000).roundToLong()

    fun parseTags(text: String): Map<String, String> = text.split(' ')
        .mapNotNull { kv -> kv.indexOf('=').takeIf { it > 0 }?.let { kv.substring(0, it) to kv.substring(it + 1) } }
        .toMap()
}
