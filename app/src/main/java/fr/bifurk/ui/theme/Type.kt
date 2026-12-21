package fr.bifurk.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import fr.bifurk.R

/** Atkinson Hyperlegible Next (SIL OFL 1.1), police variable embarquée : aucun appel réseau. */
@OptIn(ExperimentalTextApi::class)
private fun atkinson(weight: Int) = Font(
    R.font.atkinson_hyperlegible_next,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Atkinson = FontFamily(atkinson(400), atkinson(500), atkinson(600), atkinson(700))

private fun style(size: Int, line: Int, weight: Int, tracking: Float = 0f) = TextStyle(
    fontFamily = Atkinson,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = tracking.sp,
)

/** Styles de la charte (noms de `tokens.json`). Les chiffres sont tabulaires. */
object BifurkType {
    private const val TABULAR = "tnum"
    val statXl = style(34, 38, 700, -0.5f).copy(fontFeatureSettings = TABULAR)
    val stat = style(20, 24, 700).copy(fontFeatureSettings = TABULAR)
    val titleLg = style(24, 30, 700)
    val title = style(20, 26, 600)
    val subtitle = style(17, 24, 600)
    val body = style(16, 24, 400)
    val bodySm = style(14, 20, 400)
    val label = style(15, 20, 600)
    val caption = style(12, 16, 500, 0.2f)
}

/** Correspondance avec les rôles Material 3, pour les composants standard. */
val BifurkTypography = Typography(
    displaySmall = BifurkType.statXl,
    headlineSmall = BifurkType.titleLg,
    titleLarge = BifurkType.title,
    titleMedium = BifurkType.subtitle,
    titleSmall = BifurkType.label,
    bodyLarge = BifurkType.body,
    bodyMedium = BifurkType.body,
    bodySmall = BifurkType.bodySm,
    labelLarge = BifurkType.label,
    labelMedium = BifurkType.caption,
    labelSmall = BifurkType.caption,
)
