package com.gwrhub.overlay;

/**
 * Skill-Template-Code von Guild Wars (der Inhalt der .txt-Dateien in Templates\Skills) ohne
 * das Spiel lesen: Berufe, Attribute und die 8 Skills. Dazu die Namen von Berufen, Attributen
 * und Skills. Ohne Android-Abhängigkeiten, damit testbar.
 *
 * <p>Der Code ist Base64 mit 6 Bit pro Zeichen, niedrigstes Bit zuerst.
 */
final class SkillTemplate {

    /** Beruf: 0 keiner, 1 Warrior … 10 Dervish. */
    final int primary;
    final int secondary;
    /** Attribut-IDs und Ränge (gleich lang). */
    final int[] attributeIds;
    final int[] attributeRanks;
    /** Skill-IDs der 8 Slots, 0 = leer. */
    final int[] skills;

    private SkillTemplate(int primary, int secondary, int[] ids, int[] ranks, int[] skills) {
        this.primary = primary;
        this.secondary = secondary;
        this.attributeIds = ids;
        this.attributeRanks = ranks;
        this.skills = skills;
    }

    // ------------------------------------------------------------------ Dekodieren

    /** Der Code aus dem Inhalt einer Build-Datei, oder null, wenn er kein Skill-Template ist. */
    static SkillTemplate parse(String code) {
        String c = extractCode(code);
        if (c.isEmpty()) return null;
        BitReader r = new BitReader(c);
        if (r.read(4) != 14 || r.read(4) != 0) return null;
        int profBits = r.read(2) * 2 + 4;
        int primary = r.read(profBits);
        int secondary = r.read(profBits);
        if (!r.ok || primary > 10 || secondary > 10) return null;

        int attrCount = r.read(4);
        int attrBits = r.read(4) + 4;
        if (!r.ok) return null;
        int[] ids = new int[attrCount];
        int[] ranks = new int[attrCount];
        for (int i = 0; i < attrCount; i++) {
            ids[i] = r.read(attrBits);
            ranks[i] = r.read(4);
        }
        int skillBits = r.read(4) + 8;
        int[] skills = new int[8];
        for (int i = 0; i < 8; i++) skills[i] = r.read(skillBits);
        if (!r.ok) return null;
        return new SkillTemplate(primary, secondary, ids, ranks, skills);
    }

    /**
     * Holt den Code aus dem Dateiinhalt: Leerraum außen weg; steht der Code in der Form
     * {@code [Name;Code]}, ist es der Teil nach dem letzten Semikolon.
     */
    static String extractCode(String text) {
        if (text == null) return "";
        String t = text.trim();
        if (t.startsWith("[") && t.endsWith("]")) {
            t = t.substring(1, t.length() - 1);
            int semi = t.lastIndexOf(';');
            if (semi >= 0) t = t.substring(semi + 1);
        }
        int space = indexOfWhitespace(t);
        if (space >= 0) t = t.substring(0, space);
        return t.trim();
    }

    private static int indexOfWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }

    private static final class BitReader {
        private final String text;
        private int pos;
        boolean ok = true;

        BitReader(String text) {
            this.text = text;
        }

        int read(int count) {
            int value = 0;
            for (int i = 0; i < count; i++, pos++) {
                int index = pos / 6;
                int c = index < text.length() ? base64Value(text.charAt(index)) : -1;
                if (c < 0) {
                    ok = false;
                    return 0;
                }
                value |= ((c >> (pos % 6)) & 1) << i;
            }
            return value;
        }
    }

    private static int base64Value(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }

    // ------------------------------------------------------------------ Namen

    private static final String[] PROFESSIONS = {
            "None", "Warrior", "Ranger", "Monk", "Necromancer", "Mesmer",
            "Elementalist", "Assassin", "Ritualist", "Paragon", "Dervish"
    };
    private static final String[] PROFESSION_SHORT = {
            "", "W", "R", "Mo", "N", "Me", "E", "A", "Rt", "P", "D"
    };
    /** Farben der Berufe (wie im Spiel: Krieger gelb, Ranger grün, …). */
    private static final int[] PROFESSION_COLORS = {
            0xFF6B6F78, 0xFFD6A12B, 0xFF6BA84F, 0xFF4F9FD6, 0xFF3FA37A, 0xFFB05CC9,
            0xFFD65A4B, 0xFFB8B8C4, 0xFF4FC1C9, 0xFFE0A63A, 0xFFB57A4A
    };

    static String professionName(int id) {
        return id >= 0 && id < PROFESSIONS.length ? PROFESSIONS[id] : "?";
    }

    /** Kurzform wie im Spiel: W, R, Mo, N, Me, E, A, Rt, P, D (leer ohne Beruf). */
    static String professionShort(int id) {
        return id >= 0 && id < PROFESSION_SHORT.length ? PROFESSION_SHORT[id] : "?";
    }

    static int professionColor(int id) {
        return id >= 0 && id < PROFESSION_COLORS.length ? PROFESSION_COLORS[id] : PROFESSION_COLORS[0];
    }

    /** "Mo/N" oder nur "W" ohne Zweitberuf. */
    static String professionPair(int primary, int secondary) {
        String p = professionShort(primary);
        return secondary > 0 ? p + "/" + professionShort(secondary) : p;
    }

    private static final String[] ATTRIBUTES = new String[45];

    static {
        String[] names = {
                "Fast Casting", "Illusion Magic", "Domination Magic", "Inspiration Magic",
                "Blood Magic", "Death Magic", "Soul Reaping", "Curses",
                "Air Magic", "Earth Magic", "Fire Magic", "Water Magic", "Energy Storage",
                "Healing Prayers", "Smiting Prayers", "Protection Prayers", "Divine Favor",
                "Strength", "Axe Mastery", "Hammer Mastery", "Swordsmanship", "Tactics",
                "Beast Mastery", "Expertise", "Wilderness Survival", "Marksmanship"
        };
        System.arraycopy(names, 0, ATTRIBUTES, 0, names.length);
        String[] more = {
                "Dagger Mastery", "Deadly Arts", "Shadow Arts",
                "Communing", "Restoration Magic", "Channeling Magic",
                "Critical Strikes", "Spawning Power",
                "Spear Mastery", "Command", "Motivation", "Leadership",
                "Scythe Mastery", "Wind Prayers", "Earth Prayers", "Mysticism"
        };
        System.arraycopy(more, 0, ATTRIBUTES, 29, more.length);
    }

    /** Name des Attributs, oder "Attribute N" bei unbekannter ID. */
    static String attributeName(int id) {
        if (id >= 0 && id < ATTRIBUTES.length && ATTRIBUTES[id] != null) return ATTRIBUTES[id];
        return "Attribute " + id;
    }

    private static String[] skillNames;

    /** Name eines Skills (aus GWCA); leer bei Slot ohne Skill, "Skill N" bei unbekannter ID. */
    static synchronized String skillName(int id) {
        if (id <= 0) return "";
        if (skillNames == null) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < SkillNamesData.CHUNKS.length; i++) {
                if (i > 0) all.append('\n');
                all.append(SkillNamesData.CHUNKS[i]);
            }
            skillNames = all.toString().split("\n", -1);
        }
        if (id < skillNames.length && !skillNames[id].isEmpty()) return skillNames[id];
        return "Skill " + id;
    }
}
