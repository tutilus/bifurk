package fr.bifurk.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val c = BifurkTheme.colors
    val back = {
        if (!state.dirty || viewModel.save()) onBack()
    }
    androidx.activity.compose.BackHandler(onBack = back)

    Column(
        Modifier
            .fillMaxSize()
            .background(c.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink)
            }
            Text("Réglages", style = BifurkType.titleLg, color = c.ink)
        }
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            ConsentSection(state, viewModel::setConsents)
            HorizontalDivider(color = c.line)
            PoiSection(state, viewModel)
            HorizontalDivider(color = c.line)
            ServerSection(state, viewModel)
        }
    }
}

@Composable
private fun ConsentSection(state: SettingsUiState, onChange: (fr.bifurk.data.settings.NetworkConsents) -> Unit) {
    val c = BifurkTheme.colors
    val consents = state.consents
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Usages réseau", style = BifurkType.title, color = c.ink)
        ConsentRow("Fond de carte", "Images de la carte depuis OpenFreeMap.", consents.mapTiles) {
            onChange(consents.copy(mapTiles = it))
        }
        ConsentRow("Recherche d'adresse", "Texte saisi et centre de la carte, à 1 km près, envoyés au service Photon.", consents.geocoding) {
            onChange(consents.copy(geocoding = it))
        }
        ConsentRow("Nom des arrêts", "Position des arrêts de vos voyages, à 1 km près, envoyée au service Photon pour retrouver leur commune.", consents.stopNames) {
            onChange(consents.copy(stopNames = it))
        }
        ConsentRow("Calcul d'itinéraire en ligne", "Points du trajet envoyés à votre serveur de routage.", consents.routing) {
            onChange(consents.copy(routing = it))
        }
        ConsentRow("Points d'intérêt", "Fichier de toute la France, depuis GitHub. Votre trajet n'est pas envoyé.", consents.poi) {
            onChange(consents.copy(poi = it))
        }
    }
}

@Composable
private fun ConsentRow(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = BifurkTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = BifurkType.subtitle, color = c.ink)
            Text(text, style = BifurkType.bodySm, color = c.inkMuted)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PoiSection(state: SettingsUiState, viewModel: SettingsViewModel) {
    val c = BifurkTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Points d'intérêt", style = BifurkType.title, color = c.ink)
        state.poiCategories.forEach { category ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(category.label, style = BifurkType.subtitle, color = c.ink, modifier = Modifier.weight(1f))
                Switch(
                    checked = category.id !in state.poiHidden,
                    onCheckedChange = { viewModel.setPoiCategory(category.id, it) },
                    modifier = Modifier.semantics { contentDescription = category.label },
                )
            }
        }
        OutlinedTextField(
            value = state.poiRadius,
            onValueChange = viewModel::onPoiRadiusChange,
            label = { Text("Distance autour du trajet (m)") },
            singleLine = true,
            isError = state.poiRadiusError != null,
            supportingText = state.poiRadiusError?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            textStyle = BifurkType.body,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.waterGap,
            onValueChange = viewModel::onWaterGapChange,
            label = { Text("Alerte sans eau potable (km)") },
            singleLine = true,
            isError = state.waterGapError != null,
            supportingText = { Text(state.waterGapError ?: "Prévient à partir de cette distance sans point d'eau. 0 : jamais.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            textStyle = BifurkType.body,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.campsite,
            onValueChange = viewModel::onCampsiteChange,
            label = { Text("Alerte sans camping (km)") },
            singleLine = true,
            isError = state.campsiteError != null,
            supportingText = { Text(state.campsiteError ?: "Prévient s'il n'y en a pas à cette distance de l'arrivée, pour un trajet de 50 km ou plus. 0 : jamais.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            textStyle = BifurkType.body,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ServerSection(state: SettingsUiState, viewModel: SettingsViewModel) {
    val c = BifurkTheme.colors
    var showKey by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Serveur de routage", style = BifurkType.title, color = c.ink)
        Text(
            "L'adresse et la clé de votre serveur BRouter. Elles restent sur ce téléphone et ne sont " +
                "envoyées qu'à ce serveur, en HTTPS.",
            style = BifurkType.bodySm,
            color = c.inkMuted,
        )
        OutlinedTextField(
            value = state.url,
            onValueChange = viewModel::onUrlChange,
            label = { Text("Adresse du serveur") },
            placeholder = { Text("https://routage.exemple.fr") },
            singleLine = true,
            isError = state.urlError != null,
            supportingText = state.urlError?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            textStyle = BifurkType.body,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.apiKey,
            onValueChange = viewModel::onKeyChange,
            label = { Text("Clé d'API") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Masquer" else "Afficher") }
            },
            textStyle = BifurkType.body,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = viewModel::saveAndTest, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Enregistrer et tester", style = BifurkType.label)
        }
        when (val t = state.test) {
            ServerTest.Idle -> Unit
            ServerTest.Running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), color = c.sapin, strokeWidth = 2.dp)
                Text("Test en cours…", style = BifurkType.bodySm, color = c.inkMuted)
            }
            is ServerTest.Ok -> Text(t.message, style = BifurkType.body, color = c.sapin)
            is ServerTest.Failed -> Text(t.message, style = BifurkType.body, color = c.brique)
        }
    }
}
