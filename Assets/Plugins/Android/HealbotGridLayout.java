package com.gwrhub.overlay;

/**
 * Reine Rechenlogik des Healbot-Rasters (keine Android-Abhängigkeiten, per JDK testbar):
 * Wertebereiche der Einstellungen, Zelle unter dem Finger und das Einpassen des Rasters in
 * den Bildschirm.
 *
 * <p>Koordinaten sind Pixel. "Lokal" heißt relativ zur linken oberen Ecke des Rasters.
 */
final class HealbotGridLayout {
    private HealbotGridLayout() {}

    /** Reihen = Gruppenmitglieder. */
    static final int MIN_ROWS = 1;
    static final int MAX_ROWS = 8;
    static final int DEFAULT_ROWS = 4;

    /** Spalten = Fertigkeiten. */
    static final int MIN_COLS = 1;
    static final int MAX_COLS = 8;
    static final int DEFAULT_COLS = 4;

    /**
     * Pause zwischen Auswahl-Taste der Reihe und Skill-Taste der Spalte, damit das Spiel den
     * Zielwechsel übernimmt.
     */
    static final int MIN_DELAY_MS = 20;
    static final int MAX_DELAY_MS = 300;
    static final int DEFAULT_DELAY_MS = 100;
    static final int DELAY_STEP_MS = 10;

    /**
     * Farbe je Spalte (Fertigkeit). Index 0 = keine Farbe (Standard), danach Rot, Gelb, Blau,
     * Grün, Weiß. Gespeichert wird der Index.
     */
    static final int COLOR_NONE = 0;
    static final String[] COLUMN_COLOR_NAMES = {"None", "Red", "Yellow", "Blue", "Green", "White"};
    /** Volle Farbe für die Auswahlkreise in den Einstellungen. */
    private static final int[] COLUMN_SWATCHES = {
            0x00000000, 0xFFE5484D, 0xFFF5D90A, 0xFF3B82F6, 0xFF30C463, 0xFFFFFFFF};
    /**
     * Deckkraft der Spaltenfläche über dem Spiel: sehr transparent, damit die HP-Balken
     * dahinter gut sichtbar bleiben. Helle Farben (Gelb, Weiß) etwas schwächer.
     */
    private static final int[] COLUMN_TINT_ALPHA = {0x00, 0x33, 0x2B, 0x33, 0x2E, 0x24};

    static int columnColorCount() {
        return COLUMN_SWATCHES.length;
    }

    /** Gespeicherten Index in den gültigen Bereich bringen (unbekannt = keine Farbe). */
    static int normalizeColor(int index) {
        return index >= 0 && index < COLUMN_SWATCHES.length ? index : COLOR_NONE;
    }

    /** Deckende Farbe für die Auswahl (0 bei „keine Farbe“). */
    static int columnSwatch(int index) {
        return COLUMN_SWATCHES[normalizeColor(index)];
    }

    /** Transparente Füllfarbe der Spalte im Raster (0 bei „keine Farbe“). */
    static int columnTint(int index) {
        int i = normalizeColor(index);
        return (COLUMN_TINT_ALPHA[i] << 24) | (COLUMN_SWATCHES[i] & 0x00FFFFFF);
    }

    static String columnColorName(int index) {
        return COLUMN_COLOR_NAMES[normalizeColor(index)];
    }

    /** Standard-Taste je Spalte (Fertigkeitsleiste 1–8). */
    static String defaultKey(int col) {
        return String.valueOf(col + 1);
    }

    /**
     * Standard-Auswahltaste je Reihe: leer. Das Spiel hat dafür keine festen Tasten, man trägt
     * die eigene Belegung ("Gruppenmitglied N auswählen") ein.
     */
    static String defaultSelectKey(int row) {
        return "";
    }

    /**
     * Ob das Raster über dem Spiel stehen soll. Es gehört zum Keys-Feature und folgt dessen
     * Schaltern: aus, wenn die Shortcuts aus sind, und im Hochformat nur, wenn die Shortcuts
     * dort auch gezeigt werden.
     */
    static boolean shouldShow(boolean enabled, boolean visible, boolean keysEnabled,
                              boolean keysInPortrait, boolean landscape) {
        return enabled && visible && keysEnabled && (keysInPortrait || landscape);
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(v, max));
    }

    /** Reihe unter {@code y} (lokal) oder -1 außerhalb des Rasters. */
    static int rowAt(float y, int height, int rows) {
        return indexAt(y, height, rows);
    }

    /** Spalte unter {@code x} (lokal) oder -1 außerhalb des Rasters. */
    static int colAt(float x, int width, int cols) {
        return indexAt(x, width, cols);
    }

    private static int indexAt(float pos, int size, int count) {
        if (size <= 0 || count <= 0 || pos < 0 || pos >= size) return -1;
        return Math.min(count - 1, (int) (pos * count / size));
    }

    /** Vertikale Mitte der Reihe (lokal). */
    static float rowCenterY(int row, int height, int rows) {
        if (rows <= 0) return height / 2f;
        return (clamp(row, 0, rows - 1) + 0.5f) * height / rows;
    }

    /** Linke Kante einer Spalte bzw. obere Kante einer Reihe (lokal). */
    static float lineAt(int index, int size, int count) {
        return count <= 0 ? 0 : (float) index * size / count;
    }

    /** Mindestbreite: jede Spalte {@code minCell} breit, das Raster mindestens {@code minTotal}. */
    static int minSize(int count, int minCell, int minTotal) {
        return Math.max(Math.max(1, count) * minCell, minTotal);
    }

    /**
     * Passt ein Rechteck {x, y, w, h} in den Bildschirm: Größe zwischen Minimum und
     * Bildschirm, danach die Position so, dass alles sichtbar ist.
     */
    static int[] fitRect(int x, int y, int w, int h, int minW, int minH, int screenW, int screenH) {
        int nw = clamp(w, Math.min(minW, screenW), screenW);
        int nh = clamp(h, Math.min(minH, screenH), screenH);
        int nx = clamp(x, 0, Math.max(0, screenW - nw));
        int ny = clamp(y, 0, Math.max(0, screenH - nh));
        return new int[]{nx, ny, nw, nh};
    }

    /**
     * Größe ändern an der rechten/unteren Kante: die linke obere Ecke bleibt stehen, das
     * Raster wächst höchstens bis zum Bildschirmrand. Nur wenn selbst das Minimum dort nicht
     * mehr passt, rutscht es nach links/oben.
     */
    static int[] resizeRect(int x, int y, int w, int h, int minW, int minH, int screenW, int screenH) {
        int nw = Math.max(minW, Math.min(w, screenW - x));
        int nh = Math.max(minH, Math.min(h, screenH - y));
        return fitRect(x, y, nw, nh, minW, minH, screenW, screenH);
    }

    /**
     * Linke obere Ecke {x, y} des Augen-Buttons (Quadrat mit Kante {@code size}) zum Raster
     * {gx, gy, gw, gh}: linksbündig direkt darüber. Ist oben kein Platz, direkt darunter; passt
     * auch das nicht, in die linke obere Ecke des Rasters.
     */
    static int[] toggleAnchor(int gx, int gy, int gw, int gh, int size, int screenW, int screenH) {
        int x = clamp(gx, 0, Math.max(0, screenW - size));
        int y;
        if (gy - size >= 0) y = gy - size;
        else if (gy + gh + size <= screenH) y = gy + gh;
        else y = Math.max(0, gy);
        return new int[]{x, y};
    }
}
