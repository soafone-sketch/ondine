"""Parcourt l'app sur un émulateur, vérifie qu'elle joue vraiment du son et prend les captures du README."""
import re, subprocess, sys, time
from pathlib import Path
import uiautomator2 as u2
from PIL import Image

sortie = Path("docs/captures")
sortie.mkdir(parents=True, exist_ok=True)

def adb(*a):
    return subprocess.run(["adb", "shell", *a], capture_output=True, text=True, timeout=60).stdout

def photo(nom):
    time.sleep(1.5)
    image = d.screenshot()
    image.convert("RGB").resize((540, round(540 * image.height / image.width)), Image.LANCZOS).save(sortie / f"{nom}.png")
    print("capture", nom, flush=True)

def touche(**k):
    e = d(**k)
    assert e.wait(timeout=20), f"introuvable : {k}"
    e.click()
    time.sleep(1)

def lecture():
    # Limité à la session de l'app : état et position.
    bloc = adb("dumpsys", "media_session").split("fr.ondine.player", 1)[-1]
    m = re.search(r"state=PlaybackState \{state=(\w+)[^,]*, position=(\d+)", bloc)
    return (m.group(1), int(m.group(2))) if m else ("AUCUN", 0)

def attend_lecture(etape):
    for _ in range(20):
        etat, _p = lecture()
        if etat in ("PLAYING", "3"):
            print("OK lecture :", etape, flush=True)
            return
        time.sleep(1)
    raise AssertionError(f"pas de lecture : {etape} {lecture()}")

# Le téléphone virtuel est lent au démarrage : on masque ses alertes « ne répond pas » et on le laisse se poser.
adb("settings", "put", "global", "hide_error_dialogs", "1")
adb("settings", "put", "global", "sysui_demo_allowed", "1")
time.sleep(45)
for extra in (["enter"], ["clock", "-e", "hhmm", "0941"], ["battery", "-e", "level", "100", "-e", "plugged", "false"],
              ["network", "-e", "wifi", "show", "-e", "level", "4", "-e", "fully", "true", "-e", "mobile", "hide"], ["notifications", "-e", "visible", "false"]):
    adb("am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", *extra)

d = u2.connect()
if d(text="Wait").exists:
    d(text="Wait").click()
