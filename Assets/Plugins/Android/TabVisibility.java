package com.gwrhub.overlay;

/**
 * Welche Tabs im Hub angezeigt werden (Einstellungen ⚙). Index = Index in TAB_TITLES.
 * Mindestens ein Tab bleibt immer sichtbar. Ohne Android-Abhängigkeiten, damit testbar.
 */
final class TabVisibility {

    private TabVisibility() {}

    static int visibleCount(boolean[] hidden) {
        int n = 0;
        for (boolean h : hidden) if (!h) n++;
        return n;
    }

    /** Darf Tab {@code index} ausgeblendet werden? Nicht, wenn er der letzte sichtbare ist. */
    static boolean canHide(boolean[] hidden, int index) {
        if (index < 0 || index >= hidden.length) return false;
        return hidden[index] || visibleCount(hidden) > 1;
    }

    /**
     * Tab, der statt {@code preferred} gezeigt wird: der Tab selbst, wenn er sichtbar ist,
     * sonst der nächste sichtbare rechts davon (am Ende weiter von vorn). Sind alle
     * ausgeblendet (sollte nicht vorkommen), bleibt es bei {@code preferred}.
     */
    static int resolve(boolean[] hidden, int preferred) {
        int n = hidden.length;
        if (n == 0) return 0;
        int start = Math.max(0, Math.min(preferred, n - 1));
        for (int k = 0; k < n; k++) {
            int i = (start + k) % n;
            if (!hidden[i]) return i;
        }
        return start;
    }
}
