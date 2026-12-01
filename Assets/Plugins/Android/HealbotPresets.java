package com.gwrhub.overlay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Benannte Healbot-Konfigurationen ("Presets"), reine Logik ohne Android-Abhängigkeiten (per
 * JDK testbar): Namen prüfen, Presets anlegen/ersetzen/löschen und gespeicherte Werte in den
 * gültigen Bereich bringen. Das Speichern als JSON in den SharedPreferences macht
 * {@link HealbotGrid}.
 *
 * <p>Ein Preset enthält Reihen, Spalten, Verzögerung, Auswahl- und Skill-Tasten,
 * Spaltenfarben sowie Position/Größe je Ausrichtung (falls vorhanden). Nicht enthalten sind
 * die Schalter (ein/aus, Edit-Modus, Auge).
 */
final class HealbotPresets {
    private HealbotPresets() {}

    static final int MAX_NAME_LENGTH = 32;
    static final int MAX_PRESETS = 30;

    /** Ergebnis von {@link #put}. */
    static final int PUT_ADDED = 0;
    static final int PUT_REPLACED = 1;
    static final int PUT_FULL = 2;

    /** Eine gespeicherte Konfiguration. Rechtecke sind {x, y, w, h} oder null. */
    static final class Preset {
        String name = "";
        int rows = HealbotGridLayout.DEFAULT_ROWS;
        int cols = HealbotGridLayout.DEFAULT_COLS;
        int delayMs = HealbotGridLayout.DEFAULT_DELAY_MS;
        final List<String> keys = new ArrayList<>();
        final List<String> rowKeys = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        int[] rectPort;
        int[] rectLand;

        /**
         * Werte in den gültigen Bereich bringen: Reihen/Spalten/Verzögerung begrenzen, genau
         * eine Taste/Farbe je Spalte und eine Auswahltaste je Reihe (fehlende mit Standard),
         * unvollständige Rechtecke verwerfen.
         */
        Preset sanitize() {
            name = normalizeName(name);
            rows = HealbotGridLayout.clamp(rows, HealbotGridLayout.MIN_ROWS, HealbotGridLayout.MAX_ROWS);
            cols = HealbotGridLayout.clamp(cols, HealbotGridLayout.MIN_COLS, HealbotGridLayout.MAX_COLS);
            delayMs = HealbotGridLayout.clamp(delayMs, HealbotGridLayout.MIN_DELAY_MS,
                    HealbotGridLayout.MAX_DELAY_MS);
            fit(keys, cols, true);
            fit(rowKeys, rows, false);
            while (colors.size() > cols) colors.remove(colors.size() - 1);
            while (colors.size() < cols) colors.add(HealbotGridLayout.COLOR_NONE);
            for (int i = 0; i < colors.size(); i++) {
                Integer c = colors.get(i);
                colors.set(i, HealbotGridLayout.normalizeColor(c == null ? HealbotGridLayout.COLOR_NONE : c));
            }
            rectPort = validRect(rectPort);
            rectLand = validRect(rectLand);
            return this;
        }

        private static void fit(List<String> list, int count, boolean columns) {
            while (list.size() > count) list.remove(list.size() - 1);
            for (int i = 0; i < list.size(); i++) {
                String k = list.get(i);
                list.set(i, k == null ? "" : k.trim());
            }
            while (list.size() < count) {
                int i = list.size();
                list.add(columns ? HealbotGridLayout.defaultKey(i) : HealbotGridLayout.defaultSelectKey(i));
            }
        }

        private static int[] validRect(int[] r) {
            if (r == null || r.length != 4 || r[2] <= 0 || r[3] <= 0) return null;
            return r.clone();
        }
    }

    /** Leerzeichen am Rand weg, mehrere Leerzeichen zu einem, höchstens {@link #MAX_NAME_LENGTH}. */
    static String normalizeName(String name) {
        if (name == null) return "";
        String n = name.trim().replaceAll("\\s+", " ");
        if (n.length() > MAX_NAME_LENGTH) n = n.substring(0, MAX_NAME_LENGTH).trim();
        return n;
    }

    /** Fehlermeldung für einen (normalisierten) Namen oder null, wenn er passt. */
    static String validateName(String name) {
        if (name == null || name.isEmpty()) return "Enter a name for the configuration.";
        return null;
    }

    /** Index des Presets mit diesem Namen (Groß-/Kleinschreibung egal) oder -1. */
    static int indexOf(List<Preset> list, String name) {
        String n = key(normalizeName(name));
        for (int i = 0; i < list.size(); i++) {
            if (key(list.get(i).name).equals(n)) return i;
        }
        return -1;
    }

    /**
     * Legt das Preset an oder ersetzt das gleichnamige. Die Liste bleibt alphabetisch sortiert.
     *
     * @return {@link #PUT_ADDED}, {@link #PUT_REPLACED} oder {@link #PUT_FULL} (nichts geändert)
     */
    static int put(List<Preset> list, Preset preset) {
        int i = indexOf(list, preset.name);
        if (i >= 0) {
            list.set(i, preset);
            sort(list);
            return PUT_REPLACED;
        }
        if (list.size() >= MAX_PRESETS) return PUT_FULL;
        list.add(preset);
        sort(list);
        return PUT_ADDED;
    }

    /** Entfernt das Preset mit diesem Namen; false, wenn es keins gab. */
    static boolean remove(List<Preset> list, String name) {
        int i = indexOf(list, name);
        if (i < 0) return false;
        list.remove(i);
        return true;
    }

    static void sort(List<Preset> list) {
        list.sort((a, b) -> {
            int c = key(a.name).compareTo(key(b.name));
            return c != 0 ? c : a.name.compareTo(b.name);
        });
    }

    private static String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }
}
