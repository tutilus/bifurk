# Charte graphique de Bifurk

Source de vérité des couleurs, de la typographie et des règles d'interface. Les valeurs sont dans
[`tokens.json`](tokens.json) et reportées dans `app/src/main/java/fr/bifurk/ui/theme/` ; le test
`PaletteContrastTest` vérifie les contrastes. Une version illustrée (aperçus des composants, thèmes
clair et sombre) existe en page privée sur claude.ai.

Bifurk planifie des trajets à vélo et les compare par sécurité, durée, distance et dénivelé. L'identité suit le voyage en transport doux : des couleurs de forêt, de rivière et de chemin, posées en **aplats** (flat design), sans dégradé ni ombre. L'interface s'efface devant la carte et les tracés : c'est là que l'utilisateur décide.

## Principes

1. **La carte d'abord.** Le fond de carte est désaturé (`map-ground`, `map-park`, `map-water`). Les seules couleurs franches à l'écran sont celles des tracés et l'action principale.
2. **Plat, pas fade.** Aucune ombre, aucun dégradé. On sépare les plans par la teinte (`surface` → `surface-raised`) et par un filet `line` de 1 px. Un panneau posé sur la carte est un aplat `surface-raised` avec un rayon `radius-lg`.
3. **Lisible sur un guidon.** Corps de texte à 16 px minimum (`body`), chiffres gras et tabulaires (`stat`, `stat-xl`), cibles tactiles de 48 dp minimum. Les contrastes tiennent en plein soleil : texte ≥ 4,5:1, tracés et icônes ≥ 3:1, dans les deux thèmes.
4. **Jamais la couleur seule.** Chaque catégorie de voie a aussi un libellé (légende, barre), le départ est un disque et l'arrivée un carré, les variantes ont un nom.

## Ton et contenus

- Vouvoiement, phrases courtes, verbe d'action en premier sur les boutons : « Calculer », « Exporter en GPX », « Inverser ».
- Pas de point d'exclamation, pas d'emoji, pas de superlatif. On informe, on ne vend pas : « 78 % sur voies cyclables », pas « Super sécurisé ».
- Nombres au format français : virgule décimale et espace insécable avant l'unité et le pourcentage (« 12,4 km », « 78 % », « D+ 84 m »). Durées en « 52 min » puis « 1 h 05 ».
- Noms des variantes : **Sécurisée**, **Optimisée**, **Courte**. Cyclabilité : **Voies cyclables**, **Hors chaussée**, **Faible circulation**, **Autres voies**. Types : **Voie verte**, **Piste cyclable**, **Bande cyclable**, **Voie partagée**, **Route**, **Chemin**, **Voie piétonne**.
- Majuscule en début de libellé seulement (« Choisir sur la carte »).

## Couleurs

Trois familles de jetons : l'interface, le fond de carte et les tracés. Les valeurs changent entre le thème clair (premier thème) et le thème sombre, les noms restent.

**Interface.** `surface` (lin) en fond d'écran, `surface-raised` pour les cartes et feuilles, `surface-sunken` pour les rails et champs. Texte en `ink`, secondaire en `ink-muted`. La couleur de marque est `sapin` : action principale (un seul bouton plein par écran), onglet actif, marqueur de départ ; le texte posé dessus est `on-sapin`, jamais un blanc codé en dur (en sombre, `sapin` s'éclaircit et le texte devient foncé). L'élément sélectionné prend un fond `sapin-soft`. `riviere` sert à l'information, aux liens, à la position actuelle et au focus. `ocre` est un accent chaleureux réservé aux aplats (avertissement, badge « Touristique ») avec `on-ocre` ; il ne sert jamais de texte. `brique` signale les erreurs et l'arrivée.

**Fond de carte.** Le style MapLibre reprend `map-ground`, `map-street`, `map-park` et `map-water`. Les parcs restent très pâles pour ne pas concurrencer les tracés verts.

**Tracés.** Trois colorations, au choix de l'utilisateur :

| Coloration | Jetons | Règle |
|---|---|---|
| Cyclabilité (par défaut) | `safety-cyclable`, `safety-hors-chaussee`, `safety-calme`, `safety-autres` | Du plus sûr au moins sûr : vert profond, brun (jaune pâle en sombre), violet, orange. |
| Type de voie | `type-voie-verte`, `type-piste`, `type-bande`, `type-partagee`, `type-route`, `type-chemin`, `type-pietonne` | Aménagements en teintes froides (vert, bleu-vert, bleu, violet), puis ardoise, sable et brun. |
| Pente | `slope-0` à `slope-4` | Rampe du vert à la brique, par tranches de 3 % ; les descentes sont dans la première. |

