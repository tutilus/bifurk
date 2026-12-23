package fr.bifurk.data.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Écrit les fichiers GPX, sans permission de stockage. Les adresses sont des URI `content://`. */
interface GpxFiles {
    /** Écrit dans le document que l'utilisateur vient de créer. @throws IOException */
    suspend fun save(uri: String, content: String)

    /** Prépare un fichier temporaire à partager. @return son adresse. @throws IOException */
    suspend fun share(fileName: String, content: String): String
}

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

    override suspend fun share(fileName: String, content: String): String = withContext(Dispatchers.IO) {
        // Un seul fichier partagé à la fois : le précédent est effacé.
        val folder = File(context.cacheDir, SHARED_FOLDER)
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw IOException("dossier de partage inaccessible")
        val file = File(folder, fileName)
        file.writeText(content)
        FileProvider.getUriForFile(context, "${context.packageName}.files", file).toString()
    }

    private companion object {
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
