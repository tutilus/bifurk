package fr.bifurk.ui.format

private val WORDS = mapOf(
    "Mo" to "lun.", "Tu" to "mar.", "We" to "mer.", "Th" to "jeu.", "Fr" to "ven.", "Sa" to "sam.", "Su" to "dim.",
    "PH" to "jours fériés", "SH" to "vacances scolaires", "off" to "fermé", "closed" to "fermé",
    "Jan" to "janv.", "Feb" to "févr.", "Mar" to "mars", "Apr" to "avr.", "May" to "mai", "Jun" to "juin",
    "Jul" to "juil.", "Aug" to "août", "Sep" to "sept.", "Oct" to "oct.", "Nov" to "nov.", "Dec" to "déc.",
)
// Un commentaire entre guillemets est écrit par un contributeur : on n'y touche pas.
private val TOKEN = Regex("\"[^\"]*\"|\\b(?:${WORDS.keys.joinToString("|")})\\b")
private val RULE_END = Regex(";\\s*(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")

/**
 * Horaires d'OSM en français, une règle par ligne : « Mo-Fr 08:00-12:00; Su off » donne « lun.-ven. 08:00-12:00 »
 * puis « dim. fermé ». Ce n'est qu'une traduction des abréviations : le reste est montré tel quel.
 */
fun formatOpeningHours(osm: String): String {
    if (osm.trim() == "24/7") return "24 h/24, 7 j/7"
    return osm.split(RULE_END).map { it.trim() }.filter { it.isNotEmpty() }
        .joinToString("\n") { rule -> TOKEN.replace(rule) { WORDS[it.value] ?: it.value } }
}
