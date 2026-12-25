package fr.bifurk.data.poi

import fr.bifurk.analysis.Corridor
import fr.bifurk.data.net.await
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.RoutePoi
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** Points d'intérêt gardés sur le téléphone ; seul [download] utilise le réseau. */
interface PoiStore {
    val categories: List<PoiCategory>

    /** Ancienneté du fichier téléchargé, en millisecondes ; `null` s'il n'y en a pas. */
    suspend fun age(): Long?

    /** Télécharge la dernière version. En cas d'échec ([IOException]), la précédente reste en place. */
    suspend fun download()

    /** Points à moins de [radiusM] mètres du tracé, dans l'ordre du trajet. */
    suspend fun around(track: List<TrackPoint>, radiusM: Int, categories: Set<PoiCategory>): List<RoutePoi>
}

class FilePoiStore(
    private val client: OkHttpClient,
    private val url: String,
    private val file: File,
    override val categories: List<PoiCategory>,
    private val now: () -> Long = System::currentTimeMillis,
) : PoiStore {

    override suspend fun age(): Long? = withContext(Dispatchers.IO) {
        if (file.exists()) (now() - file.lastModified()).coerceAtLeast(0) else null
    }

    override suspend fun download() = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val part = File.createTempFile("poi", ".part", file.parentFile)
        try {
            client.newCall(Request.Builder().url(url).build()).await().use { response ->
                if (!response.isSuccessful) throw IOException("réponse ${response.code}")
                val body = response.body ?: throw IOException("réponse vide")
                part.outputStream().use { body.byteStream().copyTo(it) }
            }
            // Lecture complète : un fichier tronqué ou d'un autre format ne remplace pas le précédent.
            PoiFile.read(part.inputStream(), categories, select = { _, _ -> null as Unit? })
            coroutineContext.ensureActive()
            part.setLastModified(now())
            if (!part.renameTo(file)) throw IOException("fichier non remplacé")
        } finally {
            part.delete()
        }
    }

    override suspend fun around(track: List<TrackPoint>, radiusM: Int, categories: Set<PoiCategory>): List<RoutePoi> =
        withContext(Dispatchers.IO) {
            val corridor = Corridor(track, radiusM.toDouble())
            val found = mutableListOf<RoutePoi>()
            PoiFile.read(
                file.inputStream(),
                this@FilePoiStore.categories,
                select = { category, position -> if (category in categories) corridor.locate(position) else null },
                onPoi = { poi, hit -> found += RoutePoi(poi, hit.distanceM, hit.gapM) },
            )
            found.sortedBy { it.distanceM }
        }
}
