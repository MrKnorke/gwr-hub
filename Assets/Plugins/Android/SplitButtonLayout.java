package com.gwrhub.overlay;

/**
 * Reine Rechenlogik der geteilten Buttons (keine Android-Abhängigkeiten, per JDK testbar):
 * welche Hälfte unter dem Finger liegt und das Einpassen in den Bildschirm.
 *
 * <ul>
 *   <li><b>Rund</b> (Kompass-Button): Kreis in einem quadratischen Fenster {x, y, size},
 *       waagerecht geteilt in obere und untere Hälfte.</li>
 *   <li><b>Rechteck</b>: Fenster {x, y, w, h}, senkrecht geteilt in linke und rechte Hälfte.</li>
 * </ul>
 * Koordinaten sind Pixel, "lokal" heißt relativ zur linken oberen Ecke des Fensters.
 */
final class SplitButtonLayout {
    private SplitButtonLayout() {}

    /** Erste Hälfte: oben (rund) bzw. links (Rechteck). */
    static final int HALF_FIRST = 0;
    /** Zweite Hälfte: unten (rund) bzw. rechts (Rechteck). */
    static final int HALF_SECOND = 1;

    /** Runder Button: kleinster und Standard-Durchmesser in dp. */
    static final int ROUND_MIN_DP = 56;
    static final int ROUND_DEFAULT_DP = 140;

    /** Rechteck: Mindest- und Standardgröße in dp. */
    static final int RECT_MIN_W_DP = 72;
    static final int RECT_MIN_H_DP = 32;
    static final int RECT_DEFAULT_W_DP = 220;
    static final int RECT_DEFAULT_H_DP = 72;

    /**
     * Ob der Button über dem Spiel stehen soll. Er gehört zum Keys-Feature und folgt dessen
     * Schaltern wie das Healbot-Raster.
     */
    static boolean shouldShow(boolean enabled, boolean visible, boolean keysEnabled,
                              boolean keysInPortrait, boolean landscape) {
        return enabled && visible && keysEnabled && (keysInPortrait || landscape);
    }

    /**
     * Hälfte unter {@code pos} (lokal) entlang der geteilten Achse: y beim runden Button, x beim
     * Rechteck. -1 außerhalb.
     */
    static int halfAt(float pos, int size) {
        if (size <= 0 || pos < 0 || pos >= size) return -1;
        return pos < size / 2f ? HALF_FIRST : HALF_SECOND;
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(v, max));
    }

    // ------------------------------------------------------------------ rund (quadratisch)

    /**
     * Passt das Quadrat {x, y, size} in den Bildschirm: Durchmesser zwischen Minimum und der
     * kürzeren Bildschirmseite, danach die Position so, dass alles sichtbar ist.
     */
    static int[] fitSquare(int x, int y, int size, int minSize, int screenW, int screenH) {
        int max = Math.max(1, Math.min(screenW, screenH));
        int s = clamp(size, Math.min(minSize, max), max);
        int nx = clamp(x, 0, Math.max(0, screenW - s));
        int ny = clamp(y, 0, Math.max(0, screenH - s));
        return new int[]{nx, ny, s};
    }

    /**
     * Größe ändern an der Ecke unten rechts: die linke obere Ecke bleibt stehen, der Button
     * wächst höchstens bis zum Bildschirmrand. Nur wenn selbst das Minimum dort nicht mehr
     * passt, rutscht er nach links/oben.
     */
    static int[] resizeSquare(int x, int y, int size, int minSize, int screenW, int screenH) {
        int s = Math.max(minSize, Math.min(size, Math.min(screenW - x, screenH - y)));
        return fitSquare(x, y, s, minSize, screenW, screenH);
    }

    // ------------------------------------------------------------------ Rechteck

    /** Passt das Rechteck {x, y, w, h} in den Bildschirm (Größe, dann Position). */
    static int[] fitRect(int x, int y, int w, int h, int minW, int minH, int screenW, int screenH) {
        int nw = clamp(w, Math.min(minW, screenW), screenW);
        int nh = clamp(h, Math.min(minH, screenH), screenH);
        int nx = clamp(x, 0, Math.max(0, screenW - nw));
        int ny = clamp(y, 0, Math.max(0, screenH - nh));
        return new int[]{nx, ny, nw, nh};
    }

    /** Größe ändern an der rechten/unteren Kante: linke obere Ecke bleibt stehen. */
    static int[] resizeRect(int x, int y, int w, int h, int minW, int minH, int screenW, int screenH) {
        int nw = Math.max(minW, Math.min(w, screenW - x));
        int nh = Math.max(minH, Math.min(h, screenH - y));
        return fitRect(x, y, nw, nh, minW, minH, screenW, screenH);
    }
}
