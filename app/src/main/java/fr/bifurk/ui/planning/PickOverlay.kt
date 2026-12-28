package fr.bifurk.ui.planning

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Bandeau du mode « Choisir sur la carte » : consigne, puis validation ou abandon. */
@Composable
fun PickBanner(label: String, onConfirm: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, note: String? = null) {
    val c = BifurkTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("$label : déplacez la carte pour amener le lieu sous le repère.", style = BifurkType.body, color = c.ink)
        note?.let { Text(it, style = BifurkType.bodySm, color = c.inkMuted) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) { Text("Valider", style = BifurkType.label) }
            OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text("Annuler", style = BifurkType.label) }
        }
    }
}

/** Réticule placé au centre de la carte. */
@Composable
fun Reticle(modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    Canvas(modifier.size(48.dp)) {
        fun cross(color: androidx.compose.ui.graphics.Color, width: Float) {
            drawCircle(color, radius = 14.dp.toPx(), style = Stroke(width))
            for ((dx, dy) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
                drawLine(
                    color,
                    center + Offset(dx, dy) * 8.dp.toPx(),
                    center + Offset(dx, dy) * 21.dp.toPx(),
                    width,
                    StrokeCap.Round,
                )
            }
        }
        cross(c.routeCasing, 7.dp.toPx())
        cross(c.ink, 3.dp.toPx())
        drawCircle(c.ink, radius = 2.dp.toPx())
    }
}
