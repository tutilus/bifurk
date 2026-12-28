package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fr.bifurk.model.BikeType
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlin.math.roundToInt

private val RowHeight = 48.dp
private val RowGap = 8.dp

/** « Départ », « Étape 2 » ou « Arrivée ». */
internal fun Stops.label(id: Long): String = when (role(id)) {
    StopRole.START -> "Départ"
    StopRole.STEP -> "Étape ${number(id)}"
    StopRole.END -> "Arrivée"
}

/**
 * Saisie ouverte : les points du trajet, chacun ouvrable pour la recherche, puis les actions en icônes.
 * Dès qu'il y a une étape, chaque ligne se retire ou se déplace par sa poignée.
 */
@Composable
fun WaypointPanel(
    stops: Stops,
    bikes: List<BikeType>,
    bike: BikeType?,
    onBike: (BikeType) -> Unit,
    onEdit: (Long) -> Unit,
    onAddStep: () -> Unit,
    onRemove: (Long) -> Unit,
    onMove: (Int, Int) -> Unit,
    onReverse: () -> Unit,
    onOpenSettings: () -> Unit,
    onNew: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BifurkTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StopList(stops, onEdit, onRemove, onMove, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PanelIcon(BifurkIcons.ChevronLeft, "Réduire la saisie", onCollapse, tint = c.ink)
            PanelIcon(BifurkIcons.Add, "Ajouter une étape", onAddStep, enabled = stops.waypoints() != null && stops.canAdd)
            PanelIcon(BifurkIcons.Swap, "Inverser le trajet", onReverse, enabled = stops.items.any { it.place != null })
            if (bike != null) BikePicker(bikes, bike, onBike)
            PanelIcon(BifurkIcons.Clear, "Nouveau trajet", onNew, enabled = stops.items.any { it.place != null })
            PanelIcon(BifurkIcons.Settings, "Réglages", onOpenSettings)
        }
    }
}

/** Saisie réduite : une colonne d'icônes au bord de la carte. */
@Composable
fun WaypointRail(
    stops: Stops,
    bikes: List<BikeType>,
    bike: BikeType?,
    onBike: (BikeType) -> Unit,
    onOpenSettings: () -> Unit,
    onNew: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BifurkTheme.colors
    Column(
        modifier
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PanelIcon(BifurkIcons.ChevronRight, "Ouvrir la saisie", onExpand, tint = c.ink)
        Column(
            Modifier
                .width(48.dp)
                .clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClickLabel = "Modifier", onClick = onExpand)
                .clearAndSetSemantics {
                    contentDescription = "Trajet : " + stops.items.joinToString(", ") { it.place?.title ?: "à choisir" }
                }
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            railMarks(stops.items.size).forEach { index ->
                if (index == null) {
                    Text("…", style = BifurkType.caption, color = c.inkMuted)
                } else {
                    StopMark(stops.role(stops.items[index].id), index)
                }
            }
        }
        if (bike != null) BikePicker(bikes, bike, onBike)
        PanelIcon(BifurkIcons.Clear, "Nouveau trajet", onNew, enabled = stops.items.any { it.place != null })
        PanelIcon(BifurkIcons.Settings, "Réglages", onOpenSettings)
    }
}

/** Points montrés dans la colonne réduite ; au-delà de cinq, `null` remplace ceux du milieu. */
internal fun railMarks(count: Int): List<Int?> =
    if (count <= 5) (0 until count).toList() else listOf(0, 1, null, count - 2, count - 1)

@Composable
private fun PanelIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = BifurkTheme.colors.inkMuted,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = if (enabled) tint else BifurkTheme.colors.line)
    }
}

