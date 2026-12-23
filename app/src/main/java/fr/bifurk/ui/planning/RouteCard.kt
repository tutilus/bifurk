package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fr.bifurk.model.RouteVariant
import fr.bifurk.ui.format.formatDay
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatDuration
import fr.bifurk.ui.format.formatElevation
import fr.bifurk.ui.format.formatPercent
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Panneau du bas : état du calcul et premiers chiffres de chaque variante. */
@Composable
internal fun RouteCard(
    route: RouteState,
    selected: RouteVariant?,
    onSelect: (RouteVariant) -> Unit,
    coloring: RouteColoring,
    onColoring: (RouteColoring) -> Unit,
    sections: List<RouteSection>,
    cursorM: Double?,
    onCursor: (Double) -> Unit,
    onEnableRouting: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (route == RouteState.Idle) return
    var collapsed by rememberSaveable { mutableStateOf(false) }
    val c = BifurkTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (route) {
            RouteState.Idle -> Unit
            RouteState.NeedsConsent -> {
                Message("Le calcul en ligne est désactivé. Il envoie le départ et l'arrivée à votre serveur de routage.")
                Button(onClick = onEnableRouting, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Activer le calcul en ligne", style = BifurkType.label)
                }
            }
            RouteState.NeedsServer -> {
                Message("Aucun serveur de routage n'est réglé.")
                Button(onClick = onOpenSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Régler le serveur", style = BifurkType.label)
                }
            }
            is RouteState.Variants -> {
                val common = route.commonFailure
                val items = if (collapsed) route.items.filter { it.variant == selected } else route.items
                if (common != null) {
                    Text(common.message, style = BifurkType.body, color = c.brique)
                } else {
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items.forEach { VariantRow(it, coloring, selected = it.variant == selected, onSelect = { onSelect(it.variant) }) }
                    }
                }
                val shown = route.items.find { it.variant == selected }?.state as? VariantState.Ready
                if (!collapsed && shown != null) {
                    val shares = coloring.shares(shown.stats, c)
                    if (shares.isNotEmpty()) ShareLegend(shares, Modifier.padding(horizontal = 12.dp))
                }
                if (common == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColoringSwitch(coloring, onColoring, Modifier.weight(1f))
                        IconButton(onClick = { collapsed = !collapsed }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                if (collapsed) BifurkIcons.ChevronUp else BifurkIcons.ChevronDown,
                                contentDescription = if (collapsed) "Afficher toutes les variantes" else "Réduire la fiche",
                                tint = c.inkMuted,
                            )
                        }
                    }
                }
                if (shown != null) {
                    val elevation = shown.stats.elevation
                    if (elevation != null) {
                        ElevationChart(elevation, shown.stats.distanceM, sections, cursorM, onCursor)
                    } else {
                        Text("Altitude inconnue sur ce trajet : ni profil, ni pente.", style = BifurkType.bodySm, color = c.inkMuted)
                    }
                }
                val failures = route.items.mapNotNull { it.state as? VariantState.Failed }
                if (failures.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Réessayer", style = BifurkType.label)
                        }
                        if (failures.any { it.settingsHint }) {
                            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Réglages", style = BifurkType.label)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Une variante : libellé, puis durée, distance, dénivelé et répartition dès que le calcul est terminé. */
@Composable
private fun VariantRow(item: VariantRoute, coloring: RouteColoring, selected: Boolean, onSelect: () -> Unit) {
    val c = BifurkTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) c.sapinSoft else c.surfaceRaised)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(item.variant.label, style = BifurkType.label, color = c.ink)
            val classes = (item.state as? VariantState.Ready)?.stats?.classes
            classes?.safeRatio?.let { safe ->
                Text(
                    "${formatPercent(safe)} sécurisé",
                    style = BifurkType.bodySm,
                    color = c.inkMuted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        when (val state = item.state) {
            VariantState.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), color = c.sapin, strokeWidth = 2.dp)
                Text("Calcul en cours…", style = BifurkType.bodySm, color = c.inkMuted)
            }
            is VariantState.Failed -> Text(state.message, style = BifurkType.bodySm, color = c.brique)
            is VariantState.Ready -> {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(formatDuration(state.stats.durationS), style = BifurkType.stat, color = c.ink)
                    Stat(formatDistance(state.stats.distanceM))
                    state.stats.elevation?.let {
                        Text(
                            "D+\u00A0${formatElevation(it.ascentM)}  D−\u00A0${formatElevation(it.descentM)}",
                            style = BifurkType.bodySm,
                            color = c.ink,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val shares = coloring.shares(state.stats, c)
                if (shares.isNotEmpty()) ShareBar(shares, Modifier.padding(top = 4.dp))
                state.track.outdatedSince?.let {
                    Text("Serveur injoignable : calcul du ${formatDay(it)}", style = BifurkType.bodySm, color = c.inkMuted, modifier = Modifier.padding(top = 4.dp))
                }
                item.sameAs?.let {
                    Text("Presque le même trajet que « ${it.label} »", style = BifurkType.bodySm, color = c.inkMuted, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, style = BifurkType.body, color = BifurkTheme.colors.ink)

/** Valeur en `stat`, unité en `caption` : « 14,3 km ». */
@Composable
private fun Stat(value: String) {
    val c = BifurkTheme.colors
    val number = value.substringBeforeLast('\u00A0')
    val unit = value.substringAfterLast('\u00A0', "")
    Text(
        buildAnnotatedString {
            withStyle(BifurkType.stat.toSpanStyle().copy(color = c.ink)) { append(number) }
            if (unit.isNotEmpty()) withStyle(SpanStyle(color = c.inkMuted, fontSize = BifurkType.caption.fontSize)) { append("\u00A0$unit") }
        },
    )
}
