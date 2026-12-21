package fr.bifurk.data.settings

import kotlinx.coroutines.flow.Flow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Serveur de routage choisi par l'utilisateur. Aucun serveur par défaut : l'adresse et la clé sont
 * saisies dans les réglages et ne figurent ni dans l'APK ni dans le dépôt.
 */
data class RoutingServer(val url: String = "", val apiKey: String = "") {
    val isConfigured get() = url.isNotBlank()
}

/** Hôtes du serveur de développement, seuls autorisés en HTTP sans chiffrement. */
val DEV_HOSTS = setOf("10.0.2.2", "127.0.0.1", "localhost")

sealed interface ServerUrlCheck {
    data class Valid(val url: HttpUrl) : ServerUrlCheck
    data class Invalid(val reason: String) : ServerUrlCheck
}

/** Vérifie l'adresse saisie : HTTPS obligatoire, sauf pour le serveur de développement local. */
fun checkServerUrl(input: String): ServerUrlCheck {
    val text = input.trim()
    if (text.isEmpty()) return ServerUrlCheck.Invalid("Saisissez l'adresse du serveur.")
    val url = text.toHttpUrlOrNull()
        ?: return ServerUrlCheck.Invalid("Adresse invalide. Exemple : https://routage.exemple.fr")
    if (!url.isHttps && url.host !in DEV_HOSTS) {
        return ServerUrlCheck.Invalid("L'adresse doit commencer par https:// : la clé ne doit pas circuler en clair.")
    }
    if (url.query != null || url.fragment != null) {
        return ServerUrlCheck.Invalid("Indiquez seulement l'adresse du serveur, sans paramètres.")
    }
    return ServerUrlCheck.Valid(url)
}

interface RoutingServerStore {
    val routingServer: Flow<RoutingServer>
    suspend fun saveRoutingServer(server: RoutingServer)
}
