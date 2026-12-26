package fr.bifurk.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val testScope = TestScope(UnconfinedTestDispatcher())

    private fun repository() = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = testScope.backgroundScope) {
            tmp.newFile("settings.preferences_pb").also { it.delete() }
        },
    )

    @Test
    fun `par défaut aucun consentement n'est donné`() = testScope.runTest {
        val consents = repository().consents.first()
        assertEquals(NetworkConsents(), consents)
        assertFalse(consents.answered)
    }

    @Test
    fun `les consentements enregistrés sont relus et marqués comme répondus`() = testScope.runTest {
        val repo = repository()
        repo.saveConsents(NetworkConsents(mapTiles = true, geocoding = false, routing = true))
        assertEquals(
            NetworkConsents(mapTiles = true, geocoding = false, routing = true, answered = true),
            repo.consents.first(),
        )
    }

    @Test
    fun `le vélo choisi est relu, sans toucher aux consentements`() = testScope.runTest {
        val repo = repository()
        assertEquals(null, repo.bikeId.first())
        repo.saveBike("GRAVEL")
        assertEquals("GRAVEL", repo.bikeId.first())
        assertEquals(NetworkConsents(), repo.consents.first())
    }

    @Test
    fun `l'affichage des points d'intérêt est relu`() = testScope.runTest {
        val repo = repository()
        assertEquals(PoiPreferences(shown = false, hidden = emptySet(), radiusM = 500, waterGapKm = 30, campsiteKm = 5), repo.poiPreferences.first())
        repo.updatePoiPreferences { it.copy(shown = true, hidden = setOf("cafe")) }
        repo.updatePoiPreferences { it.copy(radiusM = 300, waterGapKm = 0, campsiteKm = 8) }
        assertEquals(PoiPreferences(shown = true, hidden = setOf("cafe"), radiusM = 300, waterGapKm = 0, campsiteKm = 8), repo.poiPreferences.first())
    }
}
