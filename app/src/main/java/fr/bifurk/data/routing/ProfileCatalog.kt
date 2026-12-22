package fr.bifurk.data.routing

import fr.bifurk.analysis.BikeSpeeds
import fr.bifurk.analysis.GradeFactor
import fr.bifurk.model.BikeType
import fr.bifurk.model.RouteVariant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Profil du moteur (fichier `.brf` sans extension) et valeurs de ses variables. */
data class ProfileRef(val name: String, val overrides: Map<String, String>)

/**
 * Traduit un couple (variante, vélo) en profil du moteur, d'après `catalog.json` et `bikes.json`.
 * Ajouter une variante ou un vélo se fait dans ces fichiers, sans toucher au code.
 */
class ProfileCatalog private constructor(
    private val brfByVariant: Map<RouteVariant, String>,
    private val overridesByBike: Map<BikeType, Map<String, String>>,
    private val speedsByBike: Map<BikeType, BikeSpeeds>,
    val defaultBike: BikeType,
) {
    /** Dans l'ordre d'affichage. */
    val variants: List<RouteVariant> = brfByVariant.keys.toList()
    val bikes: List<BikeType> = overridesByBike.keys.toList()

    fun resolve(variant: RouteVariant, bike: BikeType): ProfileRef = ProfileRef(
        name = brfByVariant.getValue(variant).removeSuffix(".brf"),
        overrides = overridesByBike.getValue(bike),
    )

    /** Vitesses du vélo, pour l'estimation de la durée. */
    fun speeds(bike: BikeType): BikeSpeeds = speedsByBike.getValue(bike)

    @Serializable
    private data class CatalogFile(
        val variants: List<VariantEntry>,
        val bikeOverrides: Map<String, Map<String, String>> = emptyMap(),
    )

    @Serializable
    private data class VariantEntry(val id: String, val label: String, val brf: String)

    @Serializable
    private data class BikesFile(val default: String, val gradeFactors: List<GradeFactor>, val bikes: List<BikeEntry>)

    @Serializable
    private data class BikeEntry(
        val id: String,
        val label: String,
        val flatKmh: Double,
        val minKmh: Double,
        val maxKmh: Double,
        /** Remplace la table commune (assistance électrique, par exemple). */
        val gradeFactors: List<GradeFactor>? = null,
    )

    companion object {
        /** @throws IllegalArgumentException si les fichiers sont invalides ou incohérents. */
        fun parse(json: Json, catalog: String, bikes: String): ProfileCatalog {
            val c = json.decodeFromString<CatalogFile>(catalog)
            val b = json.decodeFromString<BikesFile>(bikes)
            require(c.variants.isNotEmpty()) { "catalog.json : aucune variante" }
            require(c.variants.distinctBy { it.id }.size == c.variants.size) { "catalog.json : variante en double" }
            require(b.bikes.distinctBy { it.id }.size == b.bikes.size) { "bikes.json : vélo en double" }
            val unknown = c.bikeOverrides.keys - b.bikes.map { it.id }.toSet()
            require(unknown.isEmpty()) { "catalog.json : vélos inconnus $unknown" }
            val byBike = b.bikes.associate { e ->
                BikeType(e.id, e.label) to c.bikeOverrides[e.id].orEmpty()
            }
            return ProfileCatalog(
                brfByVariant = c.variants.associate { RouteVariant(it.id, it.label) to it.brf },
                overridesByBike = byBike,
                speedsByBike = b.bikes.associate { e ->
                    BikeType(e.id, e.label) to BikeSpeeds(e.flatKmh, e.minKmh, e.maxKmh, e.gradeFactors ?: b.gradeFactors)
                },
                defaultBike = requireNotNull(byBike.keys.find { it.id == b.default }) {
                    "bikes.json : vélo par défaut inconnu « ${b.default} »"
                },
            )
        }
    }
}
