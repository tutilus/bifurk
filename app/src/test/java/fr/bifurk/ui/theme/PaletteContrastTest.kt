package fr.bifurk.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Garde-fou de la charte : contrastes WCAG 2 dans les deux thèmes (texte 4,5:1, tracés et bordures 3:1). */
class PaletteContrastTest {

    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        return 0.2126 * channel(argb shr 16 and 0xFF) +
            0.7152 * channel(argb shr 8 and 0xFF) +
            0.0722 * channel(argb and 0xFF)
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun check(name: String, fg: Color, bg: Color, min: Double) {
        val ratio = contrast(fg, bg)
        assertTrue("$name : %.2f < %.1f".format(ratio, min), ratio >= min)
    }

    private fun checkTheme(theme: String, c: BifurkColors) {
        for ((groundName, ground) in listOf(
            "surface" to c.surface, "surfaceRaised" to c.surfaceRaised, "surfaceSunken" to c.surfaceSunken,
        )) {
            check("$theme ink/$groundName", c.ink, ground, 4.5)
            check("$theme inkMuted/$groundName", c.inkMuted, ground, 4.5)
            check("$theme focusRing/$groundName", c.focusRing, ground, 3.0)
        }
        check("$theme ink/sapinSoft", c.ink, c.sapinSoft, 4.5)
        check("$theme sapin/surface", c.sapin, c.surface, 4.5)
        check("$theme onSapin/sapin", c.onSapin, c.sapin, 4.5)
        check("$theme onRiviere/riviere", c.onRiviere, c.riviere, 4.5)
        check("$theme onOcre/ocre", c.onOcre, c.ocre, 4.5)
        check("$theme onBrique/brique", c.onBrique, c.brique, 4.5)
        check("$theme lineStrong/surface", c.lineStrong, c.surface, 3.0)
        val routes = listOf(
            c.routeInactive, c.cyclingPiste, c.cyclingDediee, c.cyclingPartagee, c.cyclingHorsChaussee, c.cyclingLente, c.cyclingAutres,
            c.surfaceRoute, c.surfaceChemin, c.surfaceTerre, c.surfaceAutres,
        ) + c.slope
        routes.forEachIndexed { i, route -> check("$theme tracé n°$i/mapGround", route, c.mapGround, 3.0) }
    }

    @Test fun lightTheme() = checkTheme("clair", LightBifurkColors)

    @Test fun darkTheme() = checkTheme("sombre", DarkBifurkColors)
}
