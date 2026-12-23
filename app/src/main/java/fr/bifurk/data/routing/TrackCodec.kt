package fr.bifurk.data.routing

import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.WaySpan
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToInt

/**
 * Tracé en binaire compressé. Les coordonnées sont des écarts en millionièmes de degré (précision de
 * BRouter) et chaque jeu de tags n'est écrit qu'une fois : environ dix fois plus petit que le GeoJSON.
 */
object TrackCodec {
    /** À augmenter à chaque changement de format : les anciens résultats sont alors recalculés. */
    private const val VERSION = 1
    private const val SCALE = 1e6

    fun encode(track: RoutedTrack): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use { out ->
            out.writeByte(VERSION)
            out.writeInt(track.lengthM)
            out.writeInt(track.points.size)
            var lat = 0
            var lon = 0
            for (p in track.points) {
                val nextLat = (p.lat * SCALE).roundToInt()
                val nextLon = (p.lon * SCALE).roundToInt()
                out.writeInt(nextLat - lat)
                out.writeInt(nextLon - lon)
                out.writeDouble(p.ele ?: Double.NaN)
                lat = nextLat
                lon = nextLon
            }
            val tagSets = track.ways.map { it.tags }.distinct()
            val indexes = tagSets.withIndex().associate { (i, tags) -> tags to i }
            out.writeInt(tagSets.size)
            for (tags in tagSets) {
                out.writeInt(tags.size)
                tags.forEach { (k, v) -> out.writeUTF(k); out.writeUTF(v) }
            }
            out.writeInt(track.ways.size)
            for (way in track.ways) {
                out.writeInt(way.start)
                out.writeInt(way.end)
                out.writeInt(way.lengthM)
                out.writeInt(indexes.getValue(way.tags))
                out.writeBoolean(way.reversed)
            }
        }
        return bytes.toByteArray()
    }

    /** @return `null` si le contenu est abîmé ou d'une autre version. */
    fun decode(bytes: ByteArray): RoutedTrack? = try {
        DataInputStream(GZIPInputStream(ByteArrayInputStream(bytes))).use { input ->
            if (input.readByte().toInt() != VERSION) return null
            val lengthM = input.readInt()
            var lat = 0
            var lon = 0
            val points = List(input.readInt()) {
                lat += input.readInt()
                lon += input.readInt()
                TrackPoint(lat / SCALE, lon / SCALE, input.readDouble().takeUnless { it.isNaN() })
            }
            val tagSets = List(input.readInt()) {
                buildMap { repeat(input.readInt()) { put(input.readUTF(), input.readUTF()) } }
            }
            val ways = List(input.readInt()) {
                WaySpan(input.readInt(), input.readInt(), input.readInt(), tagSets[input.readInt()], input.readBoolean())
            }
            RoutedTrack(points, ways, lengthM)
        }
    } catch (_: IOException) {
        null
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
