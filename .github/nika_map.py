# Nika 860, for Nika SmartKey and Nika SmartKey Lite (SmartKey 126, Lite 43): what the bot has to know about the settings.
# Reads the screens of settings, the keys, the actions for keys and gestures and the voice commands from the code, and adds
# them to the top of nika-knowledge.txt, so the bot always knows the newest build. Every piece names the app, because the
# bot keeps only the pieces about the app that the person asks about.
# "python3 nika_map.py" writes the file, "python3 nika_map.py --show" prints only what is added.
# A piece for the bot begins with "Питання й відповіді:" and is not longer than 900 characters.
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"


def app_name():
    try:
        g = open("shared.gradle", encoding="utf-8").read()
    except OSError:
        g = ""
    return "Ніка SmartKey Lite" if "ua.nika.smartkey.lite" in g else "Ніка SmartKey"


APP = app_name()
# A piece is never longer than this: the bot cuts a longer one.
HARD = 900
# The map is at the top: the bot takes everything after the last "ВЕРСІЯ" as a part of that version.
START = "=== КАРТА НАЛАШТУВАНЬ, складена з коду ==="
END = "=== КІНЕЦЬ КАРТИ ==="
MOST = 860
S = {}
ARR = {}


def clean(t):
    t = re.sub(r"\\n", " ", t).replace("\\'", "'").replace('\\"', '"').replace("\\@", "@").replace("\\?", "?")
    return re.sub(r"\s+", " ", t).strip().strip('"')


def load():
    for lang in ("values", "values-uk"):
        for m in ("utils", "talkback", "braille"):
            for f in sorted(glob.glob(m + "/**/src/main/res/" + lang + "/*.xml", recursive=True)):
                try:
                    root = ET.parse(f).getroot()
                except ET.ParseError:
                    continue
                for e in root:
                    if e.tag == "string":
                        S[e.get("name")] = clean("".join(e.itertext()))
                    elif e.tag == "string-array":
                        ARR[e.get("name")] = ["".join(i.itertext()) for i in e]


def text(v):
    if not v:
        return ""
    if v.startswith("@"):
        return text(S.get(v.split("/")[-1], ""))
    return "" if v.startswith("?") else clean(v)


def options(v):
    r = [text(i.strip()) for i in ARR.get((v or "").split("/")[-1], [])]
    r = [i for i in r if i]
    if not r:
        return ""
    return ", ".join(r) if len(r) <= 8 else ", ".join(r[:5]) + " та інші"


SRC = {}
PATHS = {}


def sources():
    for f in glob.glob("talkback/src/main/java/**/*.*", recursive=True) + glob.glob("talkback/src/phone/java/**/*.*", recursive=True):
        if f.endswith((".java", ".kt")):
            s = open(f, encoding="utf-8", errors="replace").read()
            for m in re.finditer(r"^(?:\w+ )*(?:class|object) (\w+)", s, re.M):
                SRC[m.group(1)] = s


def of_code(name):
    """The rows of a screen that is made in the code: only their names."""
    s = SRC.get(name, "")
    i = re.search(r"class " + name + r"\b", s)
    if not i:
        return []
    body = s[i.start():]
    j = re.search(r"\n(?:\w+ )*class \w", body[10:])
    body = body[: j.start() + 10] if j else body
    out = []
    for m in re.finditer(r"(?:setTitle\(|\btitle = |row\(|item\(|switch\w*\(|button\()\s*(?:getString\(|getText\()?R\.string\.(\w+)", body):
        t = S.get(m.group(1), "")
        if t and "%" not in t and t not in out:
            out.append(t)
    return out


def main_map():
    pages = []  # path, rows
    seen = set()

    def page(xml, path):
        f = "talkback/src/main/res/xml/" + xml + ".xml"
        if xml in seen or not os.path.exists(f):
            return
        seen.add(xml)
        PATHS[xml] = path
        rows = []
        after = []

        def walk(e, cat):
            for c in e:
                title = text(c.get(A + "title"))
                kind = c.tag.split(".")[-1]
                if len(c):
                    here = cat
                    if title and title != path[-1]:
                        here = title
                    walk(c, here)
                    continue
                frag = (c.get(A + "fragment") or "").split(".")[-1]
                if c.get(A + "key") == "nika_never":
                    continue
                if title:
                    s = text(c.get(A + "summary"))
                    if "%" in s:
                        s = ""
                    o = options(c.get(A + "entries"))
                    d = c.get(A + "defaultValue") or ""
                    state = ""
                    if "Switch" in kind or "CheckBox" in kind:
                        state = {"true": "Спочатку ввімкнено.", "false": "Спочатку вимкнено."}.get(d, "")
                    rows.append((title, s, o, state, cat))
                if frag:
                    after.append((frag, title))

        walk(ET.parse(f).getroot(), "")
        pages.append((path, rows))
        for frag, title in after:
            xmls = [x for x in re.findall(r"R\.xml\.(\w+)", SRC.get(frag, "")) if x not in ("preferences", "nika_list_preferences")]
            if xmls:
                page(xmls[0], path + [title or frag])
                continue
            if frag in seen:
                continue
            seen.add(frag)
            names = of_code(frag)
            if names and title:
                pages.append((path + [title], [(n, "", "", "", "") for n in names]))

    page("preferences", ["Налаштування Ніки"])
    return pages


