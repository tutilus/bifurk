package fr.bifurk.model

/** Voyage : des trajets enregistrés, dans l'ordre où on les parcourt. Un trajet appartient à un voyage au plus. */
data class Journey(
    val id: Long,
    val name: String,
    /** Terminé : rangé à part, avec ses trajets. */
    val archived: Boolean,
    val trips: List<Trip>,
    /** Remarque libre de l'utilisateur ; vide s'il n'y en a pas. */
    val note: String = "",
    /** Distance voulue par jour, au dernier découpage. */
    val kmPerDay: Int? = null,
) {
    /** Balade : elle revient à son départ. */
    val loop: Boolean get() = trips.isNotEmpty() && trips.first().places.first().position == trips.last().places.last().position

    val totals: JourneyTotals
        get() {
            val known = trips.mapNotNull { it.summary }
            return JourneyTotals(
                distanceM = known.sumOf { it.distanceM },
                durationS = known.sumOf { it.durationS },
                ascentM = known.sumOf { it.ascentM ?: 0 },
                missing = trips.size - known.size,
            )
        }
}

/** @property missing trajets jamais calculés, absents des sommes. */
data class JourneyTotals(val distanceM: Int, val durationS: Int, val ascentM: Int, val missing: Int)
