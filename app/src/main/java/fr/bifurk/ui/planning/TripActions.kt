package fr.bifurk.ui.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Conserver le trajet affiché, le mettre à jour, ou en faire le début d'un voyage. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TripActions(state: PlanningUiState, onKeep: () -> Unit, onUpdate: () -> Unit, onContinue: () -> Unit) {
    val trip = state.openedTrip?.takeIf { it.pinned }
    if (trip != null && !state.changed) Text("Conservé : « ${trip.name} »", style = BifurkType.bodySm, color = BifurkTheme.colors.inkMuted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            trip == null -> Action(BifurkIcons.Keep, "Conserver", onKeep)
            state.unsaved -> {
                Action(BifurkIcons.Check, "Mettre à jour", onUpdate)
                Action(BifurkIcons.Keep, "Conserver à part", onKeep)
            }
            state.changed -> Action(BifurkIcons.Check, "Mettre à jour", onUpdate)
        }
        if (!state.locked) Action(BifurkIcons.Journey, "Continuer en voyage", onContinue)
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        Text(label, style = BifurkType.label)
    }
}
