package fr.bifurk.ui.poi

import androidx.compose.ui.graphics.vector.ImageVector
import fr.bifurk.model.Poi
import fr.bifurk.ui.theme.BifurkIcons

/** Icône de chaque catégorie de `poi/categories.json`. */
object PoiIcons {
    private const val TAP = "tap"

    /** Icônes à préparer pour la carte, par clé. */
    val all: Map<String, ImageVector> = mapOf(
        "water" to BifurkIcons.Drop,
        TAP to BifurkIcons.Tap,
        "restaurant" to BifurkIcons.Cutlery,
        "bakery" to BifurkIcons.Bread,
        "cafe" to BifurkIcons.Cup,
        "toilets" to BifurkIcons.Toilet,
        "campsite" to BifurkIcons.Tent,
        "other" to BifurkIcons.Pin,
    )

    /** Potabilité non indiquée : un robinet plutôt qu'une goutte. */
    fun key(poi: Poi): String = when {
        poi.uncertain -> TAP
        poi.category.id in all -> poi.category.id
        else -> "other"
    }

    fun of(poi: Poi): ImageVector = all.getValue(key(poi))
}
