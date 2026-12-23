# Serveur de routage Bifurk (BRouter)

BRouter 1.7.11 (licence MIT), construit depuis l'archive officielle (somme SHA-256 vérifiée).
Il utilise les profils officiels de BRouter et ceux de Bifurk (`../profiles/*.brf`, montés en
lecture seule).

## Développement local

```sh
cd server
./update-segments.sh              # télécharge la tuile de tiles-dev.txt (E0_N45, environ 125 Mo)
docker compose up -d --build      # compose.override.yml expose 127.0.0.1:17777
curl "http://127.0.0.1:17777/brouter?lonlats=2.3499,48.8530|2.1204,48.8049&profile=trekking&format=geojson"
```

Depuis l'émulateur Android : `http://10.0.2.2:17777`.

Après avoir modifié un profil de `profiles/`, il n'y a rien à faire : les liens symboliques et la
relecture par BRouter suffisent. Après avoir **ajouté** un nouveau fichier `.brf`, relancez avec
`docker compose restart`.

## Données (segments .rd5)

| Fichier | Contenu | Taille |
|---|---|---|
| `tiles-dev.txt` | E0_N45 (Paris, Centre, Auvergne) | environ 125 Mo |
| `tiles-france.txt` | 7 tuiles de la France métropolitaine | environ 810 Mo |

`update-segments.sh` ne retélécharge une tuile que si brouter.de en publie une plus récente.
Prévoir environ 2 Go de disque (données et marge pendant la mise à jour).

## VPS

Prérequis : Docker avec Compose, un Traefik (v2 ou v3) déjà en place avec un point d'entrée HTTPS et un
résolveur de certificats, et un nom de domaine qui pointe vers le VPS.

```sh
git clone <dépôt> bifurk && cd bifurk/server
cp .env.example .env               # adapter le domaine et les noms utilisés par Traefik
./new-key.sh                       # affiche la clé une seule fois : la noter
./update-segments.sh tiles-france.txt
docker compose up -d --build       # .env choisit docker-compose.prod.yml
./check.sh https://routage.exemple.fr
```

Traefik ne relie BRouter qu'une fois le conteneur déclaré sain, au plus une minute après le démarrage :
d'ici là, il répond 404. Dans l'application : Réglages, adresse `https://…` et clé, « Enregistrer et tester ».

- **Accès** : seul `/brouter` est exposé, avec la clé. L'envoi de profils (`/brouter/profile`) n'est relié à rien.
  Aucun port n'est publié.
- **Limite de débit** : par adresse IP, 2 requêtes par seconde en moyenne et 30 d'affilée, puis réponse 429. Si un
  autre proxy (Cloudflare…) précède Traefik, tous les utilisateurs partagent la même limite : régler alors
  `ratelimit.sourcecriterion`.
- **Changer la clé** : `./new-key.sh`, puis `docker compose up -d`. La clé est commune à tous les utilisateurs :
  la changer oblige chacun à saisir la nouvelle. Les comptes viendront avec le jalon 11.
- **Mettre à jour** : `git pull && docker compose up -d --build`, puis `docker compose restart` si un profil a été
  ajouté.
- **Segments**, chaque lundi à 4 h (`crontab -e`) :

```cron
0 4 * * 1  cd /chemin/bifurk/server && ./update-segments.sh tiles-france.txt >> segments.log 2>&1
```

## Limites connues

- **Temps de calcul** : sur le poste de développement (Xeon E3-1505M v6), un trajet de 21 km
  dans Paris prend environ 11 s avec `trekking` ou `safety` (3 s avec `shortest`). Le serveur
  public brouter.de répond en 2 s, avec un résultat identique. Les trois variantes de Bifurk, calculées
  en parallèle, prennent environ 10 s pour 15 km dans Paris et 1 s pour 45 km en zone peu dense. Ni la mémoire, ni le disque, ni la
  version de Java n'expliquent l'écart. Il faudra mesurer sur le VPS.
- Si Docker n'a pas BuildKit, le Dockerfile reste compatible avec le constructeur classique.
