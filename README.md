<h1 align="center">Bifurk</h1>

<p align="center">
  <img src="docs/design/logo/bifurk-icon.svg" alt="Logo de Bifurk : un vélo dont le cadre bifurque" width="128">
</p>

<p align="center">
  Préparez vos trajets et vos voyages à vélo sur Android, en choisissant entre sécurité, distance et effort.
</p>

<p align="center">
  <img src="docs/images/carte.png" alt="Un trajet de Clamecy à Vézelay, coloré selon la cyclabilité" width="23%">
  <img src="docs/images/detail.png" alt="Le détail d'un trajet : variantes, chiffres et profil altimétrique" width="23%">
  <img src="docs/images/voyage.png" alt="Un voyage de Tonnerre à Corbigny en cinq étapes numérotées" width="23%">
  <img src="docs/images/ou-dormir.png" alt="Le choix d'un lieu où dormir, avec les campings les plus proches" width="23%">
</p>

## Ce que fait Bifurk

- **Compare plusieurs chemins** entre deux lieux : sécurisé, optimisé ou court. Pour chacun : durée, distance, montée, profil
  altimétrique et part de voies sûres.
- **Prépare un voyage de plusieurs jours** : tracez le parcours, choisissez combien de kilomètres faire par jour, et Bifurk le découpe
  en étapes. Vous décidez ensuite où dormir : camping proche, lieu réservé ou bivouac.
- **Propose des balades** : donnez un départ et une distance, il cherche des boucles qui y reviennent.
- **Montre ce qu'il y a en route** : points d'eau, restaurants, boulangeries, cafés, toilettes et campings. Il prévient des longues
  portions sans eau potable.
- **Exporte en GPX** vers votre compteur ou une autre application, et importe vos fichiers GPX.
- **Respecte votre vie privée** : pas de compte, pas de publicité, pas de suivi. Chaque usage d'internet demande votre accord.

## Avant de commencer

- Un téléphone sous **Android 8 ou plus récent** (`arm64`, soit presque tous les téléphones actuels).
- L'accès à un **serveur de calcul**. Bifurk n'en propose pas de public : il faut l'adresse et la clé d'un serveur existant, données
  par la personne qui le gère, ou [installer le vôtre](server/README.md).

Sans serveur, vous pouvez importer un fichier GPX, voir son profil et les points d'intérêt autour, mais pas calculer de trajet.

## Installer

1. Sur le téléphone, ouvrez la [dernière version](https://github.com/tutilus/bifurk/releases/latest) et téléchargez
   `bifurk-x.y.z.apk`.
2. Ouvrez le fichier. Si Android le demande, autorisez votre navigateur à installer des applications.

Pour mettre à jour, installez la nouvelle version par-dessus l'ancienne : vos trajets et vos réglages restent. L'application
[Obtainium](https://github.com/ImranR98/Obtainium) peut vous signaler les nouvelles versions, à partir de l'adresse de cette page.

## Premier trajet

1. Au premier lancement, activez ce que vous acceptez : fond de carte, recherche d'adresse, calcul en ligne, points d'intérêt.
2. Ouvrez les réglages (l'icône aux curseurs), saisissez l'adresse et la clé du serveur, puis touchez « Enregistrer et tester ».
3. Dans l'onglet **Carte**, choisissez un départ et une arrivée : une adresse, votre position ou un point de la carte.
4. Touchez le bandeau du résultat pour comparer les variantes et voir le détail.
5. Pour passer ailleurs, appuyez longuement sur le tracé, puis glissez-le.
6. « Exporter en GPX », en bas du détail, envoie le trajet vers votre compteur.

## Premier voyage

1. Dans l'onglet **Voyages**, touchez « Créer un voyage ou une balade » et donnez le départ et l'arrivée.
2. Ajustez le chemin, puis touchez « Découper en étapes ».
3. Réglez les kilomètres par jour. Glissez un arrêt pour le déplacer, ou touchez-le pour choisir où dormir.
4. Touchez « Créer le voyage ». Le menu ⋮ du voyage, dans la liste, exporte un fichier GPX par étape.

Tout le reste est dans le **[guide d'utilisation](docs/GUIDE.md)**.

## Vos données

Vos trajets, voyages et remarques restent sur votre téléphone, hors des sauvegardes Android : **désinstaller Bifurk les efface**.

Rien n'est envoyé sans votre accord, donné séparément pour chaque usage et modifiable dans les réglages :

| Usage | Ce qui est envoyé | À qui |
|---|---|---|
| Fond de carte | La zone affichée | OpenFreeMap |
| Recherche d'adresse | Le texte saisi et le centre de la carte, à 1 km près | Photon |
| Calcul d'itinéraire | Les points du trajet | Le serveur que vous avez réglé |
| Points d'intérêt | Rien sur vos trajets : le fichier de toute la France est téléchargé | GitHub |
| Nom des arrêts | La position des arrêts d'un voyage, à 1 km près | Photon |

## À garder en tête

- Bifurk aide à préparer, il ne guide pas sur la route. Il ne connaît ni les travaux, ni l'état réel des chemins.
- Les cartes, les voies et les points d'intérêt viennent d'OpenStreetMap : il peut en manquer, et certains lieux ont pu fermer.
- Les durées et les dénivelés sont des estimations.
- Bifurk ne sait pas si un bivouac est permis. Vérifiez les règles du lieu.

Le guide détaille ces [limites](docs/GUIDE.md#limites-connues).

## Un problème, une idée ?

[Ouvrez un ticket](https://github.com/tutilus/bifurk/issues) en disant ce que vous faisiez et ce qui s'est passé. Il est public : n'y
mettez ni votre clé, ni un trajet qui montre où vous habitez.

## Pour aller plus loin

- [Guide d'utilisation](docs/GUIDE.md)
- [Installer un serveur de calcul](server/README.md)
- [Développer Bifurk](docs/DEVELOPPEMENT.md) et son [architecture](docs/ARCHITECTURE.md)
- [Nouveautés de chaque version](CHANGELOG.md)

## Licences

Code sous [licence MIT](LICENSE). Données cartographiques © les contributeurs
d'[OpenStreetMap](https://www.openstreetmap.org/copyright), sous licence ODbL. Police Atkinson Hyperlegible Next, © The Atkinson
Hyperlegible Next Project Authors, sous licence SIL Open Font License 1.1.
