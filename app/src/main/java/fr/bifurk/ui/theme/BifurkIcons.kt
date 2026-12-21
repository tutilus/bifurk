package fr.bifurk.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Icônes au trait (24 dp, trait de 2, extrémités rondes), dans l'esprit de Material Symbols Rounded.
 * Dessinées ici pour éviter la dépendance `material-icons-extended` (plusieurs Mo).
 */
object BifurkIcons {
    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Back = icon("back", "M19 12H5", "M11 6l-6 6 6 6")
    val Swap = icon("swap", "M8 4v16", "M4 8l4-4 4 4", "M16 20V4", "M12 16l4 4 4-4")
    val Clear = icon("clear", "M6 6l12 12", "M18 6L6 18")
    /** Réglages : trois curseurs (plus lisible à 24 dp qu'un engrenage au trait). */
    val Settings = icon("settings", "M4 7h10", "M18 7h2", "M16 5v4", "M4 17h4", "M12 17h8", "M10 15v4", "M4 12h2", "M10 12h10", "M8 10v4")
    val Search = icon("search", "M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14z", "M20 20l-4-4")
}
