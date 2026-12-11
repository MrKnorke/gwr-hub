package com.gwrhub.overlay;

import java.util.ArrayList;
import java.util.List;

/**
 * Unit-Tests für {@link SkillTemplate}: Template-Code lesen, Berufs-/Attribut-/Skill-Namen.
 * Wie die übrigen Tests bewusst ohne JUnit/Gradle: Start über Tests/run-builds-tests.ps1.
 */
public final class SkillTemplateTests {

    private interface Case {
        void run() throws Exception;
    }

    private static final List<String> names = new ArrayList<>();
    private static final List<Case> cases = new ArrayList<>();

    private static void test(String name, Case c) {
        names.add(name);
        cases.add(c);
    }

    /** Paragon/Warrior-Template aus der Template-Verwaltung des Spiels. */
    private static final String PARAGON = "OQGkUhlpZhyEPB8WM48WNGQYP2ZN";

    private static final String ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    /** Gegenstück zum Lesen: schreibt Bits niedrigstes zuerst als Base64. */
    private static final class BitWriter {
        private final StringBuilder bits = new StringBuilder();

        void write(int value, int count) {
            for (int i = 0; i < count; i++) bits.append((value >> i) & 1);
        }

        String code() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bits.length(); i += 6) {
                int v = 0;
                for (int k = 0; k < 6 && i + k < bits.length(); k++) {
                    if (bits.charAt(i + k) == '1') v |= 1 << k;
                }
                sb.append(ALPHABET.charAt(v));
            }
            return sb.toString();
        }
    }

    public static void main(String[] args) {
        test("reads professions of the game's own paragon template", () -> {
            SkillTemplate t = SkillTemplate.parse(PARAGON);
            ok(t != null);
            eq(9, t.primary);
            eq(1, t.secondary);
            eq(8, t.skills.length);
        });

        test("round trip: professions, attributes and skills", () -> {
            BitWriter w = new BitWriter();
            w.write(14, 4);
            w.write(0, 4);
            w.write(0, 2);          // 4 Bit je Beruf
            w.write(3, 4);          // Monk
            w.write(4, 4);          // Necromancer
            w.write(2, 4);          // 2 Attribute
            w.write(1, 4);          // 5 Bit je Attribut-ID
            w.write(13, 5);         // Healing Prayers
            w.write(12, 4);
            w.write(16, 5);         // Divine Favor
            w.write(9, 4);
            w.write(1, 4);          // 9 Bit je Skill
            int[] skills = {1, 0, 300, 5, 256, 511, 7, 8};
            for (int s : skills) w.write(s, 9);
            SkillTemplate t = SkillTemplate.parse(w.code());
            ok(t != null);
            eq(3, t.primary);
            eq(4, t.secondary);
            eq(2, t.attributeIds.length);
            eq(13, t.attributeIds[0]);
            eq(12, t.attributeRanks[0]);
            eq(16, t.attributeIds[1]);
            eq(9, t.attributeRanks[1]);
            for (int i = 0; i < 8; i++) eq(skills[i], t.skills[i]);
        });

        test("rejects text that is no template", () -> {
            ok(SkillTemplate.parse("") == null);
            ok(SkillTemplate.parse(null) == null);
            ok(SkillTemplate.parse("hello world") == null);
            ok(SkillTemplate.parse("OQ") == null);
        });

        test("extractCode trims and understands [Name;Code]", () -> {
            eq(PARAGON, SkillTemplate.extractCode("  " + PARAGON + "\r\n"));
            eq(PARAGON, SkillTemplate.extractCode("[My Build;" + PARAGON + "]"));
            eq(PARAGON, SkillTemplate.extractCode(PARAGON + " trailing words"));
            eq(PARAGON, SkillTemplate.parse("[x;" + PARAGON + "]") != null ? PARAGON : "");
        });

        test("profession names, short forms and pair", () -> {
            eq("Dervish", SkillTemplate.professionName(10));
            eq("Rt", SkillTemplate.professionShort(8));
            eq("Mo/N", SkillTemplate.professionPair(3, 4));
            eq("W", SkillTemplate.professionPair(1, 0));
            eq("?", SkillTemplate.professionName(99));
        });

        test("attribute names incl. the gap between Marksmanship and Dagger Mastery", () -> {
            eq("Fast Casting", SkillTemplate.attributeName(0));
            eq("Marksmanship", SkillTemplate.attributeName(25));
            eq("Attribute 27", SkillTemplate.attributeName(27));
            eq("Dagger Mastery", SkillTemplate.attributeName(29));
            eq("Mysticism", SkillTemplate.attributeName(44));
        });

        test("skill names from GWCA", () -> {
            eq("Healing Signet", SkillTemplate.skillName(1));
            eq("", SkillTemplate.skillName(0));
            eq("Skill 99999", SkillTemplate.skillName(99999));
            ok(SkillTemplate.skillName(1000).length() > 0);
        });

        int failed = 0;
        for (int i = 0; i < cases.size(); i++) {
            try {
                cases.get(i).run();
                System.out.println("PASS  " + names.get(i));
            } catch (Throwable t) {
                failed++;
                System.out.println("FAIL  " + names.get(i) + ": " + t.getMessage());
            }
        }
        System.out.println();
        System.out.println((cases.size() - failed) + "/" + cases.size() + " tests passed");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void ok(boolean cond) {
        if (!cond) throw new AssertionError("condition is false");
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
