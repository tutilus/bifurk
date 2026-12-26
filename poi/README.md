# Points d'intérêt

`build.py` extrait d'OpenStreetMap, par [Overpass](https://overpass-api.de/), les points d'intérêt de toute la France
(outre-mer compris) dans un seul fichier d'environ 2,6 Mo. L'application le télécharge, puis cherche elle-même
autour du trajet : aucun trajet n'est envoyé, et la recherche marche hors ligne.

```sh
task poi:build                    # écrit build/poi-france.tsv.gz
```

- **Publication** : `.github/workflows/poi.yml`, chaque lundi, après une modification de ce dossier ou à la demande. Le
  fichier est joint à la version GitHub `points-interet`, marquée « pre-release » pour ne pas passer pour la dernière
  version de l'application.
- GitHub suspend les tâches planifiées d'un dépôt public après 60 jours sans activité : les relancer dans l'onglet
  Actions. En attendant, l'application garde le fichier qu'elle a.
- **Adresse** : `POI_URL` dans `app/build.gradle.kts`.

## Catégories (`categories.json`)

- `osm` : tags recherchés, séparés par des virgules s'il en faut plusieurs ensemble. Avec `uncertain_unless`, le point est
  « incertain » sans ce tag : un robinet dont la potabilité n'est pas indiquée.
- `exclude` : tags qui écartent un point. Les accès privés le sont toujours.
- `gpx_type` : `<type>` des fichiers GPX exportés, le seul champ que lit Bryton Active. Mots reconnus à l'essai :
  - goutte : « Water » ; fourchette : « Restaurant », « Food », « Cafe », « Store » ;
  - groupe de personnes : « Rest Area », « Meeting Spot », « Bike Shop » ; croix : « First Aid », « Aid Station » ;
  - montagne : « Summit », « Peak » ; coche : « Checkpoint », « Check Point », « Info », « Transition » ; « S » : « Sprint » ;
  - tout autre mot donne une cible, dont « Toilet », « Campground », « Bakery », « Pharmacy » et « Mountain ».
- `gpx_symbol` : symbole écrit dans les fichiers GPX exportés, parmi les noms de Garmin, que d'autres applications lisent aussi.
- `min_count` : en dessous, la réponse d'Overpass est jugée incomplète et rien n'est publié.
- Une nouvelle catégorie demande aussi une icône dans `PoiIcons` ; sinon, elle s'affiche avec une épingle.
- Une application plus récente que son fichier n'y trouve pas les nouvelles catégories : elle ne doit pas en conclure qu'il
  n'y a aucun point (`PoiStore.hasNear` rend alors `null`).

## Format

Texte UTF-8 compressé en gzip, une ligne par point, colonnes séparées par des tabulations :
1. En-tête : `bifurk-poi`, version du format, date, nombre de points, catégories séparées par des virgules.
2. Points : numéro de la catégorie dans l'en-tête, écarts de latitude et de longitude avec la ligne précédente
   (en 1e-5 degré), `?` si le point est incertain, nom, horaires au format `opening_hours` d'OSM.

Données © les contributeurs d'OpenStreetMap, sous licence [ODbL](https://opendatacommons.org/licenses/odbl/).
