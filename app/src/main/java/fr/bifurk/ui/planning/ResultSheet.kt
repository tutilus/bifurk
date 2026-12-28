package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.bifurk.model.RouteVariant
import fr.bifurk.ui.format.formatDay
import fr.bifurk.analysis.DryStretch
import fr.bifurk.model.RoutePoi
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatDuration
import fr.bifurk.ui.format.formatElevation
import fr.bifurk.ui.format.formatPercent
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import fr.bifurk.ui.poi.WaterAlert
import kotlin.math.abs
import kotlin.math.roundToInt

private val SheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/** Titres possibles d'un trajet, du plus complet au plus court : les étapes laissent place à « … ». */
internal fun tripTitles(names: List<String>): List<String> = listOf(
    names.joinToString(" → "),
    if (names.size > 2) "${names.first()} → … → ${names.last()}" else names.joinToString(" → "),
).distinct()

/**
 * Résultat du calcul, au bas de l'écran. Réduit : le trajet et l'essentiel de la variante sélectionnée.
 * Ouvert : le choix de la variante et tout son détail. Les demandes (consentement, serveur) et les
 * échecs communs s'affichent dans les deux cas.
 *
 * @param places noms des points du trajet, dans l'ordre ;
 * @param actions ce que l'on peut faire du trajet, au-dessus de son détail ;
 * @param onRecalculate présent quand seul un tracé importé est affiché ; [onShowImported], quand on peut y revenir.
 */
@Composable
internal fun ResultSheet(
    route: RouteState,
    places: List<String>,
    selected: RouteVariant?,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    onSelect: (RouteVariant) -> Unit,
    coloring: RouteColoring,
    onColoring: (RouteColoring) -> Unit,
    sections: List<RouteSection>,
    water: WaterAlert?,
    noCampsiteKm: Int?,
    pois: List<RoutePoi>,
    onListPois: () -> Unit,
    cursorM: Double?,
    onCursor: (Double) -> Unit,
    onEnableRouting: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    onExport: () -> Unit,
    onRecalculate: (() -> Unit)?,
    onShowImported: (() -> Unit)?,
    actions: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (route == RouteState.Idle) return
    val c = BifurkTheme.colors
    val common = (route as? RouteState.Variants)?.commonFailure
    val foldable = route is RouteState.Variants && common == null
    // Réduit, tout le panneau se touche et se glisse ; ouvert, l'en-tête seulement, car le détail défile.
    val fold = if (foldable) {
        Modifier
            .clip(SheetShape)
            .foldOnDrag(onExpanded)
            .clickable(onClickLabel = foldLabel(expanded)) { onExpanded(!expanded) }
    } else {
        Modifier
    }
    val folded = foldable && !expanded
    Column(
        modifier
            .fillMaxWidth()
            .then(if (folded) fold else Modifier)
            .background(c.surfaceRaised, SheetShape)
            .border(1.dp, c.line, SheetShape)
            .navigationBarsPadding()
            .padding(bottom = 12.dp),
    ) {
        Header(places, foldable, expanded, onExpanded, if (folded) Modifier else fold)
        Column(
            (if (folded) Modifier else Modifier.verticalScroll(rememberScrollState())).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (route) {
                RouteState.Idle -> Unit
                RouteState.NeedsConsent -> {
                    Message("Le calcul en ligne est désactivé. Il envoie le départ et l'arrivée à votre serveur de routage.")
                    ActionButton("Activer le calcul en ligne", onEnableRouting)
                    onShowImported?.let { ReturnToImported(it) }
                }
                RouteState.NeedsServer -> {
                    Message("Aucun serveur de routage n'est réglé.")
                    ActionButton("Régler le serveur", onOpenSettings)
                    onShowImported?.let { ReturnToImported(it) }
                }
                is RouteState.Variants -> {
                    val item = route.items.find { it.variant == selected }
                    when {
                        common != null -> {
                            Text(common.message, style = BifurkType.body, color = c.brique)
                            FailureActions(route, onRetry, onOpenSettings)
                        }
                        item == null -> Unit
                        expanded -> {
                            if (route.items.size > 1) VariantTabs(route.items, item.variant, onSelect)
                            actions?.invoke()
                            Detail(item, coloring, onColoring, sections, water, noCampsiteKm, pois, onListPois, cursorM, onCursor, onExport, onRecalculate)
                            FailureActions(route, onRetry, onOpenSettings)
                        }
                        else -> Summary(item, coloring, water, cursorM)
                    }
                }
            }
        }
    }
}

/** Ce que fait le chevron, ou un appui sur le panneau. */
private fun foldLabel(expanded: Boolean) = if (expanded) "Réduire le détail" else "Afficher le détail"