@Composable
internal fun StopList(
    stops: Stops,
    onEdit: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onMove: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pitch = with(LocalDensity.current) { (RowHeight + RowGap).toPx() }
    val lastIndex = stops.items.lastIndex
    var dragged by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val target = dragged?.let { (it + (offset / pitch).roundToInt()).coerceIn(0, lastIndex) }

    // Trois lignes et demie visibles au plus : la demi-ligne montre que la liste défile.
    Column(modifier.heightIn(max = (RowHeight + RowGap) * 3.5f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RowGap)) {
        stops.items.forEachIndexed { index, stop ->
            key(stop.id) {
                val from = dragged
                // Les lignes traversées s'écartent pour montrer où la ligne tenue va se poser.
                val shift = when {
                    from == null || target == null -> 0f
                    index == from -> offset
                    index in (from + 1)..target -> -pitch
                    index in target until from -> pitch
                    else -> 0f
                }
                StopRow(
                    stops = stops,
                    index = index,
                    onEdit = { onEdit(stop.id) },
                    onRemove = { onRemove(stop.id) },
                    onMove = onMove,
                    onDragStart = { dragged = index; offset = 0f },
                    onDrag = { offset += it },
                    onDragEnd = { commit ->
                        val start = dragged
                        if (commit && start != null) onMove(start, (start + (offset / pitch).roundToInt()).coerceIn(0, lastIndex))
                        dragged = null
                        offset = 0f
                    },
                    modifier = Modifier.zIndex(if (index == from) 1f else 0f).graphicsLayer { translationY = shift },
                )
            }
        }
    }
}

@Composable
private fun StopRow(
    stops: Stops,
    index: Int,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (commit: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BifurkTheme.colors
    val stop = stops.items[index]
    val label = stops.label(stop.id)
    val editable = stops.items.size > 2
    Row(modifier.height(RowHeight), verticalAlignment = Alignment.CenterVertically) {
        StopMark(stops.role(stop.id), index)
        Row(
            Modifier
                .weight(1f)
                .padding(start = 8.dp)
                .height(RowHeight)
                .background(c.surfaceSunken, MaterialTheme.shapes.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(RowHeight)
                    .clickable(role = Role.Button, onClickLabel = "Modifier", onClick = onEdit)
                    .semantics { contentDescription = "$label : ${stop.place?.title ?: "à choisir"}" }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stop.place?.title ?: "$label : adresse ou lieu",
                    style = BifurkType.body,
                    color = if (stop.place != null) c.ink else c.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (editable) {
                IconButton(onClick = onRemove, modifier = Modifier.size(40.dp, 48.dp)) {
                    Icon(BifurkIcons.Clear, contentDescription = "Retirer : $label", tint = c.inkMuted, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (editable) {
            val start by rememberUpdatedState(onDragStart)
            val drag by rememberUpdatedState(onDrag)
            val end by rememberUpdatedState(onDragEnd)
            Box(
                Modifier
                    .size(40.dp, 48.dp)
                    .pointerInput(stop.id) {
                        detectVerticalDragGestures(
                            onDragStart = { start() },
                            onDragEnd = { end(true) },
                            onDragCancel = { end(false) },
                        ) { change, amount ->
                            change.consume()
                            drag(amount)
                        }
                    }
                    // Même action sans glisser, pour les lecteurs d'écran.
                    .semantics {
                        contentDescription = "Déplacer : $label"
                        customActions = listOfNotNull(
                            CustomAccessibilityAction("Monter") { onMove(index, index - 1); true }.takeIf { index > 0 },
                            CustomAccessibilityAction("Descendre") { onMove(index, index + 1); true }.takeIf { index < stops.items.lastIndex },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(BifurkIcons.Drag, contentDescription = null, tint = c.inkMuted)
            }
        }
    }
}

/** Repère de la charte : disque `sapin` (départ), disque `ink` numéroté (étape), carré `brique` (arrivée). */
@Composable
fun StopMark(role: StopRole, number: Int, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    Box(modifier.size(20.dp), contentAlignment = Alignment.Center) {
        when (role) {
            StopRole.START -> Box(Modifier.size(14.dp).background(c.sapin, CircleShape))
            StopRole.END -> Box(Modifier.size(14.dp).background(c.brique, RoundedCornerShape(3.dp)))
            StopRole.STEP -> Box(Modifier.size(20.dp).background(c.ink, CircleShape), contentAlignment = Alignment.Center) {
                Text("$number", style = BifurkType.caption, color = c.surfaceRaised)
            }
        }
    }
}