La variante sélectionnée est dessinée avec `route-width` et un liseré `route-casing` de `route-casing-width` de chaque côté. Les autres variantes sont en `route-inactive`, plus fines (`route-width-inactive`), sous la variante active, et restent sélectionnables d'un appui. Tous les tracés font au moins 3:1 sur `map-ground`.

**Correspondance Material 3** (pour `Theme.kt`) : `primary` = `sapin`, `onPrimary` = `on-sapin`, `primaryContainer` = `sapin-soft`, `onPrimaryContainer` = `ink`, `secondary` = `riviere`, `onSecondary` = `on-riviere`, `tertiary` = `ocre`, `onTertiary` = `on-ocre`, `error` = `brique`, `onError` = `on-brique`, `background` et `surface` = `surface`, `surfaceContainer` = `surface-raised`, `surfaceContainerHighest` = `surface-sunken`, `onSurface` = `ink`, `onSurfaceVariant` = `ink-muted`, `outline` = `line-strong`, `outlineVariant` = `line`. Couleur dynamique (Material You) désactivée : la marque prime.

## Typographie

Une seule famille, **Atkinson Hyperlegible Next** (SIL OFL 1.1), dessinée pour distinguer les caractères proches (1, l, I ; 0, O) : utile en mouvement et en plein soleil. Dans l'application, la police est embarquée (fichiers `.ttf` dans `res/font`), sans appel réseau.

- Durée de la variante choisie en `stat-xl` ; distance, D+ et % sécurisé en `stat`, avec l'unité en `caption` `ink-muted` séparée par `space-1`. Chiffres tabulaires (`font-feature-settings: "tnum"`) pour que les valeurs ne sautent pas.
- Titre d'écran en `title-lg` (une fois par écran), titre de feuille en `title`, nom de variante en `subtitle`.
- Texte courant en `body`, jamais plus petit que `body-sm` (attribution, aide).
- Boutons, onglets et puces en `label`.

## Espacements, rayons, plans

- Grille de 4 px : `space-1` (4) à `space-8` (32). Marges d'écran et marge interne des cartes : `space-4`.
- Rayons : `radius-sm` pour les puces et le marqueur d'arrivée, `radius-md` pour champs, boutons et cartes, `radius-lg` pour les feuilles et panneaux sur la carte, `radius-pill` pour les puces de filtre.
- Pas d'ombre, pas d'élévation tonale Material : un panneau sur la carte est un aplat `surface-raised` bordé de `line`.
- Focus clavier : anneau `focus-ring` plein de 2 px, décalé de 2 px.

## Iconographie

Proposition à valider : **Material Symbols Rounded** (Apache 2.0), en contour, graisse 400, taille 24 dp, couleur `ink` ou `ink-muted`, `on-sapin` sur un aplat `sapin`. Les terminaisons arrondies s'accordent avec les extrémités arrondies des tracés. Pas d'emoji, pas d'illustration.

Marqueurs de carte : départ = disque `sapin` avec liseré `route-casing` ; étape = disque `ink` numéroté en `surface-raised` ; arrivée = carré `brique` arrondi `radius-sm`. Repère du profil altimétrique = anneau `ink` à cœur `route-casing`, sur la carte comme sur le profil. Position actuelle = disque `riviere` avec halo.

## Logo

Le signe est un vélo dont le cadre est une bifurcation : un chemin part du moyeu arrière et rejoint la
fourche, qui se sépare vers la roue avant et vers le guidon (fichiers dans [`logo/`](logo/), icône
Android dans `res/drawable/ic_launcher_*.xml`).

- Roues et selle en `sapin` (`ink` en thème sombre), cadre, fourche et guidon en `ocre` : les deux se
  distinguent par la luminosité, pas seulement par la teinte. Le cadre passe devant les roues.
- Icône d'application : aplat `sapin` (#2D6A4F), roues et selle blanches, cadre ocre (#D29A3C), couleurs
  fixes ; version monochrome pour les icônes à thème (Android 13+).
- Avec le nom : « Bifurk » en Atkinson Hyperlegible Next 700, couleur `ink`, à droite du signe.
- Taille minimale 20 px. Toujours les deux roues : une roue seule avec la fourche évoque un fauteuil
  roulant. Pas de trait vertical posé sur un anneau (lecture phallique de l'ancien signe).
