package fr.bifurk.data.poi

import fr.bifurk.model.LatLon
import fr.bifurk.model.Poi
import fr.bifurk.model.PoiCategory
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Lecture du fichier produit par `poi/build.py` (format décrit dans `poi/README.md`). */
internal object PoiFile {
    private const val MAGIC = "bifurk-poi"
    private const val VERSION = "1"

    /**
     * Parcourt le fichier sans le garder en mémoire ; seuls les points retenus par [select] sont créés.
     *
     * @param categories catégories connues : les points des autres sont ignorés ;
     * @param select reçoit la catégorie et la position, et rend `null` pour écarter le point ;
     * @throws IOException si le fichier est illisible, d'un autre format ou incomplet.
     */
    fun <T : Any> read(
        input: InputStream,
        categories: List<PoiCategory>,
        select: (PoiCategory, LatLon) -> T?,
        onPoi: (Poi, T) -> Unit = { _, _ -> },
    ) {
        GZIPInputStream(input).bufferedReader().use { reader ->
            val header = reader.readLine()?.split('\t').orEmpty()
            if (header.size < 5 || header[0] != MAGIC || header[1] != VERSION) throw IOException("format inconnu")
            val known = header[4].split(',').map { id -> categories.find { it.id == id } }
            var lat = 0
            var lon = 0
            var count = 0
            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    val cells = line.split('\t')
                    lat += cells[1].toInt()
                    lon += cells[2].toInt()
                    count++
                    val category = known[cells[0].toInt()] ?: continue
                    val position = LatLon(lat / 1e5, lon / 1e5)
                    val kept = select(category, position) ?: continue
                    val poi = Poi(category, position, cells[4].ifEmpty { null }, cells[5].ifEmpty { null }, cells[3] == "?")
                    onPoi(poi, kept)
                }
            } catch (e: IndexOutOfBoundsException) {
                throw IOException("ligne ${count + 1} illisible", e)
            } catch (e: IllegalArgumentException) {
                throw IOException("ligne ${count + 1} illisible", e)
            }
            if (count != header[3].toIntOrNull()) throw IOException("fichier incomplet")
        }
    }
}