/** Glisser vers le haut ouvre, vers le bas réduit. */
@Composable
private fun Modifier.foldOnDrag(onExpanded: (Boolean) -> Unit): Modifier {
    val currentOnExpanded by rememberUpdatedState(onExpanded)
    return pointerInput(Unit) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = { if (abs(total) > 24.dp.toPx()) currentOnExpanded(total < 0) },
        ) { change, amount ->
            change.consume()
            total += amount
        }
    }
}

/** Poignée, titre du trajet et bouton d'ouverture. */
@Composable
private fun Header(places: List<String>, foldable: Boolean, expanded: Boolean, onExpanded: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    Box(modifier.fillMaxWidth()) {
        if (foldable) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(36.dp, 4.dp).background(c.lineStrong, CircleShape))
        }
        Row(Modifier.padding(start = 20.dp, top = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TripTitle(places, Modifier.weight(1f))
            if (foldable) {
                IconButton(onClick = { onExpanded(!expanded) }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (expanded) BifurkIcons.ChevronDown else BifurkIcons.ChevronUp,
                        contentDescription = foldLabel(expanded),
                        tint = c.ink,
                    )
                }
            }
        }
    }
}

/** Le titre le plus complet qui tient sur une ligne ; si aucun ne tient, le plus court est coupé à la fin. */
@Composable
private fun TripTitle(places: List<String>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = BifurkType.subtitle
    BoxWithConstraints(modifier.heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
        val titles = tripTitles(places)
        val title = titles.firstOrNull { measurer.measure(it, style, softWrap = false).size.width <= constraints.maxWidth } ?: titles.last()
        Text(
            title,
            style = style,
            color = BifurkTheme.colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { contentDescription = titles.first() },
        )
    }
}

/** L'essentiel de la variante sélectionnée : durée, distance, part sécurisée et répartition. */
@Composable
private fun Summary(item: VariantRoute, coloring: RouteColoring, water: WaterAlert?, cursorM: Double?) {
    val c = BifurkTheme.colors
    val ready = item.state as? VariantState.Ready
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(item.variant.label, style = BifurkType.label, color = c.sapin)
        if (ready == null) {
            Status(item.state)
        } else {
            Text(formatDuration(ready.stats.durationS), style = BifurkType.stat, color = c.ink, maxLines = 1)
            Text(formatDistance(ready.stats.distanceM), style = BifurkType.subtitle, color = c.ink, maxLines = 1)
            ready.stats.classes.safeRatio?.let {
                Text(
                    "${formatPercent(it)} sécurisé",
                    style = BifurkType.bodySm,
                    color = c.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 2.dp),
                )
            }
        }
    }
    if (ready == null) return
    Shares(ready, coloring)
    water?.let { alert ->
        Text(dryStretchText(alert.stretches.maxBy { it.lengthM }), style = BifurkType.bodySm, color = c.brique)
    }
    // Repère placé en touchant le tracé : sa lecture reste possible sans ouvrir le détail.
    val elevation = ready.stats.elevation
    if (cursorM != null && elevation != null) {
        Text(cursorReading(elevation, ready.stats.distanceM, cursorM), style = BifurkType.bodySm, color = c.ink)
    }
    Outdated(ready)
}

/** Les variantes, avec leur durée ou l'état de leur calcul. */
@Composable
private fun VariantTabs(items: List<VariantRoute>, selected: RouteVariant, onSelect: (RouteVariant) -> Unit) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.surfaceSunken, MaterialTheme.shapes.medium)
            .padding(3.dp)
            .selectableGroup(),
    ) {
        items.forEach { item ->
            val active = item.variant == selected
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (active) c.surfaceRaised else c.surfaceSunken)
                    .selectable(selected = active, role = Role.RadioButton) { onSelect(item.variant) }
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(item.variant.label, style = BifurkType.label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val (text, color) = when (val s = item.state) {
                    VariantState.Loading -> "Calcul…" to c.inkMuted
                    is VariantState.Failed -> "Échec" to c.brique
                    is VariantState.Ready -> formatDuration(s.stats.durationS) to c.inkMuted
                }
                Text(text, style = BifurkType.bodySm, color = color, maxLines = 1)
            }
        }
    }
}

