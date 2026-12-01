package com.gwrhub.overlay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Unit-Tests für {@link HealbotPresets}: Namen, Anlegen/Ersetzen/Löschen und das Begrenzen
 * gespeicherter Werte. Start über Tests/run-healbot-tests.ps1.
 */
public final class HealbotPresetsTests {

    private interface Case {
        void run() throws Exception;
    }

    private static final List<String> names = new ArrayList<>();
    private static final List<Case> cases = new ArrayList<>();

    private static void test(String name, Case c) {
        names.add(name);
        cases.add(c);
    }

    private static HealbotPresets.Preset preset(String name) {
        HealbotPresets.Preset p = new HealbotPresets.Preset();
        p.name = name;
        return p.sanitize();
    }

    public static void main(String[] args) {
        test("names are trimmed, spaces collapsed and length limited", () -> {
            eq("Monk healer", HealbotPresets.normalizeName("  Monk   healer \t"));
            eq("", HealbotPresets.normalizeName(null));
            eq(HealbotPresets.MAX_NAME_LENGTH, HealbotPresets.normalizeName(
                    "abcdefghij abcdefghij abcdefghij abcdefghij").length());
            // Schnitt direkt hinter einem Leerzeichen: kein Leerzeichen am Ende
            eq("abcdefghij abcdefghij abcdefghi", HealbotPresets.normalizeName(
                    "abcdefghij abcdefghij abcdefghi xyz"));
        });

        test("empty names are rejected", () -> {
            eq(true, HealbotPresets.validateName("") != null);
            eq(true, HealbotPresets.validateName(HealbotPresets.normalizeName("   ")) != null);
            eq(null, HealbotPresets.validateName("Prot"));
        });

        test("put adds presets sorted by name, ignoring case", () -> {
            List<HealbotPresets.Preset> list = new ArrayList<>();
            eq(HealbotPresets.PUT_ADDED, HealbotPresets.put(list, preset("zeta")));
            eq(HealbotPresets.PUT_ADDED, HealbotPresets.put(list, preset("Alpha")));
            eq(HealbotPresets.PUT_ADDED, HealbotPresets.put(list, preset("beta")));
            eq(Arrays.asList("Alpha", "beta", "zeta"), namesOf(list));
        });

        test("put replaces a preset with the same name regardless of case", () -> {
            List<HealbotPresets.Preset> list = new ArrayList<>();
            HealbotPresets.put(list, preset("Monk"));
            HealbotPresets.Preset p = preset("MONK");
            p.rows = 8;
            eq(HealbotPresets.PUT_REPLACED, HealbotPresets.put(list, p));
            eq(1, list.size());
            eq("MONK", list.get(0).name);
            eq(8, list.get(0).rows);
        });

        test("put refuses new presets when full but still replaces", () -> {
            List<HealbotPresets.Preset> list = new ArrayList<>();
            for (int i = 0; i < HealbotPresets.MAX_PRESETS; i++) {
                eq(HealbotPresets.PUT_ADDED, HealbotPresets.put(list, preset("p" + i)));
            }
            eq(HealbotPresets.PUT_FULL, HealbotPresets.put(list, preset("one more")));
            eq(HealbotPresets.MAX_PRESETS, list.size());
            eq(HealbotPresets.PUT_REPLACED, HealbotPresets.put(list, preset("P3")));
        });

        test("remove and indexOf find names ignoring case and extra spaces", () -> {
            List<HealbotPresets.Preset> list = new ArrayList<>();
            HealbotPresets.put(list, preset("Monk healer"));
            eq(0, HealbotPresets.indexOf(list, "  monk   HEALER "));
            eq(-1, HealbotPresets.indexOf(list, "monk"));
            eq(false, HealbotPresets.remove(list, "other"));
            eq(true, HealbotPresets.remove(list, "MONK HEALER"));
            eq(0, list.size());
        });

        test("sanitize clamps numbers and fits keys and colors to rows/columns", () -> {
            HealbotPresets.Preset p = new HealbotPresets.Preset();
            p.name = " x ";
            p.rows = 99;
            p.cols = 2;
            p.delayMs = 5;
            p.keys.addAll(Arrays.asList(" F2 ", null, "3", "4"));
            p.rowKeys.add("F1");
            p.colors.addAll(Arrays.asList(1, 42, 3));
            p.sanitize();
            eq("x", p.name);
            eq(HealbotGridLayout.MAX_ROWS, p.rows);
            eq(HealbotGridLayout.MIN_DELAY_MS, p.delayMs);
            eq(Arrays.asList("F2", ""), p.keys);
            eq(HealbotGridLayout.MAX_ROWS, p.rowKeys.size());
            eq("F1", p.rowKeys.get(0));
            eq("", p.rowKeys.get(1));
            eq(Arrays.asList(1, HealbotGridLayout.COLOR_NONE), p.colors);
        });

        test("sanitize fills missing column keys with defaults", () -> {
            HealbotPresets.Preset p = new HealbotPresets.Preset();
            p.cols = 3;
            p.keys.add("q");
            p.sanitize();
            eq(Arrays.asList("q", "2", "3"), p.keys);
            eq(3, p.colors.size());
        });

        test("sanitize drops incomplete rectangles and copies valid ones", () -> {
            HealbotPresets.Preset p = new HealbotPresets.Preset();
            int[] land = {10, 20, 300, 200};
            p.rectLand = land;
            p.rectPort = new int[]{1, 2, 0, 5};
            p.sanitize();
            eq(null, p.rectPort);
            eq(true, Arrays.equals(land, p.rectLand));
            land[0] = 99;
            eq(10, p.rectLand[0]);
            p.rectLand = new int[]{1, 2, 3};
            p.sanitize();
            eq(null, p.rectLand);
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

    private static List<String> namesOf(List<HealbotPresets.Preset> list) {
        List<String> out = new ArrayList<>();
        for (HealbotPresets.Preset p : list) out.add(p.name);
        return out;
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }
}
