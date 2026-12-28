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
    val Edit = icon("edit", "M5 19l1-4L16 5l3 3L9 18z", "M14 7l3 3")
    val Delete = icon("delete", "M5 7h14", "M9 7V4h6v3", "M7 7l1 13h8l1-13", "M10 11v5", "M14 11v5")
    /** Autres actions : trois points. */
    val More = icon("more", "M12 5.500v.01", "M12 12v.01", "M12 18.500v.01")
    val Add = icon("add", "M12 5v14", "M5 12h14")
    val Remove = icon("remove", "M5 12h14")
    /** Vue d'ensemble : quatre coins d'un cadre. */
    val Overview = icon("overview", "M4 9V4h5", "M15 4h5v5", "M20 15v5h-5", "M9 20H4v-5")
    /** Poignée de réordonnancement. */
    val Drag = icon("drag", "M5 9h14", "M5 15h14")
    val ChevronDown = icon("chevron-down", "M6 9l6 6 6-6")
    val ChevronUp = icon("chevron-up", "M6 15l6-6 6 6")
    val ChevronRight = icon("chevron-right", "M9 6l6 6-6 6")
    val ChevronLeft = icon("chevron-left", "M15 6l-6 6 6 6")
    /** Colorations du tracé : cyclabilité (bouclier), type de voie (route), pente (montagne). */
    val Shield = icon("shield", "M12 3l7 3v5c0 5-3 8-7 10c-4-2-7-5-7-10V6z", "M9 12l2 2l4-4")
    val Road = icon("road", "M8 4L5 20", "M16 4l3 16", "M12 5v2.500", "M12 11v2.500", "M12 17v2.500")
    val Slope = icon("slope", "M3 19l6-11l4 6l2-3l6 8z")
    val MyLocation = icon("my-location", "M12 6a6 6 0 1 0 0 12a6 6 0 1 0 0-12z", "M12 2v4", "M12 18v4", "M2 12h4", "M18 12h4")
    val Pin = icon("pin", "M12 21c-4-4.5-6-7.5-6-11a6 6 0 0 1 12 0c0 3.500-2 6.500-6 11z", "M12 9.500v1")
    /** Points d'intérêt. */
    val Drop = icon("drop", "M12 3.500c-3.500 4.500-5.500 7.200-5.500 10.200a5.500 5.500 0 0 0 11 0c0-3-2-5.700-5.500-10.200z")
    val Tap = icon("tap", "M4 6v7", "M4 9.500h10a4 4 0 0 1 4 4v1.500", "M10 9.500V5", "M7 5h6", "M18 19v1")
    val Cutlery = icon("cutlery", "M8 4v16", "M5 4v4a3 3 0 0 0 6 0V4", "M17 20V4c-2 1-3 3.500-3 6.500V13h3")
    val Bread = icon("bread", "M6 19h12v-7a3.500 3.500 0 0 0 0-7H6a3.500 3.500 0 0 0 0 7z")
    val Cup = icon("cup", "M5 9h11v6a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4z", "M16 10h1.500a2.500 2.500 0 0 1 0 5H16", "M9 3v3", "M12.500 3v3")
    val Toilet = icon("toilet", "M5 4h5v8H5z", "M5 12h14a6.500 6.500 0 0 1-5 6v2.500H8V17.500a6 6 0 0 1-3-5.500z")
    val Tent = icon("tent", "M12 5L3.500 19h17z", "M12 12l-3.500 7", "M12 12l3.500 7")
    val Bike = icon("bike", "M6 13a3.500 3.500 0 1 0 0 7a3.500 3.500 0 1 0 0-7z", "M18 13a3.500 3.500 0 1 0 0 7a3.500 3.500 0 1 0 0-7z", "M6 16.500l3.500-7.500h6l2.500 7.500", "M9.500 9l3 7.500l3-7.500", "M8 6.500h3", "M15.500 9l-1-3.500h2.500")
    /** Export : flèche qui sort d'un bac. */
    val Export = icon("export", "M12 15V4", "M8 8l4-4 4 4", "M5 13v6h14v-6")
    /** Onglets : carte pliée, horloge, chemin entre deux points. */
    val Map = icon("map", "M9 4L4 6v14l5-2 6 2 5-2V4l-5 2z", "M9 4v14", "M15 6v14")
    val History = icon("history", "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16z", "M12 8v4l3 2")
    val Journey = icon("journey", "M6 19a2 2 0 1 0 0-4a2 2 0 1 0 0 4z", "M18 9a2 2 0 1 0 0-4a2 2 0 1 0 0 4z", "M8 17h7a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h7")
    val Keep = icon("keep", "M9 4h6l-1 6 3 3H7l3-3z", "M12 13v7")
    val Bed = icon("bed", "M4 6v13", "M4 16h16v3", "M20 16v-2a3 3 0 0 0-3-3h-7v5", "M7 11a1.500 1.500 0 1 0 0 3a1.500 1.500 0 1 0 0-3z")
    val Moon = icon("moon", "M19 14.500A7.500 7.500 0 1 1 10 5a6 6 0 0 0 9 9.500z")
    val Lock = icon("lock", "M6 11h12v9H6z", "M8.500 11V8a3.500 3.500 0 0 1 7 0v3")
    val Unlock = icon("unlock", "M6 11h12v9H6z", "M8.500 11V7a3.500 3.500 0 0 1 6.800-1.200")
    val Check = icon("check", "M5 12.500l4.500 4.500L19 7.500")
    val Search = icon("search", "M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14z", "M20 20l-4-4")
}
