package fr.bifurk.data.poi

import fr.bifurk.analysis.Corridor
import fr.bifurk.data.net.await
import fr.bifurk.model.LatLon
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.RoutePoi
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.lang.ref.SoftReference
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

    /**
     * Distances depuis le départ, croissantes, où le tracé passe à moins de [radiusM] mètres d'un point de [category].
     * Un aller-retour passe deux fois devant le même. Les points incertains ne comptent pas.
     */
    suspend fun passes(track: List<TrackPoint>, radiusM: Int, category: PoiCategory): List<Double>

    /** Y a-t-il un point de [category] à moins de [radiusM] mètres ? `null` si le fichier est antérieur à la catégorie. */
    suspend fun hasNear(position: LatLon, radiusM: Int, category: PoiCategory): Boolean?
}

class FilePoiStore(
    private val client: OkHttpClient,
    private val url: String,
    private val file: File,
    override val categories: List<PoiCategory>,
    private val now: () -> Long = System::currentTimeMillis,
) : PoiStore {

    private val mutex = Mutex()

    /** Fichier déjà lu, qu'Android peut reprendre s'il manque de mémoire : il sera alors relu. */
    private var loaded: SoftReference<PoiFile>? = null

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
            val read = PoiFile.read(part.inputStream(), categories)
            coroutineContext.ensureActive()
            part.setLastModified(now())
            mutex.withLock {
                if (!part.renameTo(file)) throw IOException("fichier non remplacé")
                loaded = SoftReference(read)
            }
        } finally {
            part.delete()
        }
    }

    override suspend fun around(track: List<TrackPoint>, radiusM: Int, categories: Set<PoiCategory>): List<RoutePoi> =
        withContext(Dispatchers.Default) {
            val points = load()
            points.around(Corridor(track, radiusM.toDouble()), categories)
        }

    override suspend fun passes(track: List<TrackPoint>, radiusM: Int, category: PoiCategory): List<Double> =
        withContext(Dispatchers.Default) {
            val points = load()
            points.passes(Corridor(track, radiusM.toDouble()), category)
        }

    override suspend fun hasNear(position: LatLon, radiusM: Int, category: PoiCategory): Boolean? =
        withContext(Dispatchers.Default) { load().hasAny(Corridor.around(position, radiusM.toDouble()), category) }

    private suspend fun load(): PoiFile = mutex.withLock {
        loaded?.get() ?: withContext(Dispatchers.IO) { PoiFile.read(file.inputStream(), categories) }.also { loaded = SoftReference(it) }
    }
}
