package fr.bifurk.model

/** Version proposée d'un itinéraire (sécurisée, courte…), définie dans `profiles/catalog.json`. */
data class RouteVariant(val id: String, val label: String)

/** Type de vélo, défini dans `profiles/bikes.json`. */
data class BikeType(val id: String, val label: String)
