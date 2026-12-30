# Nika: takes the texts of a version out of a commit message, for nika_changes.py and nika_notes.py.
#
# The first line is the Ukrainian text, then one line for each language: "ru: ...", "en: ...", "de: ..." and so on,
# and an optional "app: smartkey". A text written on several lines is joined into one.
import re

# The first three places never change: the versions that are already installed read only them.
# The same order is in NikaChangeLine.kt.
LANGS = ["uk", "ru", "en", "be", "pl", "de", "tr", "ka", "lt", "lv", "et", "ro", "hy", "az", "kk"]
SEP = "\u00a7\u00a7"
MARK = re.compile(r"^(" + "|".join(LANGS + ["app"]) + r")\s*:\s*(.*)$", re.IGNORECASE)
TRAILER = re.compile(r"^(co-authored-by|signed-off-by|reviewed-by|change-id)\s*:", re.IGNORECASE)


def parse(message):
    """The texts by the language and the name of the app."""
    parts = {}
    now = ""  # the first text has no mark
    for line in message.strip().splitlines():
        line = line.strip()
        if not line or TRAILER.match(line):
            continue
        m = MARK.match(line)
        if m:
            now = m.group(1).lower()
            line = m.group(2).strip()
        if line:
            parts.setdefault(now, []).append(line)
    texts = {k: re.sub(r"\s+", " ", " ".join(v)).replace(SEP, " ") for k, v in parts.items()}
    app = texts.pop("app", "").lower()
    first = texts.pop("", "")
    if first:
        if re.search("[\u0456\u0457\u0454\u0491\u0406\u0407\u0404\u0490]", first) or (texts.get("ru") and re.search("[\u0400-\u04FF]", first)):
            texts.setdefault("uk", first)
        elif re.search("[\u0400-\u04FF]", first):
            texts.setdefault("ru", first)
        else:
            texts.setdefault("en", first)
    return texts, app


def row(texts, separator, count=len(LANGS)):
    """The texts in the order of LANGS. The first three places are always there."""
    fields = [texts.get(l, "") for l in LANGS[:count]]
    while len(fields) > 3 and not fields[-1]:
        fields.pop()
    return separator.join(fields)
