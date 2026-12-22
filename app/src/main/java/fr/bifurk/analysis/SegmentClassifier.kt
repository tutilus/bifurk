package fr.bifurk.analysis

import fr.bifurk.model.ClassifiedSpan
import fr.bifurk.model.RouteClassification
import fr.bifurk.model.SafetyClass
import fr.bifurk.model.WaySpan
import fr.bifurk.model.WayType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Classe chaque tronçon sur deux axes (type de voie, puis sécurité) d'après ses tags OSM et les règles de
 * `segment-classification.json` : ordonnées, la première qui correspond gagne.
 *
 * Aux tags OSM s'ajoutent des tags calculés dans le sens de parcours, car un aménagement peut ne
 * servir qu'un seul sens de la rue (voir [travelTags]). Les règles de sécurité lisent en plus `way:type`,
 * le type de voie déjà trouvé.
 */
class SegmentClassifier private constructor(private val config: Config) {

    fun classify(ways: List<WaySpan>): RouteClassification {
        val spans = ways.map { w ->
            val type = type(w.tags, w.reversed)
            ClassifiedSpan(w.start, w.end, w.lengthM, safety(w.tags, w.reversed, type), type)
        }
        val total = spans.sumOf { it.lengthM }
        val safe = spans.filter { it.safety in config.safety.safeCategories }.sumOf { it.lengthM }
        return RouteClassification(spans, if (total == 0) null else safe.toDouble() / total)
    }

    fun type(tags: Map<String, String>, reversed: Boolean = false): WayType {
        val all = allTags(tags, reversed)
        return config.wayType.rules.firstOrNull { it.matches(all) }?.category ?: config.wayType.default
    }

    fun safety(tags: Map<String, String>, reversed: Boolean = false, type: WayType = type(tags, reversed)): SafetyClass {
        val all = allTags(tags, reversed) + ("way:type" to setOf(type.name))
        return config.safety.rules.firstOrNull { it.matches(all) }?.category ?: config.safety.default
    }

    private fun allTags(tags: Map<String, String>, reversed: Boolean) =
        tags.mapValues { setOf(it.value) } + travelTags(tags, reversed)

    @Serializable
    private data class Config(val wayType: TypeAxis, val safety: SafetyAxis)

    @Serializable
    private data class TypeAxis(val default: WayType, val rules: List<Rule<WayType>>)

    @Serializable
    private data class SafetyAxis(
        val safeCategories: Set<SafetyClass>,
        val default: SafetyClass,
        val rules: List<Rule<SafetyClass>>,
    )

    /** Toutes les conditions de [all], au moins une de [any] (si non vide), aucune de [none]. */
    @Serializable
    private data class Rule<C>(
        val category: C,
        val name: String,
        val all: List<Condition> = emptyList(),
        val any: List<Condition> = emptyList(),
        val none: List<Condition> = emptyList(),
    ) {
        init {
            require(all.isNotEmpty() || any.isNotEmpty()) { "règle « $name » sans condition" }
        }

        fun matches(tags: Map<String, Set<String>>) =
            all.all { it.matches(tags) } && (any.isEmpty() || any.any { it.matches(tags) }) && none.none { it.matches(tags) }
    }

    /** Une seule forme à la fois : valeur dans une liste, nombre minimal ou maximal, ou simple présence du tag. */
    @Serializable
    private data class Condition(
        val tag: String,
        val `in`: Set<String>? = null,
        val min: Int? = null,
        val max: Int? = null,
        val present: Boolean = false,
    ) {
        init {
            require(listOf(`in` != null, min != null, max != null, present).count { it } == 1) { "condition ambiguë ou vide sur « $tag »" }
        }

        fun matches(tags: Map<String, Set<String>>): Boolean {
            val values = tags[tag].orEmpty()
            return when {
                `in` != null -> values.any { it in `in` }
                min != null -> values.any { v -> v.toIntOrNull()?.let { it >= min } == true }
                max != null -> values.any { v -> v.toIntOrNull()?.let { it <= max } == true }
                else -> values.isNotEmpty()
            }
        }
    }

    companion object {
        /** @throws IllegalArgumentException si le fichier est invalide. */
        fun parse(json: Json, text: String) = SegmentClassifier(json.decodeFromString(text))

        private val YES = setOf("yes", "true", "1")
        private val NONE = setOf("no", "none", "separate")

        /**
         * Tags calculés dans le sens de parcours :
         * - `travel:cycleway`, `travel:busway` : aménagements qui servent ce sens ;
         * - `travel:contraflow=yes` : rue à sens unique prise à contresens, là où les vélos y ont droit ;
         * - `travel:maxspeed` : limitation en km/h, absente si OSM ne l'indique pas.
         */
        internal fun travelTags(tags: Map<String, String>, reversed: Boolean): Map<String, Set<String>> {
            val oneway = tags["oneway"] in YES || (tags["oneway"] == null && tags["junction"] in setOf("roundabout", "circular"))
            val against = if (tags["oneway"] == "-1") !reversed else oneway && reversed
            val along = (oneway || tags["oneway"] == "-1") && !against
            val bikesBothWays = tags["oneway:bicycle"] == "no" ||
                CYCLEWAY_KEYS.any { tags[it]?.startsWith("opposite") == true } ||
                CYCLEWAY_KEYS.any { tags["$it:oneway"] in setOf("no", "-1") }

            fun serving(key: String): Set<String> {
                val near = if (reversed) "left" else "right"
                val far = if (reversed) "right" else "left"
                val farOneway = tags["$key:$far:oneway"]
                // De l'autre côté de la rue, l'aménagement sert ce sens s'il est bidirectionnel, ou si la
                // rue est à sens unique pour tous (bande à gauche, fréquente à Paris).
                val farServes = farOneway == "no" || (along && farOneway != "-1" && !bikesBothWays)
                return listOfNotNull(
                    tags[key],
                    tags["$key:both"],
                    tags["$key:$near"],
                    tags["$key:$far"].takeIf { farServes },
                ).filter { it !in NONE }
                    // « opposite* » ne concerne que le contresens.
                    .filter { !it.startsWith("opposite") || against }
                    .toSet()
            }

            val speeds = listOfNotNull(tags[if (reversed) "maxspeed:backward" else "maxspeed:forward"] ?: tags["maxspeed"] ?: tags["zone:maxspeed"])
                .map { SPEED_WORDS[it] ?: it }

            return buildMap {
                put("travel:cycleway", serving("cycleway"))
                put("travel:busway", serving("busway"))
                if (against && bikesBothWays) put("travel:contraflow", setOf("yes"))
                if (speeds.isNotEmpty()) put("travel:maxspeed", speeds.toSet())
            }
        }

        private val CYCLEWAY_KEYS = listOf("cycleway", "cycleway:left", "cycleway:right", "cycleway:both")
        private val SPEED_WORDS = mapOf("urban" to "50", "rural" to "80", "FR:urban" to "50", "FR:rural" to "80", "FR:30" to "30", "FR:20" to "20")
    }
}
