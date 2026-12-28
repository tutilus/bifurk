# Serveur de routage Bifurk (BRouter)

BRouter 1.7.11 (licence MIT), construit depuis l'archive officielle (somme SHA-256 vérifiée).
Il utilise les profils officiels de BRouter et ceux de Bifurk (`../profiles/*.brf`, montés en
lecture seule).

## Développement local

```sh
task server:segments              # télécharge la tuile de tiles-dev.txt (E0_N45, environ 125 Mo)
task server:up                    # compose.override.yml expose 127.0.0.1:17777
curl "http://127.0.0.1:17777/brouter?lonlats=2.3499,48.8530|2.1204,48.8049&profile=trekking&format=geojson"
```

Depuis l'émulateur Android : `http://10.0.2.2:17777`.

Après avoir modifié un profil de `profiles/`, il n'y a rien à faire : les liens symboliques et la
relecture par BRouter suffisent. Après avoir **ajouté** un nouveau fichier `.brf`, relancez avec
`task server:restart`.

## Données (segments .rd5)

| Fichier | Contenu | Taille |
|---|---|---|
| `tiles-dev.txt` | E0_N45 (Paris, Centre, Auvergne) | environ 125 Mo |
| `tiles-france.txt` | 7 tuiles de la France métropolitaine | environ 810 Mo |

`update-segments.sh` ne retélécharge une tuile que si brouter.de en publie une plus récente.
Prévoir environ 2 Go de disque (données et marge pendant la mise à jour).

## VPS

Le VPS fait tourner des quadlets Podman, versionnés dans le dépôt privé de configuration (`quadlets/bifurk/`).
Ce dépôt-ci ne fournit que l'image, `ghcr.io/tutilus/bifurk-brouter` : BRouter, profils de Bifurk et script de
mise à jour des segments.

- **Publier une version** : fusionner la demande préparée par release-please (voir « Versions » dans
  [`docs/DEVELOPPEMENT.md`](../docs/DEVELOPPEMENT.md)) ; l'image est alors construite, essayée et publiée. Un changement de profil n'arrive donc sur le VPS
  qu'avec une nouvelle version. En local : `task server:image`.
- **Segments** : la même image, lancée avec `/opt/bifurk/update-segments.sh /opt/bifurk/tiles-france.txt`, les
  télécharge dans le volume `/segments4`. BRouter lit ce volume, sans redémarrage après une mise à jour.
- **Accès** (Traefik) : seul `/brouter` est exposé, avec une clé et une limite de débit. L'envoi de profils
  (`/brouter/profile`) n'est relié à rien.
- **Créer ou changer la clé** : `task server:key` affiche la clé, à donner aux utilisateurs, et son empreinte, à mettre
  dans la configuration de Traefik. La clé est commune à tous.
- **Vérifier** : `task server:check -- https://bifurk.exemple.fr` (la clé est demandée).

Dans l'application : Réglages, adresse `https://…` et clé, « Enregistrer et tester ».

## Limites connues

- **Temps de calcul** : sur le poste de développement (Xeon E3-1505M v6), un trajet de 21 km
  dans Paris prend environ 11 s avec `trekking` ou `safety` (3 s avec `shortest`). Le serveur
  public brouter.de répond en 2 s, avec un résultat identique. Les trois variantes de Bifurk, calculées
  en parallèle, prennent environ 10 s pour 15 km dans Paris et 1 s pour 45 km en zone peu dense. Ni la mémoire, ni le disque, ni la
  version de Java n'expliquent l'écart.
- **Sur le VPS** (0.2.0, mesuré le 2026-12-24 depuis un téléphone), les trois variantes prennent 0,4 à 0,6 s sur des
  trajets courants, 2,5 s pour une traversée de Paris et 6,7 s de Cercy-la-Tour à Paris. Rien à optimiser pour l'instant.
  Pour relire ces durées sans afficher les coordonnées des trajets, avec l'utilisateur des conteneurs :
  ```sh
  podman logs --tail 60 bifurk-brouter 2>&1 | sed -nE 's/^([^ ]+) .*ms=([0-9]+) .*[?&]profile=([a-z]+).*/\1  \3  \2 ms/p'
  ```
- Si Docker n'a pas BuildKit, le Dockerfile reste compatible avec le constructeur classique.
