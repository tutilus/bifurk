# Serveur BRouter pour Bifurk, construit depuis l'archive officielle (licence MIT), avec les profils de
# Bifurk et la mise à jour des segments. Contexte : la racine du dépôt.
#   docker build -f server/Dockerfile -t bifurk-brouter .
FROM docker.io/library/eclipse-temurin:17-jre-jammy

ARG BROUTER_VERSION=1.7.11
ARG BROUTER_SHA256=d90c0849020d93bec4e0c194f5904b65b768db7a1af72cac3390d9cde7b2693e

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl unzip \
    && rm -rf /var/lib/apt/lists/*

RUN curl -fsSL -o /tmp/brouter.zip \
        "https://github.com/abrensch/brouter/releases/download/v${BROUTER_VERSION}/brouter-${BROUTER_VERSION}.zip" \
    && echo "${BROUTER_SHA256}  /tmp/brouter.zip" | sha256sum -c - \
    && unzip -q /tmp/brouter.zip -d /tmp \
    && mkdir -p /opt/brouter \
    && mv /tmp/brouter-${BROUTER_VERSION}/brouter-${BROUTER_VERSION}-all.jar /opt/brouter/brouter.jar \
    && mv /tmp/brouter-${BROUTER_VERSION}/profiles2 /opt/brouter/profiles2 \
    && rm -rf /tmp/brouter*

RUN groupadd --gid 1000 brouter \
    && useradd --uid 1000 --gid brouter --home-dir /opt/brouter --no-create-home brouter \
    && mkdir -p /segments4 /customprofiles /bifurk-profiles \
    && chown brouter:brouter /customprofiles /segments4

COPY server/entrypoint.sh /opt/brouter/entrypoint.sh
COPY profiles/*.brf profiles/LICENSE-brouter.txt /bifurk-profiles/
# Téléchargement des segments : même image, autre commande (/opt/bifurk/update-segments.sh).
COPY server/update-segments.sh /opt/bifurk/
COPY server/tiles-*.txt /opt/bifurk/
ENV SEGMENTS_DIR=/segments4

USER brouter
EXPOSE 17777
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s \
    CMD curl -s "http://localhost:17777/brouter?lonlats=0,0|0,0&profile=trekking&format=geojson" -o /dev/null -w '%{http_code}' | grep -qE '^(200|400|500)$' || exit 1
ENTRYPOINT ["/opt/brouter/entrypoint.sh"]
