package fr.bifurk.ui.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.bifurk.model.BikeType
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Type de vélo : une icône qui ouvre la liste ; le choix actuel y est coché. */
@Composable
fun BikePicker(bikes: List<BikeType>, selected: BikeType, onSelect: (BikeType) -> Unit, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) {
            Icon(BifurkIcons.Bike, contentDescription = "Type de vélo : ${selected.label}", tint = c.inkMuted)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = c.surfaceRaised,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, c.line),
        ) {
            bikes.forEach { bike ->
                val active = bike == selected
                DropdownMenuItem(
                    text = { Text(bike.label, style = BifurkType.body, color = c.ink) },
                    trailingIcon = if (active) ({ Icon(BifurkIcons.Check, contentDescription = null, tint = c.sapin) }) else null,
                    onClick = {
                        open = false
                        onSelect(bike)
                    },
                    modifier = Modifier
                        .background(if (active) c.sapinSoft else c.surfaceRaised)
                        .semantics { this.selected = active },
                )
            }
        }
    }
}