try:
    d.app_start("fr.ondine.player")
    assert d(text="Se connecter").wait(timeout=60)
    for i, texte in enumerate(("musique.exemple.fr", "camille", "demo-ondine")):
        d(className="android.widget.EditText", instance=i).set_text(texte)
    photo("connexion")
    for i, texte in enumerate(("10.0.2.2:4533", "admin")):
        d(className="android.widget.EditText", instance=i).set_text(texte)
    touche(text="Se connecter")
    assert d(text="Au fil de l'eau").wait(timeout=40)
    time.sleep(6)
    photo("accueil")

    # Le bouton n'existe que si les services Google du téléphone virtuel sont assez récents.
    if d(description="Écouter sur un Chromecast").wait(timeout=10):
        touche(description="Écouter sur un Chromecast")
        assert d(text="Ce téléphone").wait(timeout=10)
        photo("chromecast")
        d.press("back")
        time.sleep(1)
    else:
        print("Chromecast indisponible sur ce téléphone virtuel", flush=True)

    touche(text="Marée haute")
    assert d(text="Digue du nord").wait(timeout=20)
    time.sleep(3)
    photo("album")
    touche(description="Tout télécharger")
    touche(text="Écouter")
    attend_lecture("en ligne")

    # Écran éteint : la lecture doit continuer.
    d.screen_off()
    avant = lecture()[1]
    time.sleep(8)
    attend_lecture("écran éteint")
    d.screen_on()
    adb("wm", "dismiss-keyguard")
    time.sleep(2)

    bas = d(text="Accueil").info["bounds"]["top"]
    hauteur = d.info["displayHeight"]
    d.click(300, bas - round(hauteur * 0.085))
    assert d(description="Réduire le lecteur").wait(timeout=15)
    time.sleep(3)
    photo("lecteur")

    touche(text="Égaliseur")
    touche(text="Rock")
    photo("egaliseur")
    bande = d(descriptionStartsWith="125 hertz").info["bounds"]
    x = (bande["left"] + bande["right"]) // 2
    haut, bas_ = bande["top"], bande["bottom"]
    d.click(x, haut + (bas_ - haut) // 5)
    touche(text="Enregistrer ce réglage")
    d(className="android.widget.EditText").set_text("Ma voiture")
    photo("prereglage")
    touche(text="Enregistrer")
    assert d(text="Ma voiture").wait(timeout=10)
    print("OK préréglage enregistré", flush=True)
    attend_lecture("égaliseur actif")

    touche(text="Recherche")
    d(className="android.widget.EditText").set_text("sel")
    assert d(text="Cristaux").wait(timeout=20)
    d.press("back")  # ferme le clavier
    time.sleep(3)
    photo("recherche")

    touche(text="Bibliothèque")
    assert d(text="Dimanche matin").wait(timeout=20)
    time.sleep(3)
    photo("bibliotheque")
    # Playlist : créer, remplir, réordonner, renommer, supprimer.
    touche(text="Nouvelle playlist")
    d(className="android.widget.EditText").set_text("Essai")
    touche(text="Créer")
    assert d(textContains="Cette playlist est vide").wait(timeout=20)
    touche(text="Bibliothèque")
    touche(text="Dimanche matin")
    assert d(text="Esquisse").wait(timeout=20)
    touche(description="Modifier la playlist")
    assert d(description="Déplacer Esquisse").wait(timeout=20)
    time.sleep(2)
    photo("playlist")
    depart = d(description="Déplacer Esquisse").center()
    arrivee = d(description="Déplacer Contre-jour").center()
    d.drag(depart[0], depart[1], arrivee[0], arrivee[1] + 10, 1.5)
    time.sleep(1)
    hauts = {t: d(description=f"Déplacer {t}").center()[1] for t in ("Esquisse", "Contre-jour")}
    assert hauts["Esquisse"] > hauts["Contre-jour"], f"déplacement raté : {hauts}"
    touche(description="Retirer Cristaux")
    d(className="android.widget.EditText").set_text("Dimanche soir")
    touche(text="Enregistrer")
    assert d(text="Écouter").wait(timeout=20) and d(text="Dimanche soir").wait(timeout=20)
    assert d(textStartsWith="3 titres").wait(timeout=20)
    print("OK playlist modifiée", flush=True)
    time.sleep(5)  # le message de confirmation recouvre un instant le haut de l'écran
    touche(text="Bibliothèque")
    touche(text="Essai")
    touche(description="Modifier la playlist")
    touche(description="Supprimer la playlist")
    touche(text="Supprimer")
    assert d(text="Dimanche soir").wait(timeout=20) and d(text="Essai").wait_gone(timeout=20)
    print("OK playlist supprimée", flush=True)
    touche(text="Téléchargés")
    assert d(text="6 titres").wait(timeout=60)
    photo("telecharges")

    # Mode avion : un titre téléchargé doit se lancer.
    adb("cmd", "connectivity", "airplane-mode", "enable")
    time.sleep(4)
    touche(text="Balise")
    time.sleep(3)
    attend_lecture("mode avion")
    assert "Balise" in adb("dumpsys", "media_session"), "le titre téléchargé n'est pas celui en cours"
    adb("cmd", "connectivity", "airplane-mode", "disable")
    (sortie / "erreur.png").unlink(missing_ok=True)
    (sortie / "erreur.txt").unlink(missing_ok=True)
except BaseException as e:
    d.screenshot().save(sortie / "erreur.png")
    journal = adb("logcat", "-d", "-t", "4000")
    utile = [l for l in journal.splitlines() if re.search(r"AndroidRuntime|ondine|ExoPlayer|MediaSession", l)][-80:]
    (sortie / "erreur.txt").write_text(repr(e) + "\n" + str(lecture()) + "\n" + "\n".join(utile))
    raise
