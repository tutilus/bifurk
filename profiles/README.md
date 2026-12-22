# Profils de routage BRouter de Bifurk

Source unique, partagée entre le serveur (dossier monté dans le conteneur) et l'application (`.json`
et `.brf` copiés dans les assets, sous `profiles/`, au moment du build).

| Fichier | Rôle |
|---|---|
| `catalog.json` | Variantes proposées (ordre d'affichage, libellé, fichier `.brf`) et réglages par type de vélo |
| `bikes.json` | Types de vélo, vélo par défaut, vitesses et effet de la pente (durée calculée par l'application) |
| `safe.brf` | « Sécurisée » : pistes, voies vertes et rues apaisées ; grands axes en dernier recours |
| `slow.brf` | « Voies lentes » : rues à 50 km/h ou moins, même sans aménagement ; routes rapides évitées |
| `short.brf` | « Courte » : la distance presque seule |
| `touristic.brf` | « Touristique » : itinéraires balisés, voies vertes, eau et forêts, peu de trafic |
| `LICENSE-brouter.txt` | Licence MIT de BRouter, dont viennent les règles d'accès |

## Modifier ou ajouter un profil

- **Régler un coût** : modifier le `.brf`. Le serveur le relit à la requête suivante.
- **Régler un vélo** : les vitesses dans `bikes.json` ; les coûts dans `catalog.json`
  (`bikeOverrides`), où chaque clé est une variable déclarée dans le bloc `global` de **tous** les `.brf` ; un test le vérifie.
- **Ajouter une variante** : un `.brf`, une entrée dans `catalog.json`, puis
  `docker compose restart` côté serveur. Aucun code à changer. Ne pas reprendre le nom d'un profil
  officiel de BRouter (`safety`, `shortest`, `trekking`…).

Le coût par mètre vaut 1 pour une voie idéale : un facteur 4 veut dire qu'un détour quatre fois plus
long est accepté pour éviter la voie. Il ne doit jamais être inférieur à 1.

Les blocs « Droit de passage » et « Aménagements cyclables » sont identiques dans tous les fichiers
(BRouter n'a pas d'inclusion) : toute correction est à reporter partout.
