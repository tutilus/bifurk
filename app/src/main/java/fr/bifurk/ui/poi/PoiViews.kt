package fr.bifurk.ui.poi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.bifurk.model.RoutePoi
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatOpeningHours
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlin.math.roundToInt

/** Fiche du point touché, à la place du résultat. */
@Composable
fun PoiCard(item: RoutePoi, canAdd: Boolean, onAdd: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    val poi = item.poi
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, shape)
            .border(1.dp, c.line, shape)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(PoiIcons.of(poi), contentDescription = null, tint = c.ink)
            Text(poi.title, style = BifurkType.title, color = c.ink, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Clear, contentDescription = "Fermer la fiche", tint = c.ink)
            }
        }
        Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (poi.name != null) Text(poi.category.name, style = BifurkType.body, color = c.inkMuted)
            if (poi.uncertain) Text("Potabilité non indiquée", style = BifurkType.subtitle, color = c.brique)
            Text(
                "À ${formatDistance(item.distanceM.roundToInt())} du départ, à ${formatDistance(item.gapM.roundToInt())} du tracé",
                style = BifurkType.body,
                color = c.ink,
            )
            poi.hours?.let { Text(formatOpeningHours(it), style = BifurkType.body, color = c.ink) }
            Button(onClick = onAdd, enabled = canAdd, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Ajouter comme étape", style = BifurkType.label)
            }
            if (!canAdd) {
                Text("Dix points au plus : retirez une étape pour en ajouter une.", style = BifurkType.bodySm, color = c.inkMuted)
            }
        }
    }
}

/** Points d'intérêt dans l'ordre du trajet ; [onSelect] reçoit la place du point touché. */
@Composable
fun PoiListDialog(pois: List<RoutePoi>, onSelect: (Int) -> Unit, onClose: () -> Unit) {
    val c = BifurkTheme.colors
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Au fil du trajet", style = BifurkType.title) },
        text = {
            LazyColumn {
                itemsIndexed(pois) { index, item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClickLabel = "Voir sur la carte") { onSelect(index) }
                            .heightIn(min = 56.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(PoiIcons.of(item.poi), contentDescription = item.poi.category.name, tint = c.ink)
                        Column(Modifier.weight(1f)) {
                            Text(item.poi.title, style = BifurkType.body, color = c.ink)
                            Text(
                                "À ${formatDistance(item.distanceM.roundToInt())} du départ, à ${formatDistance(item.gapM.roundToInt())} du tracé",
                                style = BifurkType.bodySm,
                                color = c.inkMuted,
                            )
                            if (item.poi.uncertain) Text("Potabilité non indiquée", style = BifurkType.bodySm, color = c.brique)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fermer", style = BifurkType.label) } },
    )
}

/** Recherche en cours, échec, ou rien à montrer ; ne s'affiche pas quand la carte parle d'elle-même. */
@Composable
fun PoiNotice(state: PoiUiState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    val status = state.status
    val text = when (status) {
        PoiStatus.Hidden -> return
        is PoiStatus.Loading -> if (status.downloading) "Téléchargement des points d'intérêt…" else "Recherche autour du trajet…"
        is PoiStatus.Failed -> status.message
        is PoiStatus.Ready ->
            if (state.pois.isEmpty()) "Aucun point d'intérêt à moins de ${formatDistance(status.radiusM)} du trajet." else return
    }
    Row(
        modifier
            .background(c.surfaceRaised, MaterialTheme.shapes.medium)
            .border(1.dp, c.line, MaterialTheme.shapes.medium)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (status is PoiStatus.Loading) CircularProgressIndicator(Modifier.size(20.dp), color = c.sapin, strokeWidth = 2.dp)
        Text(text, style = BifurkType.bodySm, color = c.ink, modifier = Modifier.weight(1f, fill = false))
        if (status is PoiStatus.Failed) TextButton(onClick = onRetry) { Text("Réessayer", style = BifurkType.label) }
    }
}

/** Accord demandé avant le premier téléchargement. */
@Composable
fun PoiConsentDialog(onAccept: () -> Unit, onRefuse: () -> Unit) {
    AlertDialog(
        onDismissRequest = onRefuse,
        title = { Text("Points d'intérêt", style = BifurkType.title) },
        text = {
            Text(
                "Bifurk télécharge depuis GitHub les points d'eau, restaurants, boulangeries, cafés, toilettes " +
                    "publiques et campings de France (environ 2,6 Mo), puis les met à jour au plus une fois par semaine. La recherche se fait sur le " +
                    "téléphone : votre trajet n'est pas envoyé.",
                style = BifurkType.body,
            )
        },
        confirmButton = { TextButton(onClick = onAccept) { Text("Télécharger", style = BifurkType.label) } },
        dismissButton = { TextButton(onClick = onRefuse) { Text("Annuler", style = BifurkType.label) } },
    )
}
