package fr.bifurk.data.export

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.bifurk.gpx.GpxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Écrit les fichiers GPX, sans permission de stockage. Les adresses sont des URI `content://`. */
interface GpxFiles {
    /** Écrit dans le document que l'utilisateur vient de créer. @throws IOException */
    suspend fun save(uri: String, content: String)

    /** Prépare un fichier temporaire à partager. @return son adresse. @throws IOException */
    suspend fun share(fileName: String, content: String): String = shareAll(listOf(GpxFile(fileName, content))).single()

    /** Prépare plusieurs fichiers temporaires à partager ensemble. @return leurs adresses. @throws IOException */
    suspend fun shareAll(files: List<GpxFile>): List<String>

    /**
     * Crée les fichiers dans un dossier choisi par l'utilisateur ; un nom déjà pris est complété, rien n'est remplacé.
     * @throws IOException
     */
    suspend fun saveAll(folder: String, files: List<GpxFile>)

    /** Lit un fichier choisi, ou reçu d'une autre application. @throws IOException */
    suspend fun read(uri: String): ReceivedFile
}

data class GpxFile(val name: String, val content: String)

/** @property name nom du fichier, si l'application d'origine le donne. */
class ReceivedFile(val name: String?, val bytes: ByteArray)

class AndroidGpxFiles @Inject constructor(@ApplicationContext private val context: Context) : GpxFiles {
    override suspend fun save(uri: String, content: String) = withContext(Dispatchers.IO) {
        try {
            // « wt » : remplacer un fichier existant plus long ne doit pas en laisser la fin.
            val stream = context.contentResolver.openOutputStream(Uri.parse(uri), "wt") ?: throw IOException("document inaccessible")
            stream.use { it.write(content.toByteArray()) }
        } catch (e: SecurityException) {
            throw IOException(e)
        }
    }

    override suspend fun shareAll(files: List<GpxFile>): List<String> = withContext(Dispatchers.IO) {
        // Un seul partage à la fois : le précédent est effacé.
        val folder = File(context.cacheDir, SHARED_FOLDER)
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw IOException("dossier de partage inaccessible")
        files.map { (name, content) ->
            val file = File(folder, name)
            file.writeText(content)
            FileProvider.getUriForFile(context, "${context.packageName}.files", file).toString()
        }
    }

    override suspend fun saveAll(folder: String, files: List<GpxFile>) = withContext(Dispatchers.IO) {
        try {
            val tree = Uri.parse(folder)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            files.forEach { (name, content) ->
                val uri = DocumentsContract.createDocument(context.contentResolver, parent, GPX_MIME, name)
                    ?: throw IOException("document non créé")
                save(uri.toString(), content)
            }
        } catch (e: IOException) {
            throw e
        } catch (e: RuntimeException) {
            throw IOException(e)
        }
    }

    override suspend fun read(uri: String): ReceivedFile = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        // Une autre application ne doit pas pouvoir désigner un fichier privé de Bifurk (« file:// »).
        if (source.scheme != ContentResolver.SCHEME_CONTENT) throw IOException("adresse refusée")
        try {
            val stream = context.contentResolver.openInputStream(source) ?: throw IOException("document inaccessible")
            val bytes = stream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    if (out.size() > MAX_READ) throw GpxException("Ce fichier est trop gros (plus de ${MAX_READ / 1_000_000} Mo).")
                }
                out.toByteArray()
            }
            val name = context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
            }
            ReceivedFile(name, bytes)
        } catch (e: IOException) {
            throw e
        } catch (e: RuntimeException) {
            // Permission expirée, ou application d'origine défaillante.
            throw IOException(e)
        }
    }

    private companion object {
        const val GPX_MIME = "application/gpx+xml"
        const val MAX_READ = 30_000_000

        /** Déclaré dans `res/xml/shared_files.xml`. */
        const val SHARED_FOLDER = "gpx"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ExportModule {
    @Binds
    abstract fun bindGpxFiles(files: AndroidGpxFiles): GpxFiles
}
