package fr.bifurk.analysis

/** Portion du trajet sans point d'eau, en mètres depuis le départ. */
data class DryStretch(val fromM: Double, val toM: Double) {
    val lengthM get() = toM - fromM
}

/**
 * Portions d'au moins [minM] mètres entre deux points d'eau. Le départ et l'arrivée bornent la première et la dernière :
 * on part avec les gourdes pleines, et rien ne dit qu'il y ait de l'eau à l'arrivée.
 *
 * @param water distances depuis le départ où le trajet passe près d'un point d'eau, dans un ordre quelconque.
 */
fun dryStretches(water: List<Double>, totalM: Double, minM: Double): List<DryStretch> =
    (listOf(0.0) + water.map { it.coerceIn(0.0, totalM) }.sorted() + totalM)
        .zipWithNext(::DryStretch)
        .filter { it.lengthM >= minM }
