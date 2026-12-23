package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import fr.bifurk.ui.format.formatShare
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Barre de répartition : une bande par catégorie, proportionnelle à la distance. */
@Composable
internal fun ShareBar(shares: List<CategoryShare>, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(MaterialTheme.shapes.small)
            .background(c.surfaceSunken)
            .clearAndSetSemantics { contentDescription = shares.joinToString { "${it.label} : ${formatShare(it.ratio)}" } },
    ) {
        shares.forEach { Box(Modifier.weight(it.ratio.toFloat()).fillMaxHeight().background(it.color)) }
    }
}

/** Légende des couleurs, avec la part de chaque catégorie dans l'itinéraire sélectionné. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShareLegend(shares: List<CategoryShare>, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        shares.forEach {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(12.dp).background(it.color, MaterialTheme.shapes.extraSmall))
                Text("${it.label}\u00A0: ${formatShare(it.ratio)}", style = BifurkType.bodySm, color = c.ink)
            }
        }
    }
}

private val RouteColoring.icon
    get() = when (this) {
        RouteColoring.SAFETY -> BifurkIcons.Shield
        RouteColoring.WAY_TYPE -> BifurkIcons.Road
        RouteColoring.SLOPE -> BifurkIcons.Slope
    }

/** Choix de ce que montrent les couleurs : des icônes, seule celle qui est active affiche son nom. */
@Composable
internal fun ColoringSwitch(selected: RouteColoring, onSelect: (RouteColoring) -> Unit, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RouteColoring.entries.forEach { coloring ->
            val active = coloring == selected
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (active) c.sapinSoft else c.surfaceSunken)
                    .selectable(selected = active, role = Role.RadioButton) { onSelect(coloring) }
                    .padding(horizontal = if (active) 14.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    coloring.icon,
                    contentDescription = if (active) null else coloring.label,
                    tint = if (active) c.ink else c.inkMuted,
                )
                if (active) Text(coloring.label, style = BifurkType.label, color = c.ink)
            }
        }
    }
}
