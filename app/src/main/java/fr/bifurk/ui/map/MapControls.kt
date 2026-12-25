package fr.bifurk.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import fr.bifurk.ui.format.formatScale
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Longueur ronde à afficher et sa largeur à l'écran. */
internal data class MapScale(val meters: Int, val widthDp: Float)

/** Plus grande longueur en 1, 2 ou 5 × 10ⁿ qui tient dans [maxWidthDp] ; `null` si l'échelle est inconnue. */
internal fun mapScale(metersPerDp: Double, maxWidthDp: Float): MapScale? {
    val max = metersPerDp * maxWidthDp
    if (!max.isFinite() || max < 1) return null
    val power = 10.0.pow(floor(log10(max)))
    val meters = listOf(5, 2, 1).map { it * power }.first { it <= max }
    return MapScale(meters.toInt(), (meters / metersPerDp).toFloat())
}

/** Bouton des points d'intérêt ; [shown] : ils sont affichés. */
data class PoiToggle(val shown: Boolean, val onClick: () -> Unit)

/** Zoom avant, zoom arrière et, s'il y a un trajet, retour à la vue d'ensemble et points d'intérêt. */
@Composable
internal fun MapControls(
    showZoom: Boolean,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onOverview: (() -> Unit)?,
    poiToggle: PoiToggle?,
    modifier: Modifier = Modifier,
) {
    val c = BifurkTheme.colors
    if (!showZoom && onOverview == null && poiToggle == null) return
    Column(
        modifier
            .width(48.dp)
            .background(c.surfaceRaised, MaterialTheme.shapes.medium)
            .border(1.dp, c.line, MaterialTheme.shapes.medium),
    ) {
        if (showZoom) {
            ControlButton(BifurkIcons.Add, "Zoomer", onZoomIn)
            HorizontalDivider(color = c.line)
            ControlButton(BifurkIcons.Remove, "Dézoomer", onZoomOut)
        }
        if (onOverview != null) {
            if (showZoom) HorizontalDivider(color = c.line)
            ControlButton(BifurkIcons.Overview, "Voir tout le trajet", onOverview)
        }
        if (poiToggle != null) {
            if (showZoom || onOverview != null) HorizontalDivider(color = c.line)
            ControlButton(
                BifurkIcons.Pin,
                if (poiToggle.shown) "Masquer les points d'intérêt" else "Afficher les points d'intérêt",
                poiToggle.onClick,
                Modifier.padding(3.dp).background(if (poiToggle.shown) c.sapinSoft else c.surfaceRaised, MaterialTheme.shapes.medium),
            )
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit, highlight: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).then(highlight)) {
        Icon(icon, contentDescription = label, tint = BifurkTheme.colors.ink)
    }
}

/** Barre d'échelle : « 2 km » au-dessus d'un trait de la longueur correspondante. */
@Composable
internal fun ScaleBar(scale: MapScale, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    val text = formatScale(scale.meters)
    Column(
        modifier
            .background(c.surfaceRaised, MaterialTheme.shapes.small)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .clearAndSetSemantics { contentDescription = "Échelle : $text" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = BifurkType.caption, color = c.ink)
        Box(Modifier.width(scale.widthDp.dp).height(3.dp).background(c.ink))
    }
}
