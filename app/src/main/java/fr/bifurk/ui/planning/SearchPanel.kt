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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.bifurk.model.Place
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Panneau déplié : recherche d'un point du trajet, ma position, ou choix sur la carte. */
@Composable
fun SearchPanel(
    label: String,
    role: StopRole,
    number: Int,
    location: LocationState,
    query: String,
    search: SearchState,
    geocodingAllowed: Boolean,
    onQueryChange: (String) -> Unit,
    onSearchNow: () -> Unit,
    onSelect: (Place) -> Unit,
    onBack: () -> Unit,
    onEnableGeocoding: () -> Unit,
    onMyLocation: () -> Unit,
    onPickOnMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = BifurkTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = BifurkType.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.sapin),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(onSearch = { onSearchNow() }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .semantics { contentDescription = "$label : adresse ou lieu" },
                decorationBox = { inner ->
                    Row(
                        Modifier
                            .heightIn(min = 48.dp)
                            .background(c.surfaceSunken, MaterialTheme.shapes.medium)
                            .border(1.dp, c.lineStrong, MaterialTheme.shapes.medium)
                            .padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StopMark(role, number)
                        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            if (query.isEmpty()) {
                                Text("$label : adresse ou lieu", style = BifurkType.body, color = c.inkMuted)
                            }
                            inner()
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                                Icon(BifurkIcons.Clear, contentDescription = "Effacer", tint = c.inkMuted)
                            }
                        }
                    }
                },
            )
        }
        if (query.isEmpty()) {
            Shortcut(BifurkIcons.MyLocation, "Ma position", onMyLocation, busy = location == LocationState.Locating)
            if (location is LocationState.Failed) Hint(location.message, color = c.brique)
            Shortcut(BifurkIcons.Pin, "Choisir sur la carte", onPickOnMap)
            HorizontalDivider(color = c.line)
        }
        when {
            !geocodingAllowed -> GeocodingDisabled(onEnableGeocoding)
            else -> SearchResults(search, onSelect)
        }
    }
}

@Composable
private fun Shortcut(icon: ImageVector, text: String, onClick: () -> Unit, busy: Boolean = false) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(24.dp), color = c.riviere, strokeWidth = 2.dp)
        } else {
            Icon(icon, contentDescription = null, tint = c.riviere)
        }
        Text(if (busy) "Recherche de votre position…" else text, style = BifurkType.body, color = c.ink)
    }
}

@Composable
private fun GeocodingDisabled(onEnable: () -> Unit) {
    val c = BifurkTheme.colors
    Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "La recherche d'adresse est désactivée. Elle envoie le texte saisi et le centre de la carte, à 1 km près, au service Photon " +
                "(données OpenStreetMap).",
            style = BifurkType.bodySm,
            color = c.inkMuted,
        )
        Button(onClick = onEnable, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Activer la recherche", style = BifurkType.label)
        }
    }
}

@Composable
private fun SearchResults(search: SearchState, onSelect: (Place) -> Unit) {
    val c = BifurkTheme.colors
    when (search) {
        SearchState.TooShort -> Hint("Tapez au moins 3 caractères.")
        SearchState.Loading -> Row(
            Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), color = c.sapin, strokeWidth = 2.dp)
            Text("Recherche…", style = BifurkType.bodySm, color = c.inkMuted)
        }
        SearchState.NoResult -> Hint("Aucun résultat. Essayez avec la ville.")
        is SearchState.Failed -> Hint(search.message, color = c.brique)
        is SearchState.Results -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
            itemsIndexed(search.places, key = { i, p -> "$i ${p.title} ${p.detail}" }) { i, place ->
                if (i > 0) HorizontalDivider(color = c.line)
                PlaceRow(place) { onSelect(place) }
            }
        }
    }
}

@Composable
private fun Hint(text: String, color: androidx.compose.ui.graphics.Color = BifurkTheme.colors.inkMuted) =
    Text(text, style = BifurkType.bodySm, color = color, modifier = Modifier.padding(8.dp))

@Composable
private fun PlaceRow(place: Place, onClick: () -> Unit) {
    val c = BifurkTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(place.title, style = BifurkType.subtitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (place.detail.isNotEmpty()) {
            Text(place.detail, style = BifurkType.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
