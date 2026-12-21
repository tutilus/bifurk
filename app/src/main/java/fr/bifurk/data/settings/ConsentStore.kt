package fr.bifurk.data.settings

import kotlinx.coroutines.flow.Flow

/** Lecture et enregistrement des consentements réseau (implémenté par [SettingsRepository]). */
interface ConsentStore {
    val consents: Flow<NetworkConsents>
    suspend fun saveConsents(consents: NetworkConsents)
}
