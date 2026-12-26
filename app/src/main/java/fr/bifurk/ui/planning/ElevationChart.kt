package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import fr.bifurk.model.ElevationProfile
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatElevation
import fr.bifurk.ui.format.formatGrade
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlin.math.floor
import kotlin.math.roundToInt

/** Échelle verticale : au moins [MIN_RANGE_M], pour qu'un trajet plat n'ait pas l'air montagneux. */
internal data class ElevationScale(val minM: Double, val maxM: Double) {
    /** Hauteur relative d'une altitude, de 0 (bas) à 1 (haut). */
    fun fraction(elevation: Double): Float = ((elevation - minM) / (maxM - minM)).toFloat()

    companion object {
        const val MIN_RANGE_M = 50.0

        fun of(profile: ElevationProfile): ElevationScale {
            val low = profile.elevations.min()
            val range = (profile.elevations.max() - low).coerceAtLeast(MIN_RANGE_M)
            // Marges : le creux garde une bande de couleur, le sommet ne touche pas le bord.
            return ElevationScale(low - range * 0.15, low + range * 1.05)
        }
    }
}

/** « À 7,3 km : altitude 74 m, pente +3 % ». [distanceM] : distance annoncée de l'itinéraire. */
internal fun cursorReading(profile: ElevationProfile, distanceM: Int, cursorM: Double): String =
    "À ${formatDistance((cursorM / profile.lengthM * distanceM).roundToInt())} : " +
        "altitude ${formatElevation(profile.elevationAt(cursorM).roundToInt())}, pente ${formatGrade(profile.gradeAt(cursorM))}"

/**
 * Profil altimétrique, aux couleurs du tracé de la carte. Un appui ou un glissement horizontal place
 * le repère.
 *
 * @param distanceM distance annoncée de l'itinéraire ; celle du profil en diffère de quelques mètres ;
 * @param cursorM,onCursor repère, en distance sur le profil ;
 * @param marks distances des points d'intérêt, marquées d'un trait sous le profil.
 */
@Composable
internal fun ElevationChart(
    profile: ElevationProfile,
    distanceM: Int,
    sections: List<RouteSection>,
    cursorM: Double?,
    onCursor: (Double) -> Unit,
    modifier: Modifier = Modifier,
    marks: List<Double> = emptyList(),
) {
    val c = BifurkTheme.colors
    val currentOnCursor by rememberUpdatedState(onCursor)
    val length = profile.lengthM
    val summary = "Altitude de ${formatElevation(profile.elevations.min().roundToInt())} à ${formatElevation(profile.elevations.max().roundToInt())}"
    val reading = cursorM?.let { cursorReading(profile, distanceM, it) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(reading ?: summary, style = BifurkType.bodySm, color = c.ink)
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(MaterialTheme.shapes.small)
                .background(c.surfaceSunken)
                .semantics {
                    contentDescription = "Profil altimétrique"
                    stateDescription = reading ?: summary
                    progressBarRangeInfo = ProgressBarRangeInfo(((cursorM ?: 0.0) / length).toFloat(), 0f..1f)
                    setProgress { currentOnCursor(it.coerceIn(0f, 1f) * length); true }
                }
                .pointerInput(length) {
                    detectTapGestures { currentOnCursor((it.x / size.width).coerceIn(0f, 1f) * length) }
                }
                .pointerInput(length) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        currentOnCursor((change.position.x / size.width).coerceIn(0f, 1f) * length)
                    }
                }
                // Les aires ne sont recalculées qu'avec le profil ou les couleurs, pas à chaque geste.
                .drawWithCache {
                    val scale = ElevationScale.of(profile)
                    fun x(d: Double) = (d / length * size.width).toFloat()
                    fun y(elevation: Double) = size.height * (1 - scale.fraction(elevation))
                    fun Path.follow(from: Double, to: Double) {
                        lineTo(x(from), y(profile.elevationAt(from)))
                        var i = floor(from / profile.stepM).toInt() + 1
                        while (i * profile.stepM < to) {
                            lineTo(x(i * profile.stepM), y(profile.elevations[i]))
                            i++
                        }
                        lineTo(x(to), y(profile.elevationAt(to)))
                    }
                    val areas = sections.map { s ->
                        s.color to Path().apply {
                            moveTo(x(s.fromM), size.height)
                            follow(s.fromM, s.toM.coerceAtMost(length))
                            lineTo(x(s.toM), size.height)
                            close()
                        }
                    }
                    val crest = Path().apply {
                        moveTo(0f, y(profile.elevations.first()))
                        follow(0.0, length)
                    }
                    val crestStroke = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round)
                    onDrawBehind {
                        areas.forEach { (color, area) -> drawPath(area, color) }
                        drawPath(crest, c.ink, style = crestStroke)
                    }
                }
                .drawBehind {
                    if (cursorM == null) return@drawBehind
                    val x = (cursorM / length * size.width).toFloat()
                    val y = size.height * (1 - ElevationScale.of(profile).fraction(profile.elevationAt(cursorM)))
                    drawLine(c.routeCasing, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
                    drawLine(c.ink, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                    drawCircle(c.ink, 6.dp.toPx(), Offset(x, y))
                    drawCircle(c.routeCasing, 3.dp.toPx(), Offset(x, y))
                },
        )
        // Sous le profil, pour ne pas cacher les sommets ; la liste donne la même information en texte.
        if (marks.isNotEmpty()) {
            Spacer(
                Modifier.fillMaxWidth().height(8.dp).drawBehind {
                    marks.forEach { mark ->
                        val x = (mark / length * size.width).toFloat().coerceIn(0f, size.width)
                        drawLine(c.ink, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
                    }
                },
            )
        }
    }
}