def short(t, n):
    if len(t) <= n:
        return t
    cut = t[:n]
    k = max(cut.rfind(". "), cut.rfind("; "))
    return cut[: k + 1] if k > 60 else cut.rsplit(" ", 1)[0] + "…"


def pieces(head, rows):
    out = []
    now = head
    for r in rows:
        r = r.rstrip()
        if len(now) + len(r) + 1 > MOST and now != head:
            out.append(now)
            now = head
        now += " " + r
    if now != head:
        out.append(now)
    return [p if len(p) <= HARD else short(p, HARD - 1) for p in out]


def the_map():
    out = []
    for path, rows in main_map():
        way = " → ".join("«" + p + "»" if i else p for i, p in enumerate(path))
        lines = []
        for title, s, o, state, cat in rows:
            t = "«" + title + "»"
            if cat:
                t += " (розділ «" + cat + "»)"
            more = short(s, 220)
            if o:
                more += (" " if more else "") + "Варіанти: " + o + "."
            if state:
                more = (more + ("" if more.endswith((".", "…", "!", "?")) else ".") + " " if more else "") + state
            lines.append(t + (": " + more if more else "") + ("" if more.endswith((".", "…", "!", "?")) else "."))
        out += pieces("Питання й відповіді: " + APP + ", де в налаштуваннях. Шлях: " + way + ". Тут є:", lines)
    return out


def actions():
    names = []
    for c, how in (
        ("GestureShortcutMapping", r"\bR\.string\.shortcut_value_\w+,\s*R\.string\.(\w+)"),
        ("NikaFocusActions", r"\bAction\([^\n]*?R\.string\.(\w+)"),
        ("NikaMacroActions", r"\bFixed\([^\n]*?R\.string\.(\w+)"),
        ("NikaPlus", r"\bAct\([^\n]*?R\.string\.(\w+)"),
    ):
        for m in re.finditer(how, SRC.get(c, "")):
            t = S.get(m.group(1), "")
            if t and "%" not in t and t not in names:
                names.append(t)
    keys = PATHS.get("button_phone_preferences")
    where = (" або " + " → ".join("«" + p + "»" if i else p for i, p in enumerate(keys)) + " → вибрати клавішу й натискання → вибрати дію") if keys else ""
    head = "Питання й відповіді: " + APP + ", які дії можна поставити на клавішу або жест. Шлях: Налаштування Ніки → «" + S.get("title_pref_category_gestures", S.get("title_pref_shortcuts", "Жести")) + "» → вибрати жест → вибрати дію" + where + ". Дії:"
    return pieces(head, ["«" + n + "»." for n in names])


def voice():
    rows = []
    s = SRC.get("NikaReadyCmds", "")
    for m in re.finditer(r'\b(?:act|edit|global)\("\w+", R\.string\.(\w+),(.*?)"((?:[^"\\]|\\.)+)"', s, re.S):
        if len(m.group(2)) > 160:
            continue
        name = S.get(m.group(1), "")
        # The first phrases are the Ukrainian ones. The value of an action may be a text too, and it has no Ukrainian letters.
        words = m.group(3)
        if not re.search("[а-яіїє]", words):
            n = re.search(r'"([^"]*[а-яіїє][^"]*)"', s[m.end(): m.end() + 600])
            words = n.group(1) if n else ""
        if name and words:
            rows.append("«" + name + "»: " + "; ".join(w.strip() for w in words.split(";")[:3]) + ".")
    return pieces("Питання й відповіді: " + APP + ", голосові команди. Поставте на клавішу або жест дію «Сказати голосову команду» і скажіть, наприклад:", rows)


def labels():
    """The names of the actions by their values, as the lists of the keys show them."""
    out = {}
    vals = {}
    for f in glob.glob("talkback/src/main/res/values/*.xml") + glob.glob("utils/src/main/res/values/*.xml"):
        try:
            root = ET.parse(f).getroot()
        except ET.ParseError:
            continue
        for e in root:
            if e.tag == "string" and (e.get("name") or "").startswith("shortcut_value_"):
                vals[e.get("name")] = "".join(e.itertext()).strip()
    for m in re.finditer(r"\bR\.string\.(shortcut_value_\w+),\s*R\.string\.(\w+)", SRC.get("GestureShortcutMapping", "")):
        if m.group(1) in vals and S.get(m.group(2)):
            out[vals[m.group(1)]] = S[m.group(2)]
    for c in SRC.values():
        for m in re.finditer(r'\b(?:Action|Fixed|Act)\(\s*"(\w+)"[^\n]*?R\.string\.(\w+)', c):
            if S.get(m.group(2)):
                out.setdefault(m.group(1), S[m.group(2)])
    return out


