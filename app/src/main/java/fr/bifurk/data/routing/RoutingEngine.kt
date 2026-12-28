package fr.bifurk.data.routing

import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack

/** Moteur de calcul d'itinéraire (serveur BRouter distant). */
interface RoutingEngine {
    /** @throws RoutingException en cas d'échec, avec une cause exploitable par l'interface. */
    suspend fun route(request: RouteRequest): RoutedTrack
}

/** Échecs du calcul, chacun avec un message prêt à afficher. */
sealed class RoutingException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** Aucun serveur réglé, ou adresse invalide. */
    class NotConfigured(message: String) : RoutingException(message)

    /** Le serveur refuse la clé (401 ou 403). */
    class Unauthorized : RoutingException("Le serveur refuse la clé d'API. Vérifiez-la dans les réglages.")

    /** Un point du trajet est hors de la zone couverte par les données du serveur. */
    class OutOfArea(detail: String) :
        RoutingException("Ce trajet sort de la zone couverte par le serveur de routage ($detail).")

    /** Le serveur limite le nombre de calculs par minute (429). */
    class TooManyRequests : RoutingException("Le serveur reçoit trop de demandes. Réessayez dans un instant.")

    /** Le serveur a répondu par une erreur. */
    class Server(message: String) : RoutingException(message)

    /** Le serveur est injoignable (réseau, délai dépassé). */
    class Network(cause: Throwable) :
        RoutingException("Serveur de routage injoignable. Vérifiez la connexion et l'adresse du serveur.", cause)
}
