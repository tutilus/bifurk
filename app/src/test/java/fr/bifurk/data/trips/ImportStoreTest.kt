package fr.bifurk.data.trips

import fr.bifurk.model.ImportedTrack
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ImportStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `tracé importé relu, effacé, fichier abîmé ignoré`() = runTest {
        val file = File(folder.root, "import/current.bin")
        val store = FileImportStore(file)
        assertNull(store.load())
        val ends = listOf(Place("Été", "", LatLon(48.1, 2.1)), Place("Quai", "Paris", LatLon(48.2, 2.2)))
        val track = RoutedTrack(listOf(TrackPoint(48.1, 2.1, 35.5), TrackPoint(48.2, 2.2, null)), emptyList(), 13_300)
        val current = CurrentImport(ImportedTrack("Loire à vélo", ends, track), locked = true)
        store.save(current)
        assertEquals(current, store.load())
        file.writeBytes(file.readBytes().copyOf(60))
        assertNull(store.load())
        store.save(null)
        assertNull(store.load())
    }
}
