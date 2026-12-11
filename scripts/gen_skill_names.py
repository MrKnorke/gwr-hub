"""Erzeugt Assets/Plugins/Android/SkillNames.java aus GWCA's Constants/Skills.h (enum SkillID).

Aufruf: python scripts/gen_skill_names.py <Pfad zu Skills.h>
Die Namen kommen als Bezeichner (Unterstriche, ohne Apostrophe); der Hub sucht beim Laden
der Icons im Guild Wars Wiki den echten Titel.
"""
import re
import sys

src = open(sys.argv[1], encoding="utf-8", errors="replace").read()
body = src.split("enum class SkillID", 1)[1].split("};", 1)[0]
body = body.split("{", 1)[1]
body = re.sub(r"//[^\n]*", "", body)
body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)

names = {}
next_id = 0
for item in body.split(","):
    item = item.strip()
    if not item:
        continue
    m = re.fullmatch(r"(\w+)\s*(?:=\s*(0x[0-9A-Fa-f]+|\d+))?", item)
    if not m:
        continue
    if m.group(2):
        next_id = int(m.group(2), 0)
    names[next_id] = m.group(1)
    next_id += 1

max_id = max(names)
lines = []
for i in range(max_id + 1):
    n = names.get(i, "")
    if n.startswith("UNUSED") or n == "No_Skill":
        n = ""
    lines.append(n.replace("_", " "))

# Java-Konstanten dürfen höchstens 65535 Bytes (UTF-8) haben: in Stücke teilen
chunks, cur, size = [], [], 0
for l in lines:
    if size + len(l) + 1 > 20000:
        chunks.append("\n".join(cur))
        cur, size = [], 0
    cur.append(l)
    size += len(l) + 1
chunks.append("\n".join(cur))

out = ["package com.gwrhub.overlay;", "",
       "/** Erzeugt von scripts/gen_skill_names.py aus GWCA (Skills.h). Nicht von Hand ändern. */",
       "final class SkillNamesData {", "    private SkillNamesData() {}", "",
       "    static final int COUNT = %d;" % (max_id + 1), "",
       "    /** Skill-Namen, eine Zeile je ID (leer = unbenutzt); in Stücken wegen der Konstanten-Grenze. */",
       "    static final String[] CHUNKS = {"]
for c in chunks:
    out.append('            "%s",' % c.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n"))
out.append("    };")
out.append("}")
open("Assets/Plugins/Android/SkillNamesData.java", "w", encoding="utf-8", newline="\n").write("\n".join(out) + "\n")
print("skills:", len(names), "max id:", max_id, "chunks:", len(chunks))