def keys():
    """What each key does at first, and where it is changed. The person may have changed it since."""
    f = "talkback/src/main/res/xml/button_phone_preferences.xml"
    if not os.path.exists(f):
        return []
    names = labels()
    try:
        import json

        given = json.load(open("talkback/src/main/assets/nika_sk_defaults.json", encoding="utf-8")).get("main", {})
    except (OSError, ValueError):
        given = {}
    rows = []
    for cat in ET.parse(f).getroot().iter():
        k = cat.get(A + "key") or ""
        if not k.startswith("nika_keys_cat_") or not len(cat):
            continue
        key = text(cat.get(A + "title"))
        does = []
        for c in cat:
            ck = c.get(A + "key") or ""
            v = (given.get(ck) or {}).get("v") if isinstance(given.get(ck), dict) else None
            v = v or c.get(A + "defaultValue")
            if not v or v in ("UNASSIGNED", "") or not names.get(v):
                continue
            does.append(text(c.get(A + "title")) + " — «" + names[v] + "»")
        if key and does:
            rows.append("Клавіша «" + key + "»: " + "; ".join(does) + ".")
    path = PATHS.get("button_phone_preferences")
    way = " → ".join("«" + p + "»" if i else p for i, p in enumerate(path)) if path else "Налаштування Ніки"
    head = "Питання й відповіді: " + APP + ", що роблять клавіші телефону спочатку. Людина могла їх змінити. Змінити: " + way + " → клавіша → натискання → дія. Спочатку:"
    return pieces(head, rows)


def sets():
    """SmartKey 127 and Lite 44: the sets of the keys: what they are, how they are switched and where they are set."""
    if not S.get("nika_ks_title"):
        return []
    path = PATHS.get("button_phone_preferences")
    way = " → ".join("«" + p + "»" if i else p for i, p in enumerate(path)) if path else "Налаштування Ніки"
    t = lambda n: text("@string/" + n)
    rows = [
        t("nika_ks_about"),
        "Спочатку функція вимкнена. Шлях: " + way + " → «" + t("nika_ks_title") + "». Там людина сама вибирає клавішу-перемикач, будь-яку, яку бачить Ніка. Перемикач займає лише утримання клавіші, її натискання лишається зі своєю дією; якщо на утриманні вже є дія або клавіша входить у «Дві клавіші разом», Ніка попереджає.",
        "Там же: «" + t("nika_ks_add") + "» (своя назва і клавіша, яка після перемикача вмикає набір), «" + t("nika_ks_add_ready") + "» («" + t("nika_ks_ex_reading") + "», «" + t("nika_ks_ex_volume") + "», «" + t("nika_ks_ex_speech") + "», «" + t("nika_ks_ex_arrows") + "»), клавіша звичайного набору (спочатку 0) і «" + t("nika_ks_back_title") + "»: ніколи, через 30 секунд або через 2 хвилини.",
        "У наборі на кожну клавішу ставлять дію на натискання, утримання, подвійне й потрійне. Порожня клавіша робить те саме, що у звичайному наборі. Під час перемикання Ніка каже «Набір: назва». Дії для клавіш і жестів: «" + t("nika_ks_act_which") + "», «" + t("nika_ks_act_next") + "», «" + t("nika_ks_act_normal") + "». Режим допомоги каже, що робить клавіша в поточному наборі. Набори входять у резервну копію.",
    ]
    head = "Питання й відповіді: " + APP + ", набори клавіш: як перемкнути всі клавіші на інші дії."
    return pieces(head, rows)


def build():
    load()
    sources()
    m = the_map()
    return m + keys() + sets() + actions() + voice()


if __name__ == "__main__":
    got = build()
    if "--show" in sys.argv:
        print("\n\n".join(got))
        sys.exit(0)
    p = "nika-knowledge.txt"
    s = open(p, encoding="utf-8").read().split(END)[-1].strip()
    if len(got) < 30:
        # Something in the code has changed so much that the map is not whole: the old one is better.
        print("NIKA: карта налаштувань замала: " + str(len(got)), file=sys.stderr)
        sys.exit(1)
    open(p, "w", encoding="utf-8").write(START + "\n\n" + "\n\n".join(got) + "\n\n" + END + "\n\n" + s + "\n")
    print("NIKA: карта налаштувань " + APP + ", частин " + str(len(got)), file=sys.stderr)
