package fr.bifurk.ui.planning

import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.geocoding.GeocodingException
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.settings.ConsentStore
import kotlinx.coroutines.flow.MutableStateFlow
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlanningViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private val gare = Place("Gare de Lyon", "75012 Paris", LatLon(48.8443, 2.3733))
    private val cloud = Place("Saint-Cloud", "92210", LatLon(48.8449, 2.2193))

    private class FakeGeocoder : Geocoder {
        val queries = mutableListOf<String>()
        var near: LatLon? = null
        var answer: () -> List<Place> = { emptyList() }
        override suspend fun search(query: String, near: LatLon?, limit: Int): List<Place> {
            queries += query
            this.near = near
            return answer()
        }
    }

    private class FakeConsents : ConsentStore {
        override val consents = MutableStateFlow(NetworkConsents())
        override suspend fun saveConsents(consents: NetworkConsents) {
            this.consents.value = consents
        }
    }

    private val geocoder = FakeGeocoder()
    private val settings = FakeConsents()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(geocoding: Boolean = true): PlanningViewModel {
        settings.saveConsents(NetworkConsents(geocoding = geocoding, answered = true))
        return PlanningViewModel(geocoder, settings)
    }

    @Test
    fun `la recherche attend la fin de la frappe et n'envoie que la dernière saisie`() = scope.runTest {
        val vm = viewModel()
        geocoder.answer = { listOf(gare) }
        advanceUntilIdle()
        vm.edit(Endpoint.START)
        vm.onQueryChange("gar")
        advanceTimeBy(100)
        vm.onQueryChange("gare de")
        advanceTimeBy(100)
        vm.onQueryChange("gare de lyon")
        advanceUntilIdle()
        assertEquals(listOf("gare de lyon"), geocoder.queries)
        assertEquals(SearchState.Results(listOf(gare)), vm.state.value.search)
    }

    @Test
    fun `moins de trois caractères, rien n'est envoyé`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(Endpoint.START)
        vm.onQueryChange("ga ")
        advanceUntilIdle()
        assertTrue(geocoder.queries.isEmpty())
        assertEquals(SearchState.TooShort, vm.state.value.search)
    }

    @Test
    fun `sans consentement rien n'est envoyé, et l'activer relance la recherche`() = scope.runTest {
        val vm = viewModel(geocoding = false)
        advanceUntilIdle()
        vm.edit(Endpoint.END)
        vm.onQueryChange("saint-cloud")
        advanceUntilIdle()
        assertTrue(geocoder.queries.isEmpty())

        geocoder.answer = { listOf(cloud) }
        vm.enableGeocoding()
        advanceUntilIdle()
        assertTrue(settings.consents.first().geocoding)
        assertEquals(listOf("saint-cloud"), geocoder.queries)
        assertEquals(SearchState.Results(listOf(cloud)), vm.state.value.search)
    }

    @Test
    fun `la recherche est orientée par le centre de la carte`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onMapMoved(LatLon(45.76, 4.84))
        vm.edit(Endpoint.START)
        vm.onQueryChange("bellecour")
        advanceUntilIdle()
        assertEquals(LatLon(45.76, 4.84), geocoder.near)
    }

    @Test
    fun `choisir un lieu remplit le champ édité et replie le panneau`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(Endpoint.END)
        vm.select(cloud)
        val s = vm.state.value
        assertEquals(cloud, s.end)
        assertNull(s.start)
        assertNull(s.editing)
        assertEquals("", s.query)
    }

    @Test
    fun `inverser échange départ et arrivée`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(Endpoint.START); vm.select(gare)
        vm.edit(Endpoint.END); vm.select(cloud)
        vm.swap()
        assertEquals(cloud, vm.state.value.start)
        assertEquals(gare, vm.state.value.end)
    }

    @Test
    fun `une panne réseau donne un message, sans plantage`() = scope.runTest {
        val vm = viewModel()
        geocoder.answer = { throw GeocodingException("503") }
        advanceUntilIdle()
        vm.edit(Endpoint.START)
        vm.onQueryChange("rivoli")
        advanceUntilIdle()
        assertTrue(vm.state.value.search is SearchState.Failed)
    }

    @Test
    fun `aucun résultat`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(Endpoint.START)
        vm.onQueryChange("zzzzzz")
        advanceUntilIdle()
        assertEquals(SearchState.NoResult, vm.state.value.search)
    }
}
