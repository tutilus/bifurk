#!/bin/sh
# Assemble le dossier de profils : profils officiels de BRouter + profils Bifurk
# (dépôt : profiles/, monté en lecture seule). Les liens symboliques permettent de
# modifier un profil Bifurk sans redémarrer le conteneur.
set -e
PROFILES=/tmp/profiles
mkdir -p "$PROFILES"
ln -sf /opt/brouter/profiles2/* "$PROFILES"/
for f in /bifurk-profiles/*.brf; do
    [ -e "$f" ] && ln -sf "$f" "$PROFILES"/
done

# java -cp brouter.jar btools.server.RouteServer <segments> <profils> <profils perso> <port> <threads> [adresse]
exec java ${JAVA_OPTS:--Xmx512M -Xms128M -DmaxRunningTime=60 -DuseRFCMimeType=false} \
    -cp /opt/brouter/brouter.jar btools.server.RouteServer \
    /segments4 "$PROFILES" /customprofiles 17777 "${MAXTHREADS:-4}"
