package fr.bifurk.data.settings

import kotlinx.coroutines.flow.Flow

/** Type de vélo choisi, mémorisé d'une utilisation à l'autre. */
interface BikeStore {
    /** Identifiant dans `bikes.json` ; `null` tant que rien n'a été choisi. */
    val bikeId: Flow<String?>
    suspend fun saveBike(id: String)
}