/** Tous les chiffres de la variante sélectionnée ; la légende vient en dernier. */
@Composable
private fun Detail(
    item: VariantRoute,
    coloring: RouteColoring,
    onColoring: (RouteColoring) -> Unit,
    sections: List<RouteSection>,
    water: WaterAlert?,
    noCampsiteKm: Int?,
    pois: List<RoutePoi>,
    onListPois: () -> Unit,
    cursorM: Double?,
    onCursor: (Double) -> Unit,
    onExport: () -> Unit,
    onRecalculate: (() -> Unit)?,
) {
    val c = BifurkTheme.colors
    val ready = item.state as? VariantState.Ready
    if (ready == null) {
        Status(item.state)
        return
    }
    val stats = ready.stats
    val elevation = stats.elevation
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Stat("Durée", formatDuration(stats.durationS))
        Stat("Distance", formatDistance(stats.distanceM))
        elevation?.let {
            Stat("Montée", formatElevation(it.ascentM))
            Stat("Descente", formatElevation(it.descentM))
        }
        stats.classes.safeRatio?.let { Stat("Sécurisé", formatPercent(it)) }
    }
    water?.let { WaterAlertText(it) }
    noCampsiteKm?.let {
        Text("Pas de camping signalé à moins de $it\u00A0km de l'arrivée", style = BifurkType.body, color = c.brique)
    }
    if (item.variant == IMPORTED && coloring != RouteColoring.SLOPE) {
        Text("Types de voie inconnus : le fichier GPX ne les contient pas.", style = BifurkType.bodySm, color = c.inkMuted)
    }
    onRecalculate?.let {
        Button(onClick = it, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Recalculer avec Bifurk", style = BifurkType.label) }
    }
    ColoringSwitch(coloring, onColoring)
    Shares(ready, coloring)
    if (elevation != null) {
        ElevationChart(elevation, stats.distanceM, sections, cursorM, onCursor, marks = pois.map { it.distanceM })
    } else {
        Text("Altitude inconnue sur ce trajet : ni profil, ni pente.", style = BifurkType.bodySm, color = c.inkMuted)
    }
    if (pois.isNotEmpty()) {
        TextButton(onClick = onListPois, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(BifurkIcons.Pin, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text("Points d'intérêt au fil du trajet (${pois.size})", style = BifurkType.label)
        }
    }
    val shares = coloring.shares(stats, c)
    if (shares.isNotEmpty()) ShareLegend(shares)
    item.sameAs?.let {
        Text("Presque le même trajet que « ${it.label} »", style = BifurkType.bodySm, color = c.inkMuted)
    }
    Outdated(ready)
    OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(BifurkIcons.Export, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text("Exporter en GPX", style = BifurkType.label)
    }
}

/** Toutes les portions sans eau, et ce que vaut l'information. */
@Composable
private fun WaterAlertText(alert: WaterAlert) {
    val c = BifurkTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        alert.stretches.forEach { Text(dryStretchText(it), style = BifurkType.body, color = c.brique) }
        Text(
            "Points d'eau d'OpenStreetMap à moins de ${formatDistance(alert.radiusM)} du tracé.",
            style = BifurkType.bodySm,
            color = c.inkMuted,
        )
    }
}

/** « Pas d'eau potable signalée sur 32 km, du km 18 au km 50 ». */
internal fun dryStretchText(stretch: DryStretch): String {
    val km = { m: Double -> (m / 1_000).roundToInt() }
    return "Pas d'eau potable signalée sur ${km(stretch.lengthM)}\u00A0km, du km\u00A0${km(stretch.fromM)} au km\u00A0${km(stretch.toM)}"
}

@Composable
private fun Shares(ready: VariantState.Ready, coloring: RouteColoring) {
    val shares = coloring.shares(ready.stats, BifurkTheme.colors)
    if (shares.isNotEmpty()) ShareBar(shares)
}

@Composable
private fun Outdated(ready: VariantState.Ready) {
    ready.track.outdatedSince?.let {
        Text("Serveur injoignable : calcul du ${formatDay(it)}", style = BifurkType.bodySm, color = BifurkTheme.colors.inkMuted)
    }
}

/** Calcul en cours, ou raison de l'échec. */
@Composable
private fun Status(state: VariantState) {
    val c = BifurkTheme.colors
    when (state) {
        VariantState.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), color = c.sapin, strokeWidth = 2.dp)
            Text("Calcul en cours…", style = BifurkType.bodySm, color = c.inkMuted)
        }
        is VariantState.Failed -> Text(state.message, style = BifurkType.bodySm, color = c.brique)
        is VariantState.Ready -> Unit
    }
}

@Composable
private fun FailureActions(route: RouteState.Variants, onRetry: () -> Unit, onOpenSettings: () -> Unit) {
    val failures = route.items.mapNotNull { it.state as? VariantState.Failed }
    if (failures.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ActionButton("Réessayer", onRetry)
        if (failures.any { it.settingsHint }) {
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Réglages", style = BifurkType.label)
            }
        }
    }
}

@Composable
private fun ReturnToImported(onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text("Revenir au tracé importé", style = BifurkType.label) }

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) =
    Button(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label, style = BifurkType.label) }

@Composable
private fun Message(text: String) = Text(text, style = BifurkType.body, color = BifurkTheme.colors.ink)

@Composable
private fun Stat(label: String, value: String) {
    val c = BifurkTheme.colors
    Column {
        Text(value, style = BifurkType.subtitle, color = c.ink, maxLines = 1)
        Text(label, style = BifurkType.caption, color = c.inkMuted, maxLines = 1)
    }
}
