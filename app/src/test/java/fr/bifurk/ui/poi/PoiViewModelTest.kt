package fr.bifurk.ui.poi

import fr.bifurk.analysis.DryStretch
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.settings.PoiPreferences
import fr.bifurk.data.settings.PoiPreferencesStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Poi
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.RoutePoi
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PoiViewModelTest {
    private val water = PoiCategory("water", "Points d'eau", "Point d'eau")
    private val cafe = PoiCategory("cafe", "Cafés", "Café")
    private val track = RoutedTrack(listOf(TrackPoint(48.0, 2.0, null), TrackPoint(48.1, 2.0, null)), emptyList(), 11_000)

    private inner class FakeStore : PoiStore {
        override val categories = listOf(water, cafe, PoiCategory("campsite", "Campings", "Camping"))
        var age: Long? = null
        var downloads = 0
        var broken = false
        var radius = 0
        var passes = listOf<Double>()
        var campsite: Boolean? = false
        override suspend fun hasNear(position: LatLon, radiusM: Int, category: PoiCategory) = campsite
        override suspend fun passes(track: List<TrackPoint>, radiusM: Int, category: PoiCategory): List<Double> {
            if (broken) throw IOException("illisible")
            return passes
        }
        override suspend fun age() = age
        override suspend fun download() {
            downloads++
            if (broken) throw IOException("hors ligne")
            age = 0
        }
        override suspend fun around(track: List<TrackPoint>, radiusM: Int, categories: Set<PoiCategory>): List<RoutePoi> {
            radius = radiusM
            return listOf(water, cafe).filter { it in categories }.map { RoutePoi(Poi(it, LatLon(48.05, 2.0)), 5_000.0, 0.0) }
        }
    }

    private val store = FakeStore()
    private val consents = object : ConsentStore {
        override val consents = MutableStateFlow(NetworkConsents(routing = true, answered = true))
        override suspend fun saveConsents(consents: NetworkConsents) {
            this.consents.value = consents
        }
    }
    private val preferences = object : PoiPreferencesStore {
        override val poiPreferences = MutableStateFlow(PoiPreferences())
        override suspend fun updatePoiPreferences(change: (PoiPreferences) -> PoiPreferences) = poiPreferences.update(change)
    }

    private fun viewModel() = PoiViewModel(store, preferences, consents).also { it.setTrack(track) }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `rien n'est téléchargé sans accord`() = runTest {
        val vm = viewModel()
        vm.toggle()
        assertTrue(vm.state.value.asking)
        vm.refuseDownload()
        assertFalse(vm.state.value.asking)
        assertFalse(vm.state.value.shown)
        assertEquals(0, store.downloads)
        assertFalse(consents.consents.value.poi)
    }

    @Test
    fun `l'accord télécharge puis affiche, sans toucher aux autres accords`() = runTest {
        val vm = viewModel()
        vm.toggle()
        vm.acceptDownload()
        assertEquals(PoiStatus.Ready(500), vm.state.value.status)
        assertEquals(2, vm.state.value.pois.size)
        assertEquals(NetworkConsents(routing = true, poi = true, answered = true), consents.consents.value)
        vm.toggle()
        assertFalse(vm.state.value.shown)
        assertTrue(vm.state.value.pois.isEmpty())
    }

    @Test
    fun `un fichier déjà présent sert même sans accord, et n'est pas mis à jour`() = runTest {
        store.age = PoiViewModel.MAX_AGE_MS + 1
        val vm = viewModel()
        vm.toggle()
        assertEquals(2, vm.state.value.pois.size)
        assertEquals(0, store.downloads)
    }

    @Test
    fun `un fichier ancien est mis à jour, un échec ne gêne pas`() = runTest {
        store.age = PoiViewModel.MAX_AGE_MS + 1
        store.broken = true
        consents.saveConsents(consents.consents.value.copy(poi = true))
        val vm = viewModel()
        vm.toggle()
        assertEquals(1, store.downloads)
        assertEquals(PoiStatus.Ready(500), vm.state.value.status)
        assertEquals(2, vm.state.value.pois.size)
    }

    @Test
    fun `après un échec, réessayer télécharge de nouveau`() = runTest {
        store.broken = true
        val vm = viewModel()
        vm.toggle()
        vm.acceptDownload()
        assertTrue(vm.state.value.status is PoiStatus.Failed)
        store.broken = false
        vm.retry()
        assertEquals(PoiStatus.Ready(500), vm.state.value.status)
    }

    @Test
    fun `l'alerte sur l'eau vient même si les points sont masqués, selon le seuil`() = runTest {
        store.passes = listOf(2_000.0)
        val vm = viewModel()
        assertNull("sans fichier, on ne sait rien", vm.state.value.water)
        store.age = 0
        preferences.updatePoiPreferences { it.copy(waterGapKm = 9) }
        assertFalse(vm.state.value.shown)
        assertEquals(WaterAlert(listOf(DryStretch(2_000.0, 11_000.0)), 500), vm.state.value.water)
        preferences.updatePoiPreferences { it.copy(waterGapKm = 10) }
        assertNull(vm.state.value.water)
        store.passes = emptyList()
        vm.toggle()
        assertEquals(11_000.0, vm.state.value.water!!.stretches.single().lengthM, 0.0)
        preferences.updatePoiPreferences { it.copy(waterGapKm = 0) }
        assertNull(vm.state.value.water)
    }

    @Test
    fun `l'alerte sur les campings ne vient que pour un long trajet, avec un fichier qui les connaît`() = runTest {
        store.age = 0
        val vm = viewModel()
        assertNull("trajet court", vm.state.value.noCampsiteKm)
        val far = RoutedTrack(listOf(TrackPoint(48.0, 2.0, null), TrackPoint(48.6, 2.0, null)), emptyList(), 67_000)
        vm.setTrack(far)
        assertEquals(5, vm.state.value.noCampsiteKm)
        vm.setTrack(far.copy(points = far.points + far.points.first()))
        assertNull("boucle", vm.state.value.noCampsiteKm)
        store.campsite = null
        vm.setTrack(far)
        assertNull("fichier ancien", vm.state.value.noCampsiteKm)
        store.campsite = true
        preferences.updatePoiPreferences { it.copy(campsiteKm = 8) }
        assertNull("camping proche", vm.state.value.noCampsiteKm)
        store.campsite = false
        preferences.updatePoiPreferences { it.copy(campsiteKm = 0) }
        assertNull("désactivée", vm.state.value.noCampsiteKm)
    }

    @Test
    fun `l'alerte disparaît avec le trajet`() = runTest {
        store.age = 0
        preferences.updatePoiPreferences { it.copy(waterGapKm = 5) }
        val vm = viewModel()
        assertTrue(vm.state.value.water != null)
        vm.setTrack(null)
        assertNull(vm.state.value.water)
    }

    @Test
    fun `catégories, distance et trajet relancent la recherche`() = runTest {
        store.age = 0
        val vm = viewModel()
        vm.toggle()
        vm.select(1)
        assertEquals(cafe, vm.state.value.selected?.poi?.category)
        preferences.updatePoiPreferences { it.copy(hidden = setOf("cafe"), radiusM = 300) }
        assertEquals(listOf(water), vm.state.value.pois.map { it.poi.category })
        assertEquals(300, store.radius)
        assertNull(vm.state.value.selected)
        vm.setTrack(null)
        assertFalse(vm.state.value.shown)
        vm.setTrack(track)
        assertEquals(1, vm.state.value.pois.size)
    }
}
