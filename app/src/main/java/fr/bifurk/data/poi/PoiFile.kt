package fr.bifurk.data.poi

import fr.bifurk.analysis.Corridor
import fr.bifurk.model.LatLon
import fr.bifurk.model.Poi
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.RoutePoi
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Points du fichier produit par `poi/build.py` (format décrit dans `poi/README.md`), gardés en mémoire : une dizaine de
 * Mo pour la France. Les positions sont décodées une fois pour toutes ; les noms et les horaires restent dans [text],
 * et ne sont lus que pour les points trouvés.
 */
internal class PoiFile private constructor(
    private val categories: List<PoiCategory>,
    /** Celles que contient le fichier : un fichier ancien n'a pas les plus récentes. */
    private val present: Set<PoiCategory>,
    private val text: ByteArray,
    /** Place dans [categories], ou -1 si l'application ne connaît pas la catégorie. */
    private val kinds: ByteArray,
    private val lats: IntArray,
    private val lons: IntArray,
    /** Début, dans [text], de la quatrième colonne de chaque point. */
    private val details: IntArray,
) {
    /** Points de [wanted] dans la bande, dans l'ordre du trajet. */
    fun around(corridor: Corridor, wanted: Set<PoiCategory>): List<RoutePoi> {
        val found = mutableListOf<RoutePoi>()
        forEachCandidate(corridor, wanted) { i, position ->
            corridor.locate(position)?.let { found += RoutePoi(poi(i, position), it.distanceM, it.gapM) }
        }
        return found.sortedBy { it.distanceM }
    }

    /** Distances depuis le départ où le trajet passe près d'un point de [category], points incertains exclus. */
    fun passes(corridor: Corridor, category: PoiCategory): List<Double> {
        val found = mutableListOf<Double>()
        forEachCandidate(corridor, setOf(category)) { i, position ->
            if (text[details[i]] != UNCERTAIN) corridor.passes(position).mapTo(found) { it.distanceM }
        }
        return found.sorted()
    }

    /** Y a-t-il un point de [category] dans la bande ? `null` si le fichier ne connaît pas la catégorie. */
    fun hasAny(corridor: Corridor, category: PoiCategory): Boolean? {
        if (category !in present) return null
        forEachCandidate(corridor, setOf(category)) { _, position -> if (corridor.locate(position) != null) return true }
        return false
    }

    private inline fun forEachCandidate(corridor: Corridor, wanted: Set<PoiCategory>, action: (Int, LatLon) -> Unit) {
        val kept = BooleanArray(categories.size) { categories[it] in wanted }
        for (i in kinds.indices) {
            val kind = kinds[i].toInt()
            if (kind < 0 || !kept[kind]) continue
            val lat = lats[i] / UNITS
            val lon = lons[i] / UNITS
            if (corridor.mayContain(lat, lon)) action(i, LatLon(lat, lon))
        }
    }

    private fun poi(index: Int, position: LatLon): Poi {
        val start = details[index]
        val (uncertain, name, hours) = String(text, start, text.lineEnd(start) - start, Charsets.UTF_8).split('\t')
        return Poi(categories[kinds[index].toInt()], position, name.ifEmpty { null }, hours.ifEmpty { null }, uncertain == "?")
    }

    companion object {
        private const val MAGIC = "bifurk-poi"
        private const val VERSION = "1"
        private const val UNITS = 1e5
        private const val TAB = '\t'.code.toByte()
        private const val UNCERTAIN = '?'.code.toByte()
        private const val NEWLINE = '\n'.code.toByte()

        /** Ligne la plus courte : trois nombres d'un chiffre, cinq tabulations et la fin de ligne, parfois absente. */
        private const val MIN_LINE = 8

        /**
         * @param categories catégories connues : les points des autres sont ignorés ;
         * @throws IOException si le fichier est illisible, d'un autre format ou incomplet.
         */
        fun read(input: InputStream, categories: List<PoiCategory>): PoiFile {
            val text = GZIPInputStream(input).use { it.readBytes() }
            val headerEnd = text.lineEnd(0)
            val header = String(text, 0, headerEnd, Charsets.UTF_8).split('\t')
            if (header.size < 5 || header[0] != MAGIC || header[1] != VERSION) throw IOException("format inconnu")
            val known = header[4].split(',').map { id -> categories.indexOfFirst { it.id == id }.toByte() }
            val present = known.mapNotNull { categories.getOrNull(it.toInt()) }.toSet()
            val count = header[3].toIntOrNull()
            if (count == null || count !in 0..text.size / MIN_LINE) throw IOException("fichier incomplet")

            val kinds = ByteArray(count)
            val lats = IntArray(count)
            val lons = IntArray(count)
            val details = IntArray(count)
            val cursor = Cursor(text, headerEnd + 1)
            var lat = 0
            var lon = 0
            for (i in 0 until count) {
                if (cursor.position >= text.size) throw IOException("fichier incomplet")
                kinds[i] = known.getOrNull(cursor.number()) ?: throw IOException("ligne ${i + 2} illisible")
                lat += cursor.number()
                lon += cursor.number()
                lats[i] = lat
                lons[i] = lon
                details[i] = cursor.position
                if (cursor.skipLine() < 2) throw IOException("ligne ${i + 2} illisible")
            }
            if (cursor.position < text.size) throw IOException("fichier incomplet")
            return PoiFile(categories, present, text, kinds, lats, lons, details)
        }

        private fun ByteArray.lineEnd(start: Int): Int {
            var end = start
            while (end < size && this[end] != NEWLINE) end++
            return end
        }
    }

    /** Lecture sans créer de texte : il y a plus de 600 000 nombres dans le fichier. */
    private class Cursor(private val text: ByteArray, var position: Int) {
        /** Lit un entier et la tabulation qui le suit. */
        fun number(): Int {
            val negative = position < text.size && text[position] == '-'.code.toByte()
            if (negative) position++
            val start = position
            var value = 0
            while (position < text.size && text[position] != TAB) {
                val digit = text[position] - '0'.code
                if (digit !in 0..9 || position - start >= 9) throw IOException("nombre illisible")
                value = value * 10 + digit
                position++
            }
            if (position == start || position == text.size) throw IOException("nombre illisible")
            position++
            return if (negative) -value else value
        }

        /** Passe à la ligne suivante, et rend le nombre de tabulations rencontrées. */
        fun skipLine(): Int {
            var tabs = 0
            while (position < text.size && text[position] != NEWLINE) if (text[position++] == TAB) tabs++
            position++
            return tabs
        }
    }
}
