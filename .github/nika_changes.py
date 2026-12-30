# Nika: writes the change of the newest version for the screen "What is new".
# How a commit message is written: see nika_texts.py.
import subprocess
import sys

from nika_texts import parse, row

mode = sys.argv[1] if len(sys.argv) > 1 else "nika"
raw = subprocess.run(["git", "log", "-n", "150", "--pretty=format:%x1e%B"], capture_output=True, encoding="utf-8").stdout
out = []
for rec in raw.split("\x1e"):
    texts, app = parse(rec)
    if not texts or (mode == "smartkey") != (app == "smartkey"):
        continue
    # Only the newest change is shown: the older ones are not kept.
    out.append(row(texts, "\t"))
    break
with open("talkback/src/main/assets/nika_changes.txt", "w", encoding="utf-8") as f:
    f.write("\n".join(out) + "\n")
