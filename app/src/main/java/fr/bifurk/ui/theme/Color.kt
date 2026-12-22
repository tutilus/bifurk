package fr.bifurk.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Jetons de couleur de la charte Bifurk (voir docs/design/). Les noms suivent `tokens.json`.
 * Toute couleur de l'interface vient d'ici : pas de valeur codée en dur dans les écrans.
 */
@Immutable
data class BifurkColors(
    // Interface
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val line: Color,
    val lineStrong: Color,
    val ink: Color,
    val inkMuted: Color,
    val sapin: Color,
    val onSapin: Color,
    val sapinSoft: Color,
    val riviere: Color,
    val onRiviere: Color,
    val ocre: Color,
    val onOcre: Color,
    val brique: Color,
    val onBrique: Color,
    // Fond de carte
    val mapGround: Color,
    val mapStreet: Color,
    val mapPark: Color,
    val mapWater: Color,
    // Tracés
    val routeCasing: Color,
    val routeInactive: Color,
    val safetyCyclable: Color,
    val safetyHorsChaussee: Color,
    val safetyCalme: Color,
    val safetyAutres: Color,
    val typeVoieVerte: Color,
    val typePiste: Color,
    val typeBande: Color,
    val typePartagee: Color,
    val typeRoute: Color,
    val typeChemin: Color,
    val typePietonne: Color,
    /** Pente par tranches de 3 % : 0–3, 3–6, 6–9, 9–12, plus de 12 %. */
    val slope: List<Color>,
) {
    val focusRing: Color get() = riviere
}

val LightBifurkColors = BifurkColors(
    surface = Color(0xFFF5F2E9),
    surfaceRaised = Color(0xFFFFFDF8),
    surfaceSunken = Color(0xFFEAE5D6),
    line = Color(0xFFDDD7C6),
    lineStrong = Color(0xFF868D83),
    ink = Color(0xFF1D2621),
    inkMuted = Color(0xFF55615A),
    sapin = Color(0xFF2D6A4F),
    onSapin = Color(0xFFFFFFFF),
    sapinSoft = Color(0xFFDCEBDF),
    riviere = Color(0xFF2A6F97),
    onRiviere = Color(0xFFFFFFFF),
    ocre = Color(0xFFD29A3C),
    onOcre = Color(0xFF1D2621),
    brique = Color(0xFFB23A2A),
    onBrique = Color(0xFFFFFFFF),
    mapGround = Color(0xFFF2EFE9),
    mapStreet = Color(0xFFFFFFFF),
    mapPark = Color(0xFFDDE6D2),
    mapWater = Color(0xFFC8DCE4),
    routeCasing = Color(0xFFFFFDF8),
    routeInactive = Color(0xFF7B827C),
    safetyCyclable = Color(0xFF0E5A45),
    safetyHorsChaussee = Color(0xFF3F2410),
    safetyCalme = Color(0xFF6B4C9A),
    safetyAutres = Color(0xFFD2691E),
    typeVoieVerte = Color(0xFF0E5A45),
    typePiste = Color(0xFF1A8C84),
    typeBande = Color(0xFF3F86D0),
    typePartagee = Color(0xFF6B4C9A),
    typeRoute = Color(0xFF3D4850),
    typeChemin = Color(0xFF9E7A2E),
    typePietonne = Color(0xFF3F2410),
    slope = listOf(
        Color(0xFF2E7D5B), Color(0xFF6F7F1A), Color(0xFFA8730F), Color(0xFFC4531B), Color(0xFF9E2A1E),
    ),
)

val DarkBifurkColors = BifurkColors(
    surface = Color(0xFF141C18),
    surfaceRaised = Color(0xFF1C2621),
    surfaceSunken = Color(0xFF0F1512),
    line = Color(0xFF2B3630),
    lineStrong = Color(0xFF6B7870),
    ink = Color(0xFFECEEE7),
    inkMuted = Color(0xFFA8B2AB),
    sapin = Color(0xFF86CBA6),
    onSapin = Color(0xFF0F2219),
    sapinSoft = Color(0xFF20372B),
    riviere = Color(0xFF8CC3E3),
    onRiviere = Color(0xFF0F2219),
    ocre = Color(0xFFE3B262),
    onOcre = Color(0xFF1D2621),
    brique = Color(0xFFF08F7D),
    onBrique = Color(0xFF0F2219),
    mapGround = Color(0xFF1F2522),
    mapStreet = Color(0xFF2C3430),
    mapPark = Color(0xFF22302A),
    mapWater = Color(0xFF1A2B33),
    routeCasing = Color(0xFF0F1512),
    routeInactive = Color(0xFF717D76),
    safetyCyclable = Color(0xFF86E0BE),
    safetyHorsChaussee = Color(0xFFF2E36B),
    safetyCalme = Color(0xFFA066DC),
    safetyAutres = Color(0xFFE8893F),
    typeVoieVerte = Color(0xFF86E0BE),
    typePiste = Color(0xFF2FA39B),
    typeBande = Color(0xFF86B9F0),
    typePartagee = Color(0xFFA066DC),
    typeRoute = Color(0xFFC9D1D6),
    typeChemin = Color(0xFFD8B266),
    typePietonne = Color(0xFFF2E36B),
    slope = listOf(
        Color(0xFF6FCF9E), Color(0xFFBFCB55), Color(0xFFEBB24A), Color(0xFFF08A4A), Color(0xFFF2665A),
    ),
)
