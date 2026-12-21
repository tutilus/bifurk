package fr.bifurk.data.geocoding

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.serialization.Serializable

/** Réponse GeoJSON de Photon (`/api`), réduite aux champs utiles. */
@Serializable
internal data class PhotonResponse(val features: List<PhotonFeature> = emptyList())

@Serializable
internal data class PhotonFeature(val geometry: PhotonGeometry, val properties: PhotonProperties = PhotonProperties())

@Serializable
internal data class PhotonGeometry(val coordinates: List<Double>)

@Serializable
internal data class PhotonProperties(
    val name: String? = null,
    val housenumber: String? = null,
    val street: String? = null,
    val postcode: String? = null,
    val city: String? = null,
    val district: String? = null,
    val county: String? = null,
    val state: String? = null,
    val country: String? = null,
)

/** Convertit la réponse en lieux affichables : libellés lisibles, doublons retirés. */
internal fun PhotonResponse.toPlaces(): List<Place> =
    features.mapNotNull { it.toPlace() }.distinctBy { it.title to it.detail }

private const val HOME_COUNTRY = "France"

internal fun PhotonFeature.toPlace(): Place? {
    val (lon, lat) = geometry.coordinates.takeIf { it.size >= 2 } ?: return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    val p = properties
    val streetLine = listOfNotNull(p.housenumber, p.street).joinToString(" ").ifBlank { null }
    val locality = p.city ?: p.district ?: p.county
    val title = p.name ?: streetLine ?: locality ?: p.state ?: p.country ?: return null
    val cityLine = listOfNotNull(p.postcode, locality.takeIf { it != title }).joinToString(" ").ifBlank { null }
    val detail = listOfNotNull(
        streetLine.takeIf { it != title },
        cityLine,
        p.country.takeIf { it != HOME_COUNTRY && it != title },
    ).joinToString(", ")
    return Place(title, detail, LatLon(lat, lon))
}
