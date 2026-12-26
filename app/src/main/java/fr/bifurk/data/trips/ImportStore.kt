package fr.bifurk.data.trips

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.bifurk.data.routing.TrackCodec
import fr.bifurk.model.ImportedTrack
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Singleton

/** @property locked affiché tel quel, pas encore recalculé par Bifurk. */
data class CurrentImport(val imported: ImportedTrack, val locked: Boolean)

/** Garde le tracé importé affiché d'une ouverture de l'application à l'autre, même jamais enregistré. */
interface ImportStore {
    suspend fun load(): CurrentImport?

    /** `null` : il n'y a plus de tracé importé. */
    suspend fun save(current: CurrentImport?)
}

class FileImportStore(private val file: File) : ImportStore {
    override suspend fun load(): CurrentImport? = withContext(Dispatchers.IO) {
        try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val locked = input.readBoolean()
                val name = input.readUTF()
                val places = List(2) { Place(input.readUTF(), input.readUTF(), LatLon(input.readDouble(), input.readDouble())) }
                TrackCodec.decode(input.readBytes())?.let { CurrentImport(ImportedTrack(name, places, it), locked) }
            }
        } catch (_: IOException) {
            null
        }
    }

    override suspend fun save(current: CurrentImport?) = withContext(Dispatchers.IO) {
        if (current == null) {
            file.delete()
            return@withContext
        }
        try {
            file.parentFile?.mkdirs()
            // Remplacé d'un coup : une écriture interrompue ne laisse pas de fichier tronqué.
            val part = File(file.path + ".part")
            DataOutputStream(part.outputStream().buffered()).use { out ->
                out.writeBoolean(current.locked)
                out.writeUTF(current.imported.name)
                listOf(current.imported.places.first(), current.imported.places.last()).forEach {
                    out.writeUTF(it.title)
                    out.writeUTF(it.detail)
                    out.writeDouble(it.position.lat)
                    out.writeDouble(it.position.lon)
                }
                out.write(TrackCodec.encode(current.imported.track))
            }
            part.renameTo(file)
        } catch (_: IOException) {
            // Disque plein : le tracé reste affiché, il ne sera pas retrouvé au redémarrage.
        }
        Unit
    }
}

@Module
@InstallIn(SingletonComponent::class)
object ImportModule {
    @Provides
    @Singleton
    fun provideImportStore(@ApplicationContext context: Context): ImportStore = FileImportStore(File(context.filesDir, "import/current.bin"))
}
