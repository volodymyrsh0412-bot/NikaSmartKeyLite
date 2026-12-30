# Nika: writes the release notes of a build. One line per commit: "- <7 characters of the hash> <uk>§§<ru>§§<en>§§...".
# The updater of the app shows the text of the newest commit only, in the language of the phone. So only the newest
# commit has all the languages: the notes of a release on GitHub have a limit of size.
# How a commit message is written: see nika_texts.py.
import subprocess
import sys

from nika_texts import SEP, parse, row

mode = sys.argv[1] if len(sys.argv) > 1 else "nika"
raw = subprocess.run(["git", "log", "-n", "50", "--pretty=format:%x1e%H%x1f%B"], capture_output=True, encoding="utf-8").stdout
out = []
newest = True
for rec in raw.split("\x1e"):
    rec = rec.strip()
    if not rec:
        continue
    head, _, body = rec.partition("\x1f")
    short = head.strip()[:7]
    texts, app = parse(body)
    if not short or not body.strip():
        continue
    text = "-"
    if (mode == "smartkey") == (app == "smartkey") and texts:
        text = row(texts, SEP) if newest else row(texts, SEP, 3)
        newest = False
    out.append("- " + short + " " + text)
sys.stdout.buffer.write(("\n".join(out) + "\n").encode("utf-8"))

# SmartKey 126 (Nika 860): the bot gets the map of the settings, keys, actions and voice commands of this very build. Here
# the notes are written in the mode "smartkey", so the map does not wait for the mode "nika". A trouble here must not stop
# the release.
try:
    subprocess.run([sys.executable, ".github/nika_map.py"], stdout=subprocess.DEVNULL, timeout=300)
except Exception as e:
    print("NIKA: карту налаштувань не складено: " + str(e), file=sys.stderr)
