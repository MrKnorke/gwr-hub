package com.gwrhub.overlay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Unit-Tests für {@link HealbotGridLayout}: Zelle unter dem Finger, Reihenmitte und
 * Einpassen des Rasters beim Verschieben/Skalieren.
 * Wie die übrigen Tests bewusst ohne JUnit/Gradle: Start über Tests/run-healbot-tests.ps1.
 */
public final class HealbotGridLayoutTests {

    private interface Case {
        void run() throws Exception;
    }

    private static final List<String> names = new ArrayList<>();
    private static final List<Case> cases = new ArrayList<>();

    private static void test(String name, Case c) {
        names.add(name);
        cases.add(c);
    }

    public static void main(String[] args) {
        test("rowAt splits the height evenly", () -> {
            eq(0, HealbotGridLayout.rowAt(0, 400, 4));
            eq(0, HealbotGridLayout.rowAt(99.9f, 400, 4));
            eq(1, HealbotGridLayout.rowAt(100, 400, 4));
            eq(3, HealbotGridLayout.rowAt(399.9f, 400, 4));
        });

        test("shouldShow follows the keys feature switches", () -> {
            // enabled, visible, keysEnabled, keysInPortrait, landscape
            eq(true, HealbotGridLayout.shouldShow(true, true, true, false, true));
            eq(true, HealbotGridLayout.shouldShow(true, true, true, true, false));
            eq(false, HealbotGridLayout.shouldShow(true, true, false, true, true));  // keys off
            eq(false, HealbotGridLayout.shouldShow(true, true, true, false, false)); // portrait
            eq(false, HealbotGridLayout.shouldShow(false, true, true, true, true));  // grid off
            eq(false, HealbotGridLayout.shouldShow(true, false, true, true, true));  // hub open
        });

        test("rowAt/colAt return -1 outside the grid", () -> {
            eq(-1, HealbotGridLayout.rowAt(-1, 400, 4));
            eq(-1, HealbotGridLayout.rowAt(400, 400, 4));
            eq(-1, HealbotGridLayout.colAt(5, 0, 4));
            eq(-1, HealbotGridLayout.colAt(5, 100, 0));
        });

        test("colAt works with sizes that don't divide evenly", () -> {
            eq(0, HealbotGridLayout.colAt(32, 100, 3));
            eq(1, HealbotGridLayout.colAt(34, 100, 3));
            eq(2, HealbotGridLayout.colAt(99, 100, 3));
        });

        test("rowCenterY is the vertical middle of the row", () -> {
            eq(50f, HealbotGridLayout.rowCenterY(0, 400, 4));
            eq(350f, HealbotGridLayout.rowCenterY(3, 400, 4));
            eq(20f, HealbotGridLayout.rowCenterY(0, 40, 1));
        });

        test("rowCenterY clamps the row into range", () -> {
            eq(350f, HealbotGridLayout.rowCenterY(9, 400, 4));
            eq(50f, HealbotGridLayout.rowCenterY(-2, 400, 4));
        });

        test("minSize takes the larger of per-cell minimum and total minimum", () -> {
            eq(72, HealbotGridLayout.minSize(2, 16, 72));
            eq(128, HealbotGridLayout.minSize(8, 16, 72));
            eq(72, HealbotGridLayout.minSize(0, 16, 72));
        });

        test("fitRect keeps a rect that already fits", () ->
                arr(new int[]{10, 20, 300, 200}, HealbotGridLayout.fitRect(10, 20, 300, 200, 50, 50, 1000, 500)));

        test("fitRect moves a rect back onto the screen", () -> {
            arr(new int[]{700, 300, 300, 200}, HealbotGridLayout.fitRect(900, 450, 300, 200, 50, 50, 1000, 500));
            arr(new int[]{0, 0, 300, 200}, HealbotGridLayout.fitRect(-40, -10, 300, 200, 50, 50, 1000, 500));
        });

        test("fitRect enforces minimum and maximum size", () -> {
            arr(new int[]{0, 0, 50, 60}, HealbotGridLayout.fitRect(0, 0, 10, 10, 50, 60, 1000, 500));
            arr(new int[]{0, 0, 1000, 500}, HealbotGridLayout.fitRect(30, 30, 2000, 900, 50, 60, 1000, 500));
        });

        test("resizeRect keeps the top-left corner and stops at the screen edge", () -> {
            arr(new int[]{600, 100, 400, 250}, HealbotGridLayout.resizeRect(600, 100, 900, 250, 50, 50, 1000, 500));
            arr(new int[]{600, 100, 300, 400}, HealbotGridLayout.resizeRect(600, 100, 300, 800, 50, 50, 1000, 500));
        });

        test("resizeRect never shrinks below the minimum", () ->
                arr(new int[]{100, 100, 80, 60}, HealbotGridLayout.resizeRect(100, 100, -500, 5, 80, 60, 1000, 500)));

        test("resizeRect shifts the grid only if the minimum no longer fits", () ->
                arr(new int[]{920, 100, 80, 60}, HealbotGridLayout.resizeRect(990, 100, 10, 60, 80, 60, 1000, 500)));

        test("toggleAnchor sits left-aligned directly above the grid", () ->
                arr(new int[]{100, 164}, HealbotGridLayout.toggleAnchor(100, 200, 300, 150, 36, 1000, 500)));

        test("toggleAnchor goes below the grid when there is no room above", () ->
                arr(new int[]{100, 160}, HealbotGridLayout.toggleAnchor(100, 10, 300, 150, 36, 1000, 500)));

        test("toggleAnchor falls back to the grid's top-left corner", () ->
                arr(new int[]{0, 0}, HealbotGridLayout.toggleAnchor(0, 0, 300, 480, 36, 1000, 500)));

        test("toggleAnchor stays on screen horizontally", () -> {
            arr(new int[]{964, 164}, HealbotGridLayout.toggleAnchor(990, 200, 10, 50, 36, 1000, 500));
            arr(new int[]{0, 164}, HealbotGridLayout.toggleAnchor(-20, 200, 300, 50, 36, 1000, 500));
        });

        test("defaults are inside their ranges", () -> {
            eq(true, inRange(HealbotGridLayout.DEFAULT_ROWS, HealbotGridLayout.MIN_ROWS, HealbotGridLayout.MAX_ROWS));
            eq(true, inRange(HealbotGridLayout.DEFAULT_COLS, HealbotGridLayout.MIN_COLS, HealbotGridLayout.MAX_COLS));
            eq(true, inRange(HealbotGridLayout.DEFAULT_DELAY_MS, HealbotGridLayout.MIN_DELAY_MS,
                    HealbotGridLayout.MAX_DELAY_MS));
            eq(20, HealbotGridLayout.MIN_DELAY_MS);
            eq(300, HealbotGridLayout.MAX_DELAY_MS);
            eq(100, HealbotGridLayout.DEFAULT_DELAY_MS);
        });

        test("default column keys are 1..8", () -> {
            eq("1", HealbotGridLayout.defaultKey(0));
            eq("8", HealbotGridLayout.defaultKey(7));
        });

        test("row select keys start empty", () -> {
            eq("", HealbotGridLayout.defaultSelectKey(0));
            eq("", HealbotGridLayout.defaultSelectKey(7));
        });

        test("column colors: none, red, yellow, blue, green, white", () -> {
            eq(6, HealbotGridLayout.columnColorCount());
            eq("None", HealbotGridLayout.columnColorName(0));
            eq("Red", HealbotGridLayout.columnColorName(1));
            eq("White", HealbotGridLayout.columnColorName(5));
            eq(0, HealbotGridLayout.columnTint(HealbotGridLayout.COLOR_NONE));
        });

        test("column tints keep the swatch color but are very transparent", () -> {
            for (int i = 1; i < HealbotGridLayout.columnColorCount(); i++) {
                int tint = HealbotGridLayout.columnTint(i);
                int alpha = tint >>> 24;
                eq(true, alpha > 0 && alpha <= 0x40);
                eq(HealbotGridLayout.columnSwatch(i) & 0xFFFFFF, tint & 0xFFFFFF);
                eq(0xFF, HealbotGridLayout.columnSwatch(i) >>> 24);
            }
        });

        test("unknown stored colors fall back to none", () -> {
            eq(0, HealbotGridLayout.normalizeColor(-1));
            eq(0, HealbotGridLayout.normalizeColor(99));
            eq(3, HealbotGridLayout.normalizeColor(3));
            eq(0, HealbotGridLayout.columnTint(42));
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

    private static boolean inRange(int v, int min, int max) {
        return v >= min && v <= max;
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void arr(int[] expected, int[] actual) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError("expected " + Arrays.toString(expected) + " but was "
                    + Arrays.toString(actual));
        }
    }
}
