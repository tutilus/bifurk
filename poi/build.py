#!/usr/bin/env python3
"""Extrait d'OpenStreetMap les points d'intérêt de France (categories.json) dans un fichier compressé.

    poi/build.py build/poi-france.tsv.gz              # interroge Overpass
    poi/build.py build/poi-france.tsv.gz export.tsv   # relit une réponse d'Overpass déjà téléchargée

Format du fichier : voir poi/README.md. Bibliothèque standard seulement.
"""
import datetime
import gzip
import json
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

OVERPASS = "https://overpass-api.de/api/interpreter"
FORMAT_VERSION = 1
# Exclus dans toutes les catégories.
EXCLUDE = ["access=private", "access=no"]
CATEGORIES = json.loads(pathlib.Path(__file__).with_name("categories.json").read_text("utf-8"))


def conditions(text):
    return [tuple(part.split("=", 1)) for part in text.split(",")]


def matches(tags, text):
    return all(tags.get(key) == value for key, value in conditions(text))


def tag_keys():
    texts = list(EXCLUDE)
    for category in CATEGORIES:
        texts += category.get("exclude", [])
        for selector in category["osm"]:
            texts += [selector["tags"]] + [selector[k] for k in ("uncertain_unless",) if k in selector]
    return sorted({key for text in texts for key, _ in conditions(text)}) + ["name", "opening_hours"]


def query():
    selectors = "".join(
        "nwr" + "".join(f'["{k}"="{v}"]' for k, v in conditions(s["tags"])) + "(area.france);"
        for category in CATEGORIES
        for s in category["osm"]
    )
    columns = ",".join(["::type", "::id", "::lat", "::lon"] + [f'"{key}"' for key in tag_keys()])
    return (
        f'[out:csv({columns};false;"\\t")][timeout:180];'
        'area["ISO3166-1"="FR"]["admin_level"="2"]->.france;'
        f"({selectors});out center;"
    )


def download():
    data = urllib.parse.urlencode({"data": query()}).encode()
    request = urllib.request.Request(OVERPASS, data, {"User-Agent": "poi-extract/1.0"})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(request, timeout=240) as response:
                return response.read().decode("utf-8")
        except (urllib.error.URLError, TimeoutError) as error:
            print(f"Overpass : {error} (essai {attempt + 1} sur 5)", file=sys.stderr)
            if attempt < 4:
                time.sleep(60 * (attempt + 1))
    sys.exit("Overpass ne répond pas : fichier précédent conservé.")


def unquote(cell):
    """Overpass met entre guillemets les valeurs qui en contiennent, ou qui ont une virgule."""
    cell = cell.strip()
    if len(cell) >= 2 and cell[0] == cell[-1] == '"':
        cell = cell[1:-1].replace('""', '"')
    return cell


def parse(text):
    """Renvoie (catégorie, latitude, longitude, incertain, nom, horaires), coordonnées en 1e-5 degré."""
    keys = tag_keys()
    points = set()
    for line in text.split("\n"):
        cells = line.split("\t")
        # Un nom qui contient une tabulation ou un saut de ligne décale les colonnes : on ignore ces rares cas.
        if len(cells) != 4 + len(keys) or not cells[2] or not cells[3]:
            continue
        tags = dict(zip(keys, map(unquote, cells[4:])))
        if any(matches(tags, text) for text in EXCLUDE):
            continue
        for index, category in enumerate(CATEGORIES):
            selector = next((s for s in category["osm"] if matches(tags, s["tags"])), None)
            if selector is None or any(matches(tags, text) for text in category.get("exclude", [])):
                continue
            unless = selector.get("uncertain_unless")
            uncertain = unless is not None and not matches(tags, unless)
            lat, lon = (round(float(cell) * 1e5) for cell in cells[2:4])
            points.add((index, lat, lon, uncertain, tags["name"], tags["opening_hours"]))
    return points


def encode(points, date):
    # Par bandes de 0,05° : les écarts entre voisins restent petits et se compressent bien.
    ordered = sorted(points, key=lambda p: (p[1] // 5000, p[2], p))
    ids = ",".join(category["id"] for category in CATEGORIES)
    lines = [f"bifurk-poi\t{FORMAT_VERSION}\t{date}\t{len(ordered)}\t{ids}"]
    lat = lon = 0
    for category, new_lat, new_lon, uncertain, name, hours in ordered:
        lines.append(f"{category}\t{new_lat - lat}\t{new_lon - lon}\t{'?' if uncertain else ''}\t{name}\t{hours}")
        lat, lon = new_lat, new_lon
    return ("\n".join(lines) + "\n").encode("utf-8")


def main():
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    text = pathlib.Path(sys.argv[2]).read_text("utf-8") if len(sys.argv) == 3 else download()
    points = parse(text)
    for index, category in enumerate(CATEGORIES):
        found = [p for p in points if p[0] == index]
        print(f"{category['label']} : {len(found)}, dont {sum(p[3] for p in found)} incertains")
        # Une réponse tronquée ne doit pas remplacer un bon fichier.
        if len(found) < category["min_count"]:
            sys.exit(f"Moins de {category['min_count']} : réponse incomplète, fichier non écrit.")
    out = pathlib.Path(sys.argv[1])
    out.parent.mkdir(parents=True, exist_ok=True)
    date = datetime.datetime.now(datetime.timezone.utc).date().isoformat()
    out.write_bytes(gzip.compress(encode(points, date), 9, mtime=0))
    print(f"{out} : {out.stat().st_size / 1e6:.1f} Mo")


if __name__ == "__main__":
    main()
