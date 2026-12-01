package com.gwrhub.overlay;

import java.util.ArrayList;
import java.util.List;

/**
 * Unit-Tests für {@link TabVisibility}: welche Tabs ausgeblendet werden dürfen und welcher
 * Tab statt eines ausgeblendeten gezeigt wird.
 * Wie die übrigen Tests bewusst ohne JUnit/Gradle: Start über Tests/run-tabs-tests.ps1.
 */
public final class TabVisibilityTests {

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
        test("visibleCount counts tabs that are not hidden", () -> {
            eq(3, TabVisibility.visibleCount(new boolean[]{false, false, false}));
            eq(1, TabVisibility.visibleCount(new boolean[]{true, false, true}));
            eq(0, TabVisibility.visibleCount(new boolean[]{true, true}));
        });

        test("a visible tab can be hidden while others stay visible", () ->
                eq(true, TabVisibility.canHide(new boolean[]{false, false, true}, 0)));

        test("the last visible tab cannot be hidden", () ->
                eq(false, TabVisibility.canHide(new boolean[]{true, false, true}, 1)));

        test("an already hidden tab counts as hideable", () ->
                eq(true, TabVisibility.canHide(new boolean[]{true, false}, 0)));

        test("out-of-range index cannot be hidden", () -> {
            eq(false, TabVisibility.canHide(new boolean[]{false, false}, -1));
            eq(false, TabVisibility.canHide(new boolean[]{false, false}, 2));
        });

        test("resolve keeps a visible tab", () ->
                eq(2, TabVisibility.resolve(new boolean[]{false, true, false, false}, 2)));

        test("resolve moves from a hidden tab to the next visible one", () ->
                eq(3, TabVisibility.resolve(new boolean[]{false, true, true, false}, 1)));

        test("resolve wraps around to the start", () ->
                eq(0, TabVisibility.resolve(new boolean[]{false, true, true, true}, 2)));

        test("resolve clamps out-of-range indices", () -> {
            eq(0, TabVisibility.resolve(new boolean[]{false, false}, -5));
            eq(1, TabVisibility.resolve(new boolean[]{false, false}, 99));
        });

        test("resolve with everything hidden stays on the requested tab", () ->
                eq(1, TabVisibility.resolve(new boolean[]{true, true, true}, 1)));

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
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
