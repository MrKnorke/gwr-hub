package com.gwrhub.overlay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Unit-Tests für {@link SplitButtonLayout}: Hälfte unter dem Finger und Einpassen des runden
 * Kompass-Buttons bzw. des Rechtecks beim Verschieben/Skalieren.
 * Wie die übrigen Tests bewusst ohne JUnit/Gradle: Start über Tests/run-split-tests.ps1.
 */
public final class SplitButtonLayoutTests {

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
        test("halfAt splits the button in a first and a second half", () -> {
            eq(SplitButtonLayout.HALF_FIRST, SplitButtonLayout.halfAt(0, 200));
            eq(SplitButtonLayout.HALF_FIRST, SplitButtonLayout.halfAt(99.9f, 200));
            eq(SplitButtonLayout.HALF_SECOND, SplitButtonLayout.halfAt(100, 200));
            eq(SplitButtonLayout.HALF_SECOND, SplitButtonLayout.halfAt(199.9f, 200));
        });

        test("halfAt returns -1 outside the button", () -> {
            eq(-1, SplitButtonLayout.halfAt(-1, 200));
            eq(-1, SplitButtonLayout.halfAt(200, 200));
            eq(-1, SplitButtonLayout.halfAt(10, 0));
        });

        test("shouldShow follows its own switch and the keys feature", () -> {
            // enabled, visible, keysEnabled, keysInPortrait, landscape
            eq(true, SplitButtonLayout.shouldShow(true, true, true, false, true));
            eq(true, SplitButtonLayout.shouldShow(true, true, true, true, false));
            eq(false, SplitButtonLayout.shouldShow(false, true, true, true, true));  // hidden
            eq(false, SplitButtonLayout.shouldShow(true, false, true, true, true));  // hub open
            eq(false, SplitButtonLayout.shouldShow(true, true, false, true, true));  // keys off
            eq(false, SplitButtonLayout.shouldShow(true, true, true, false, false)); // portrait
        });

        test("fitSquare keeps the round button on screen", () -> {
            arr(new int[]{0, 0, 100}, SplitButtonLayout.fitSquare(-20, -5, 100, 50, 1000, 500));
            arr(new int[]{900, 400, 100}, SplitButtonLayout.fitSquare(950, 480, 100, 50, 1000, 500));
        });

        test("fitSquare limits the size to the shorter screen side and the minimum", () -> {
            arr(new int[]{0, 0, 500}, SplitButtonLayout.fitSquare(0, 0, 900, 50, 1000, 500));
            arr(new int[]{10, 10, 50}, SplitButtonLayout.fitSquare(10, 10, 20, 50, 1000, 500));
        });

        test("resizeSquare grows from the top-left corner up to the screen edge", () -> {
            arr(new int[]{100, 100, 250}, SplitButtonLayout.resizeSquare(100, 100, 250, 50, 1000, 500));
            arr(new int[]{100, 100, 400}, SplitButtonLayout.resizeSquare(100, 100, 900, 50, 1000, 500));
            arr(new int[]{100, 100, 50}, SplitButtonLayout.resizeSquare(100, 100, 10, 50, 1000, 500));
        });

        test("resizeSquare slides the button back when the minimum doesn't fit", () ->
                arr(new int[]{950, 450, 50}, SplitButtonLayout.resizeSquare(990, 480, 10, 50, 1000, 500)));

        test("fitRect keeps the rectangle on screen and within its limits", () -> {
            arr(new int[]{0, 0, 200, 60}, SplitButtonLayout.fitRect(-30, -10, 200, 60, 72, 32, 1000, 500));
            arr(new int[]{800, 440, 200, 60}, SplitButtonLayout.fitRect(950, 480, 200, 60, 72, 32, 1000, 500));
            arr(new int[]{0, 0, 1000, 32}, SplitButtonLayout.fitRect(0, 0, 5000, 10, 72, 32, 1000, 500));
        });

        test("resizeRect changes width and height independently from the top-left corner", () -> {
            arr(new int[]{100, 100, 300, 80}, SplitButtonLayout.resizeRect(100, 100, 300, 80, 72, 32, 1000, 500));
            arr(new int[]{100, 100, 900, 400}, SplitButtonLayout.resizeRect(100, 100, 2000, 2000, 72, 32, 1000, 500));
            arr(new int[]{100, 100, 72, 32}, SplitButtonLayout.resizeRect(100, 100, 1, 1, 72, 32, 1000, 500));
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
