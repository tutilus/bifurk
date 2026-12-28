# Serveur de calcul de Bifurk

L'application Bifurk n'embarque pas les cartes nécessaires au calcul d'un itinéraire : elle interroge un serveur. Il n'en existe pas de
public. Ce dossier contient tout pour installer le vôtre, pour vous ou pour quelques proches.

- [À quoi il sert](#à-quoi-il-sert)
- [L'installer](#linstaller)
- [L'entretenir](#lentretenir)
- [Vie privée](#vie-privée)
- [Autres installations](#autres-installations)
- [L'essayer sur son ordinateur](#lessayer-sur-son-ordinateur)
- [En cas de problème](#en-cas-de-problème)

## À quoi il sert

L'application envoie les points d'un trajet et le type de chemin voulu (sécurisé, optimisé ou court). Le serveur renvoie le tracé, avec
l'altitude et la nature de chaque voie. Tout le reste se fait sur le téléphone : durée, dénivelé, couleurs, points d'intérêt, voyages.

Le calcul est fait par [BRouter](https://github.com/abrensch/brouter), un moteur libre conçu pour le vélo, à partir des données
d'OpenStreetMap. Bifurk y ajoute ses propres [profils](../profiles/README.md), qui disent quelles voies préférer : **un serveur BRouter
ordinaire ne suffit donc pas**.

Le serveur ne connaît ni compte, ni trajet enregistré, et ne gère ni le fond de carte ni la recherche d'adresse.

## L'installer

### Ce qu'il faut

- Une machine Linux joignable depuis internet, avec 2 Go de mémoire et 3 Go de disque pour la France.
- [Docker](https://docs.docker.com/engine/install/) avec Compose, et `git`.
- Un **nom de domaine** qui pointe vers cette machine, et les ports 80 et 443 ouverts. L'application exige le HTTPS ; le certificat est
  obtenu et renouvelé tout seul.

### Étapes

1. Récupérez les sources :
   ```sh
   git clone https://github.com/tutilus/bifurk.git
   cd bifurk/server/deploy
   cp .env.example .env
   ```
2. Créez une clé et notez-la : c'est elle qu'il faudra saisir dans l'application.
   ```sh
   openssl rand -hex 16
   ```
3. Calculez son empreinte. La commande attend la clé : collez-la, puis validez avec Entrée.
   ```sh
   docker run --rm -i caddy:2 caddy hash-password
   ```
4. Dans `.env`, indiquez votre domaine et cette empreinte, **entre apostrophes**.
5. Construisez le serveur, téléchargez les données de France (environ 810 Mo), puis démarrez :
   ```sh
   docker compose build
   docker compose run --rm segments
   docker compose up -d
   ```
6. Vérifiez, avec votre domaine :
   ```sh
   ../check.sh https://routage.exemple.fr
   ```
   Le script demande la clé. Il contrôle qu'elle est exigée, qu'un trajet se calcule et que rien d'autre n'est exposé. Son trajet d'essai
   est dans la Nièvre : sans la tuile `E0_N45`, cette ligne échoue.

Dans l'application, ouvrez les réglages, saisissez `https://` suivi de votre domaine et la clé, puis « Enregistrer et tester ».

### Choisir les régions

Les données sont découpées en tuiles de 5° sur 5°. Celles de France métropolitaine sont dans [`tiles-france.txt`](tiles-france.txt), avec
leur taille. Pour une région seulement, ou un autre pays, nommez les tuiles par leur coin sud-ouest :

```sh
docker compose run --rm segments E0_N45 E5_N45
```

Un trajet qui sort des tuiles téléchargées est refusé, avec un message clair dans l'application.

## L'entretenir

Ces commandes se lancent depuis `server/deploy`.

- **Mettre à jour les données** : `docker compose run --rm segments`, sans arrêter le serveur. Seules les tuiles plus récentes sont
  téléchargées. Une fois par semaine suffit, par exemple avec `cron`, la nuit du dimanche au lundi :
  ```
  30 4 * * 1  cd /chemin/vers/bifurk/server/deploy && docker compose run --rm segments
  ```
  Si vous avez choisi vos tuiles, ajoutez-les à la fin de la commande.
- **Mettre à jour le serveur** : `git pull`, puis `docker compose up -d --build`. C'est aussi ainsi qu'arrivent les nouveaux profils.
- **Changer la clé** : remplacez l'empreinte dans `.env`, puis `docker compose up -d`. La clé est la même pour tous les utilisateurs :
  chacun devra saisir la nouvelle.
- **Arrêter** : `docker compose down`. Les données restent ; `docker compose down -v` les efface aussi.

## Vie privée

- Celui qui gère le serveur peut voir les points des trajets demandés : BRouter les écrit dans son journal. L'exemple n'en garde
  qu'un mégaoctet. Prévenez les personnes à qui vous donnez la clé.
- La clé est vérifiée avant tout calcul. Sans elle, n'importe qui pourrait utiliser votre machine.
- L'envoi de profils à BRouter (`/brouter/profile`) n'est pas exposé.

## Autres installations

**Avec l'image déjà construite**, sur un processeur x86-64 : décommentez `BIFURK_IMAGE` dans `.env` et passez l'étape
`docker compose build`. Pour mettre à jour : `docker compose pull`, puis `docker compose up -d --no-build`. Sur ARM, construisez depuis les
sources.

**Avec votre propre proxy** (Traefik, nginx…) : lancez seulement l'image. Votre proxy doit :

- servir en HTTPS et n'exposer que `/brouter`, vers le port 17777 du conteneur ;
- demander une authentification HTTP Basic, avec l'utilisateur `bifurk` et la clé pour mot de passe ;
- attendre une réponse au moins 60 secondes, car un long trajet peut être lent à calculer.

[`new-key.sh`](new-key.sh) crée une clé et son empreinte au format `apr1`, que lisent Traefik et nginx.

| Réglage de l'image | Rôle |
|---|---|
| `/segments4` | Volume des données ; lecture seule possible pour le serveur |
| `JAVA_OPTS` | Mémoire (`-Xmx`) et durée maximale d'un calcul en secondes (`-DmaxRunningTime`) |
| `MAXTHREADS` | Calculs simultanés, 4 par défaut. Un trajet en demande trois, un par variante |
| `/opt/bifurk/update-segments.sh` | À lancer à la place du serveur pour télécharger les données |

## L'essayer sur son ordinateur

Pour développer, sans clé ni HTTPS, avec une seule tuile (de Paris au Massif central, environ 125 Mo). Depuis `server/` :

```sh
./update-segments.sh
docker compose up -d --build
curl "http://127.0.0.1:17777/brouter?lonlats=2.3499,48.8530|2.1204,48.8049&profile=safe&format=geojson"
```

- Ce serveur n'écoute que sur votre ordinateur. L'émulateur Android le joint à l'adresse `http://10.0.2.2:17777`, un téléphone non.
- Un profil modifié dans `profiles/` sert dès la requête suivante. Après en avoir ajouté un, relancez avec `docker compose restart`.
- Les mêmes commandes existent avec `task` (`task server:segments`, `task server:up`…) : voir
  [Développer Bifurk](../docs/DEVELOPPEMENT.md).

## En cas de problème

| Ce que vous voyez | À vérifier |
|---|---|
| L'application dit que le serveur refuse la clé | La clé saisie, et l'empreinte entre apostrophes dans `.env` |
| Aucune réponse, ou certificat invalide | Le domaine pointe vers la machine, les ports 80 et 443 sont ouverts ; `docker compose logs caddy` |
| Le trajet sort de la zone couverte | Il manque une tuile : [choisir les régions](#choisir-les-régions) |
| Les calculs sont lents | Un trajet en grande ville explore beaucoup plus de rues qu'à la campagne. Un processeur rapide aide plus que la mémoire |

## Licences

BRouter est sous licence MIT, comme Bifurk. L'image le construit depuis son archive officielle, dont l'empreinte est vérifiée. Les données
de routage viennent de [brouter.de](https://brouter.de), d'après [OpenStreetMap](https://www.openstreetmap.org/copyright) (licence ODbL).
