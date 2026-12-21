package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.bifurk.model.Place
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Panneau replié : départ et arrivée, chacun ouvrable pour la recherche, et bouton « Inverser ». */
@Composable
fun WaypointPanel(
    start: Place?,
    end: Place?,
    onEdit: (Endpoint) -> Unit,
    onSwap: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BifurkTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WaypointRow(Endpoint.START, start, "Départ : adresse ou lieu") { onEdit(Endpoint.START) }
            WaypointRow(Endpoint.END, end, "Arrivée : adresse ou lieu") { onEdit(Endpoint.END) }
        }
        Column {
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Settings, contentDescription = "Réglages", tint = c.inkMuted)
            }
            IconButton(onClick = onSwap, enabled = start != null || end != null, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Swap, contentDescription = "Inverser départ et arrivée", tint = c.inkMuted)
            }
        }
    }
}

@Composable
private fun WaypointRow(endpoint: Endpoint, place: Place?, hint: String, onClick: () -> Unit) {
    val c = BifurkTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EndpointMark(endpoint, Modifier.padding(horizontal = 5.dp))
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .background(c.surfaceSunken, MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClickLabel = "Modifier", onClick = onClick)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = place?.title ?: hint,
                style = BifurkType.body,
                color = if (place != null) c.ink else c.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Repère de la charte : disque `sapin` pour le départ, carré `brique` pour l'arrivée. */
@Composable
fun EndpointMark(endpoint: Endpoint, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    val (color, shape) = when (endpoint) {
        Endpoint.START -> c.sapin to CircleShape
        Endpoint.END -> c.brique to RoundedCornerShape(3.dp)
    }
    Box(modifier.size(14.dp).background(color, shape))
}
