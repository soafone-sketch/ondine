"""Lance un Navidrome de démonstration : artistes, titres et pochettes inventés, sons de synthèse."""
import hashlib, json, os, subprocess, sys, time, urllib.parse, urllib.request
from pathlib import Path

ici = Path(__file__).resolve().parent
travail = Path(sys.argv[1]).resolve()
musique = travail / "music"
MDP = "demo-ondine"
ALBUMS = [
    ("Marée haute", "Les Phares Éteints", 2025, ["Jusant", "Digue du nord", "Lampe-tempête", "Rien que l'écume", "Balise", "Retour au port"]),
    ("Kilomètre zéro", "Odile Marsan", 2024, ["Départ de nuit", "Station-service", "Les essuie-glaces", "Péage", "Bande blanche", "Arriver tôt"]),
    ("Papier calque", "Trio Verveine", 2023, ["Esquisse", "Trois ronds", "Gomme", "Contre-jour", "Marge", "Dernier trait"]),
    ("Heures creuses", "Kasimir Loup", 2025, ["23 h 40", "Fenêtre allumée", "Veilleuse", "Le frigo chante", "Insomnie douce", "Premier métro"]),
    ("Sel et lumière", "Odile Marsan", 2022, ["Marais", "Cristaux", "Sel sur la peau", "Midi blanc", "Paludière", "Reflets"]),
    ("Polder", "Nordet", 2021, ["Vent plat", "Canal", "Tulipe noire", "Écluse", "Moulin sept", "Horizon bas"]),
    ("Chambre 12", "Les Phares Éteints", 2023, ["Clé magnétique", "Couloir", "Minibar", "Ne pas déranger", "Vue sur cour", "Départ avant midi"]),
    ("Grand large", "Nordet", 2024, ["Hisser", "Bâbord", "Quart de nuit", "Calme blanc", "Spi", "Terre en vue"]),
]
musique.mkdir(parents=True, exist_ok=True)
taches = []
for a, (album, artiste, annee, titres) in enumerate(ALBUMS, 1):
    dossier = musique / f"{a}"
    dossier.mkdir(exist_ok=True)
    for n, titre in enumerate(titres, 1):
        f = 110 * 2 ** ((a * 3 + n * 2) % 12 / 12)
        son = f"aevalsrc=0.1*sin(2*PI*{f:.2f}*t)+0.07*sin(2*PI*{f*1.5:.2f}*t)+0.05*sin(2*PI*{f*2.52:.2f}*t):s=22050:d={150 + (a * 37 + n * 53) % 120}"
        taches.append(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", son, "-i", str(ici / f"{a}.jpg"), "-map", "0", "-map", "1",
                       "-c:a", "libmp3lame", "-b:a", "64k", "-c:v", "copy", "-id3v2_version", "3", "-disposition:v", "attached_pic",
                       "-metadata", f"title={titre}", "-metadata", f"artist={artiste}", "-metadata", f"album_artist={artiste}",
                       "-metadata", f"album={album}", "-metadata", f"track={n}", "-metadata", f"date={annee}", str(dossier / f"{n}.mp3")])
en_cours = []
for t in taches:
    en_cours.append(subprocess.Popen(t))
    if len(en_cours) >= 4:
        assert en_cours.pop(0).wait() == 0
assert all(p.wait() == 0 for p in en_cours)

(travail / "data").mkdir(exist_ok=True)
env = dict(os.environ, ND_DEVAUTOCREATEADMINPASSWORD=MDP, ND_MUSICFOLDER=str(musique), ND_DATAFOLDER=str(travail / "data"))
subprocess.Popen([str(travail / "navidrome")], env=env, stdout=open(travail / "navidrome.log", "w"), stderr=subprocess.STDOUT, start_new_session=True)

def api(methode, **p):
    jeton = hashlib.md5((MDP + "abc123").encode()).hexdigest()
    q = urllib.parse.urlencode(dict(u="admin", t=jeton, s="abc123", v="1.16.1", c="demo", f="json", **p), doseq=True)
    r = json.load(urllib.request.urlopen(f"http://localhost:4533/rest/{methode}?{q}", timeout=10))["subsonic-response"]
    assert r["status"] == "ok", r
    return r

for _ in range(60):
    time.sleep(1)
    try:
        chansons = api("search3", query="", songCount=100).get("searchResult3", {}).get("song", [])
        if len(chansons) == 48:
            break
    except OSError:
        pass
else:
    sys.exit("Navidrome n'a pas trouvé la musique")
par = {(c["album"], c["track"]): c["id"] for c in chansons}
for album, fois in (("Papier calque", 1), ("Polder", 1), ("Heures creuses", 2), ("Marée haute", 3)):
    for n in range(1, fois + 1):
        api("scrobble", id=par[album, n], submission="true")
    time.sleep(2)
for nom, choix in {
    "Dimanche matin": [("Papier calque", 1), ("Sel et lumière", 2), ("Papier calque", 4), ("Heures creuses", 5)],
    "Sur la route": [("Kilomètre zéro", n) for n in range(1, 7)] + [("Grand large", 1), ("Grand large", 5)],
    "Fin de soirée": [("Heures creuses", n) for n in range(1, 6)] + [("Chambre 12", 2)],
}.items():
    api("createPlaylist", name=nom, songId=[par[c] for c in choix])
for c in (("Marée haute", 1), ("Heures creuses", 3), ("Grand large", 3)):
    api("star", id=par[c])
print("Serveur prêt : 48 titres")
