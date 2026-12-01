package com.gwrhub.overlay;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Healbot-Raster ("Party Skill Grid"): ein frei verschieb- und skalierbares Raster über dem
 * Gruppenfenster des Spiels. Reihe = Verbündeter, Spalte = Fertigkeit. Ein Tipp auf Zelle
 * (row, col) drückt erst die Auswahltaste der Reihe (Verbündeten als Ziel wählen) und
 * {@code delayMs} (Standard 100 ms) später die Skill-Taste der Spalte. Es wird nichts auf den
 * Bildschirm getippt; beide Tasten gehen über {@link KeySender} (Shizuku/Root).
 *
 * <p><b>Edit-Modus:</b> deutliche Rahmen, Auswahltaste je Reihe links, Ziehen verschiebt, die
 * rechte und untere Kante sowie die Ecke unten rechts ändern Breite/Höhe, das Schloss oben
 * rechts fixiert das Raster. <b>Lock-Modus:</b> Position fest, dezent, Zellen sind scharf.
 *
 * <p><b>Ablauf eines Tipps</b> (Finger hebt ab):
 * <ol>
 *   <li>Auswahltaste der Reihe senden und auf die Bestätigung warten.</li>
 *   <li>Fehlgeschlagen: keine Skill-Taste (sie träfe sonst das alte Ziel).</li>
 *   <li>Sonst {@code delayMs} warten und die Taste der Spalte senden.</li>
 *   <li>Während der Sequenz (mindestens {@link #MIN_LOCK_MS}) nimmt das Raster keine neuen
 *       Tipps an. Ein Watchdog gibt es spätestens nach {@link #WATCHDOG_MS} wieder frei.</li>
 * </ol>
 */
final class HealbotGrid {

    interface Host {
        int overlayType();

        int dp(float v);

        /** Einstellungen haben sich geändert (z. B. über das Schloss am Raster). */
        void onGridChanged();
    }

    // ------------------------------------------------------------------ Einstellungen

    private static final String KEY_ENABLED = "healbot_enabled";
    /** Augen-Button über dem Raster: Raster im Spiel an/aus (Augen-Button bleibt sichtbar). */
    private static final String KEY_ACTIVE = "healbot_active";
    private static final String KEY_EDIT = "healbot_edit";
    private static final String KEY_ROWS = "healbot_rows";
    private static final String KEY_COLS = "healbot_cols";
    /** Neuer Schlüssel (vorher Tap → Taste, Standard 50 ms): alte Werte gelten nicht mehr. */
    private static final String KEY_DELAY = "healbot_select_delay_ms";
    private static final String KEY_KEYS = "healbot_keys";
    /** Auswahltaste je Reihe (JSON-Array wie {@link #KEY_KEYS}). */
    private static final String KEY_ROW_KEYS = "healbot_row_keys";
    /** Farbe je Spalte (JSON-Array mit Indizes aus {@link HealbotGridLayout#columnTint}). */
    private static final String KEY_COL_COLORS = "healbot_col_colors";
    /** Position/Größe je Ausrichtung: Schlüssel + "_port" / "_land". */
    private static final String KEY_X = "healbot_x";
    private static final String KEY_Y = "healbot_y";
    private static final String KEY_W = "healbot_w";
    private static final String KEY_H = "healbot_h";
    /** Benannte Konfigurationen (JSON-Array, siehe {@link HealbotPresets}). */
    private static final String KEY_PRESETS = "healbot_presets";

    // ------------------------------------------------------------------ Zeiten

    /** Eingaben am Raster bleiben mindestens so lange gesperrt. */
    static final int MIN_LOCK_MS = 100;
    /** Spätestens dann wird eine hängende Sequenz abgebrochen und das Raster freigegeben. */
    private static final int WATCHDOG_MS = 1500;
    private static final int FLASH_MS = 160;

    // ------------------------------------------------------------------ Größen (dp)

    private static final int MIN_CELL_W_DP = 16;
    private static final int MIN_CELL_H_DP = 12;
    private static final int MIN_W_DP = 72;
    private static final int MIN_H_DP = 36;
    private static final int LOCK_BUTTON_DP = 32;
    private static final int CORNER_DP = 28;
    private static final int EDGE_DP = 16;
    /** Fenster des Augen-Buttons (Kreis und Icon darin etwas kleiner). */
    private static final int TOGGLE_DP = 36;
    private static final int TOGGLE_ICON_DP = 20;

    private static final String TAG = "GWRHub.Healbot";

    private final Context context;
    private final WindowManager windowManager;
    private final SharedPreferences prefs;
    private final KeySender sender;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private boolean enabled;
    /** Über den Augen-Button: Raster im Spiel ein- oder ausgeblendet. */
    private boolean active;
    private boolean editMode;
    private int rows;
    private int cols;
    private int delayMs;
    /** Skill-Taste je Spalte. */
    private final List<String> keys = new ArrayList<>();
    /** Auswahltaste je Reihe. */
    private final List<String> rowKeys = new ArrayList<>();
    /** Farbe je Spalte (Index, 0 = keine). */
    private final List<Integer> colColors = new ArrayList<>();

    /** Sichtbar, solange das Hub-Popup zu ist (Tasten gingen sonst ans Popup). */
    private boolean visible;
    /** Schalter des Keys-Features („Shortcuts enabled“, „Show in portrait mode“). */
    private boolean keysEnabled = true;
    private boolean keysInPortrait = true;
    private GridView view;
    private WindowManager.LayoutParams params;
    private ToggleView toggle;
    private WindowManager.LayoutParams toggleParams;

    // Laufende Sequenz Auswahltaste → Skill-Taste
    private boolean busy;
    /** Zählt hoch bei jeder neuen bzw. abgebrochenen Sequenz; alte Callbacks verfallen damit. */
    private int sequence;
    private long busySince;
    private int activeRow = -1;
    private int activeCol = -1;
    private int flashRow = -1;
    private int flashCol = -1;
    private boolean flashError;
    private final Runnable watchdog = () -> {
        Log.w(TAG, "Key sequence timed out, releasing grid");
        cancelSequence();
    };
    private final Runnable clearFlash = () -> {
        flashRow = -1;
        flashCol = -1;
        if (view != null) view.invalidate();
    };

    HealbotGrid(Context context, WindowManager windowManager, SharedPreferences prefs,
                KeySender sender, Host host) {
        this.context = context;
        this.windowManager = windowManager;
        this.prefs = prefs;
        this.sender = sender;
        this.host = host;
        enabled = prefs.getBoolean(KEY_ENABLED, false);
        active = prefs.getBoolean(KEY_ACTIVE, true);
        // Neu eingeschaltet zuerst im Edit-Modus, damit man es über dem Gruppenfenster ausrichtet
        editMode = prefs.getBoolean(KEY_EDIT, true);
        rows = HealbotGridLayout.clamp(prefs.getInt(KEY_ROWS, HealbotGridLayout.DEFAULT_ROWS),
                HealbotGridLayout.MIN_ROWS, HealbotGridLayout.MAX_ROWS);
        cols = HealbotGridLayout.clamp(prefs.getInt(KEY_COLS, HealbotGridLayout.DEFAULT_COLS),
                HealbotGridLayout.MIN_COLS, HealbotGridLayout.MAX_COLS);
        delayMs = HealbotGridLayout.clamp(prefs.getInt(KEY_DELAY, HealbotGridLayout.DEFAULT_DELAY_MS),
                HealbotGridLayout.MIN_DELAY_MS, HealbotGridLayout.MAX_DELAY_MS);
        loadKeys();
    }

    // ------------------------------------------------------------------ öffentliche API

    boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean on) {
        if (enabled == on) return;
        enabled = on;
        SharedPreferences.Editor e = prefs.edit().putBoolean(KEY_ENABLED, on);
        // Im Hub eingeschaltet: Raster auch wirklich zeigen, nicht nur das Auge
        if (on && !active) {
            active = true;
            e.putBoolean(KEY_ACTIVE, true);
        }
        e.apply();
        updateAttached();
    }

    /** Raster im Spiel ein-/ausgeblendet (Augen-Button). */
    boolean isActive() {
        return active;
    }

    void setActive(boolean on) {
        if (active == on) return;
        active = on;
        prefs.edit().putBoolean(KEY_ACTIVE, on).apply();
        updateAttached();
        if (toggle != null) toggle.refresh();
    }

    boolean isEditMode() {
        return editMode;
    }

    /** Edit-Modus (ausrichten) oder Lock-Modus (fixiert, Zellen scharf). */
    void setEditMode(boolean on) {
        if (editMode == on) return;
        cancelSequence();
        editMode = on;
        prefs.edit().putBoolean(KEY_EDIT, on).apply();
        if (params != null) {
            applyModeToParams();
            safeUpdate();
        }
        if (view != null) view.invalidate();
    }

    int rows() {
        return rows;
    }

    int cols() {
        return cols;
    }

    int delayMs() {
        return delayMs;
    }

    void setRows(int n) {
        n = HealbotGridLayout.clamp(n, HealbotGridLayout.MIN_ROWS, HealbotGridLayout.MAX_ROWS);
        if (n == rows) return;
        cancelSequence();
        rows = n;
        ensureKeys();
        prefs.edit().putInt(KEY_ROWS, n).apply();
        onGeometryChanged();
    }

    void setCols(int n) {
        n = HealbotGridLayout.clamp(n, HealbotGridLayout.MIN_COLS, HealbotGridLayout.MAX_COLS);
        if (n == cols) return;
        cancelSequence();
        cols = n;
        ensureKeys();
        prefs.edit().putInt(KEY_COLS, n).apply();
        onGeometryChanged();
    }

    void setDelayMs(int ms) {
        delayMs = HealbotGridLayout.clamp(ms, HealbotGridLayout.MIN_DELAY_MS, HealbotGridLayout.MAX_DELAY_MS);
        prefs.edit().putInt(KEY_DELAY, delayMs).apply();
    }

    /** Eingegebener Tastentext der Spalte (z. B. "1", "strg+2"). */
    String keyText(int col) {
        ensureKeys();
        return keys.get(HealbotGridLayout.clamp(col, 0, keys.size() - 1));
    }

    /**
     * Setzt die Taste der Spalte (Namen wie im Keys-Tab, {@link KeyNames}).
     *
     * @return Fehlermeldung oder null; ungültige Eingaben werden trotzdem gespeichert, damit
     *         das Feld beim Tippen nicht springt, lösen aber nichts aus
     */
    String setKeyText(int col, String text) {
        ensureKeys();
        if (col < 0 || col >= keys.size()) return null;
        String t = text == null ? "" : text.trim();
        keys.set(col, t);
        saveKeys();
        if (view != null) view.invalidate();
        if (t.isEmpty()) return "Column " + (col + 1) + " has no key";
        KeyNames.Result r = KeyNames.parse(t);
        return r.isValid() ? null : r.error;
    }

    /** Farbe der Spalte (Index in {@link HealbotGridLayout#COLUMN_COLOR_NAMES}). */
    int columnColor(int col) {
        ensureKeys();
        return colColors.get(HealbotGridLayout.clamp(col, 0, colColors.size() - 1));
    }

    /** Setzt die Farbe der Spalte; die Spalte wird im Raster leicht eingefärbt. */
    void setColumnColor(int col, int color) {
        ensureKeys();
        if (col < 0 || col >= colColors.size()) return;
        colColors.set(col, HealbotGridLayout.normalizeColor(color));
        saveKeys();
        if (view != null) view.invalidate();
    }

    /** Eingegebene Auswahltaste der Reihe (z. B. "F1"), leer wenn noch keine. */
    String rowKeyText(int row) {
        ensureKeys();
        return rowKeys.get(HealbotGridLayout.clamp(row, 0, rowKeys.size() - 1));
    }

    /**
     * Setzt die Auswahltaste der Reihe (Namen wie im Keys-Tab, {@link KeyNames}).
     *
     * @return Fehlermeldung oder null; wie bei {@link #setKeyText} wird trotzdem gespeichert
     */
    String setRowKeyText(int row, String text) {
        ensureKeys();
        if (row < 0 || row >= rowKeys.size()) return null;
        String t = text == null ? "" : text.trim();
        rowKeys.set(row, t);
        saveKeys();
        if (view != null) view.invalidate();
        if (t.isEmpty()) return "Party member " + (row + 1) + " has no select key";
        KeyNames.Result r = KeyNames.parse(t);
        return r.isValid() ? null : r.error;
    }

    // ------------------------------------------------------------------ benannte Konfigurationen

    /** Namen der gespeicherten Konfigurationen, alphabetisch. */
    List<String> presetNames() {
        List<String> names = new ArrayList<>();
        for (HealbotPresets.Preset p : loadPresets()) names.add(p.name);
        return names;
    }

    /**
     * Speichert die aktuelle Konfiguration (Reihen, Spalten, Verzögerung, Tasten, Farben,
     * Position/Größe beider Ausrichtungen) unter dem Namen; ein gleichnamiges Preset wird ersetzt.
     *
     * @return {@link HealbotPresets#PUT_ADDED}, {@code PUT_REPLACED} oder {@code PUT_FULL}
     */
    int savePreset(String name) {
        saveRect(); // aktuelle Lage sicher in den Einstellungen
        HealbotPresets.Preset p = new HealbotPresets.Preset();
        p.name = HealbotPresets.normalizeName(name);
        p.rows = rows;
        p.cols = cols;
        p.delayMs = delayMs;
        ensureKeys();
        p.keys.addAll(keys.subList(0, cols));
        p.rowKeys.addAll(rowKeys.subList(0, rows));
        p.colors.addAll(colColors.subList(0, cols));
        p.rectPort = storedRect("_port");
        p.rectLand = storedRect("_land");
        p.sanitize();
        List<HealbotPresets.Preset> list = loadPresets();
        int result = HealbotPresets.put(list, p);
        if (result != HealbotPresets.PUT_FULL) savePresets(list);
        return result;
    }

    /** Lädt die gespeicherte Konfiguration; false, wenn es sie nicht (mehr) gibt. */
    boolean loadPreset(String name) {
        List<HealbotPresets.Preset> list = loadPresets();
        int i = HealbotPresets.indexOf(list, name);
        if (i < 0) return false;
        HealbotPresets.Preset p = list.get(i);
        cancelSequence();
        rows = p.rows;
        cols = p.cols;
        delayMs = p.delayMs;
        keys.clear();
        keys.addAll(p.keys);
        rowKeys.clear();
        rowKeys.addAll(p.rowKeys);
        colColors.clear();
        colColors.addAll(p.colors);
        ensureKeys();
        SharedPreferences.Editor e = prefs.edit()
                .putInt(KEY_ROWS, rows)
                .putInt(KEY_COLS, cols)
                .putInt(KEY_DELAY, delayMs);
        putRect(e, "_port", p.rectPort);
        putRect(e, "_land", p.rectLand);
        e.apply();
        saveKeys();
        if (params != null) {
            // Gespeicherte (bzw. bisherige) Lage der aktuellen Ausrichtung übernehmen und einpassen
            loadRect();
            safeUpdate();
            saveRect();
        }
        if (view != null) view.invalidate();
        return true;
    }

    /** Löscht die gespeicherte Konfiguration; false, wenn es sie nicht gab. */
    boolean deletePreset(String name) {
        List<HealbotPresets.Preset> list = loadPresets();
        if (!HealbotPresets.remove(list, name)) return false;
        savePresets(list);
        return true;
    }

    private int[] storedRect(String s) {
        if (!prefs.contains(KEY_W + s)) return null;
        return new int[]{prefs.getInt(KEY_X + s, 0), prefs.getInt(KEY_Y + s, 0),
                prefs.getInt(KEY_W + s, 0), prefs.getInt(KEY_H + s, 0)};
    }

    /** Lage aus dem Preset übernehmen; ohne gespeicherte Lage bleibt die bisherige. */
    private static void putRect(SharedPreferences.Editor e, String s, int[] r) {
        if (r == null) return;
        e.putInt(KEY_X + s, r[0]).putInt(KEY_Y + s, r[1]).putInt(KEY_W + s, r[2]).putInt(KEY_H + s, r[3]);
    }

    private List<HealbotPresets.Preset> loadPresets() {
        List<HealbotPresets.Preset> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_PRESETS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                HealbotPresets.Preset p = new HealbotPresets.Preset();
                p.name = o.optString("name", "");
                p.rows = o.optInt("rows", HealbotGridLayout.DEFAULT_ROWS);
                p.cols = o.optInt("cols", HealbotGridLayout.DEFAULT_COLS);
                p.delayMs = o.optInt("delay", HealbotGridLayout.DEFAULT_DELAY_MS);
                readStrings(o.optJSONArray("keys"), p.keys);
                readStrings(o.optJSONArray("rowKeys"), p.rowKeys);
                JSONArray colors = o.optJSONArray("colors");
                if (colors != null) {
                    for (int k = 0; k < colors.length(); k++) {
                        p.colors.add(colors.optInt(k, HealbotGridLayout.COLOR_NONE));
                    }
                }
                p.rectPort = readRect(o.optJSONArray("port"));
                p.rectLand = readRect(o.optJSONArray("land"));
                p.sanitize();
                if (HealbotPresets.validateName(p.name) != null) continue;
                if (HealbotPresets.indexOf(list, p.name) >= 0) continue;
                list.add(p);
            }
        } catch (Exception ex) {
            Log.w(TAG, "Couldn't read saved healbot configurations", ex);
        }
        HealbotPresets.sort(list);
        return list;
    }

    private void savePresets(List<HealbotPresets.Preset> list) {
        JSONArray arr = new JSONArray();
        try {
            for (HealbotPresets.Preset p : list) {
                JSONObject o = new JSONObject();
                o.put("name", p.name);
                o.put("rows", p.rows);
                o.put("cols", p.cols);
                o.put("delay", p.delayMs);
                o.put("keys", new JSONArray(p.keys));
                o.put("rowKeys", new JSONArray(p.rowKeys));
                o.put("colors", new JSONArray(p.colors));
                if (p.rectPort != null) o.put("port", rectJson(p.rectPort));
                if (p.rectLand != null) o.put("land", rectJson(p.rectLand));
                arr.put(o);
            }
        } catch (Exception ex) {
            Log.w(TAG, "Couldn't save healbot configurations", ex);
            return;
        }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply();
    }

    private static void readStrings(JSONArray arr, List<String> into) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) into.add(arr.optString(i, ""));
    }

    private static int[] readRect(JSONArray arr) {
        if (arr == null || arr.length() != 4) return null;
        return new int[]{arr.optInt(0), arr.optInt(1), arr.optInt(2), arr.optInt(3)};
    }

    private static JSONArray rectJson(int[] r) {
        JSONArray a = new JSONArray();
        for (int v : r) a.put(v);
        return a;
    }

    /** Ein-/ausblenden, z. B. ausblenden, solange das Hub-Popup offen ist. */
    void setVisible(boolean show) {
        visible = show;
        updateAttached();
    }

    /**
     * Schalter des Keys-Features übernehmen: Shortcuts aus = Raster aus; Shortcuts nicht im
     * Hochformat = Raster im Hochformat auch nicht. Die eigene Einstellung bleibt erhalten.
     */
    void setKeysFeature(boolean enabled, boolean showInPortrait) {
        keysEnabled = enabled;
        keysInPortrait = showInPortrait;
        updateAttached();
    }

    /** Nach dem Drehen: gespeicherte Position/Größe der neuen Ausrichtung übernehmen. */
    void onConfigurationChanged() {
        cancelSequence();
        if (params != null) {
            loadRect();
            safeUpdate();
        }
        // Im Hochformat ggf. aus-, im Querformat wieder einblenden
        updateAttached();
    }

    void release() {
        cancelSequence();
        ui.removeCallbacksAndMessages(null);
        removeWindow(view);
        removeWindow(toggle);
    }

    // ------------------------------------------------------------------ Fenster

    private boolean shouldShow() {
        return HealbotGridLayout.shouldShow(enabled, visible, keysEnabled, keysInPortrait,
                isLandscape());
    }

    /**
     * Zwei Fenster: das Raster (nur wenn {@link #active}) und der Augen-Button darüber, der
     * immer da ist, solange das Raster eingeschaltet und das Hub-Popup zu ist.
     */
    private void updateAttached() {
        if (!shouldShow()) {
            cancelSequence();
            removeWindow(view);
            removeWindow(toggle);
            return;
        }
        if (view == null) createViews();
        if (!isShown(view) && !isShown(toggle)) {
            // Erstes Einblenden: gespeicherte Position der aktuellen Ausrichtung
            loadRect();
            applyModeToParams();
        }
        if (active) {
            if (!isShown(view)) {
                // Auge danach neu hinzufügen, damit es über dem Raster liegt, falls sie sich
                // am Bildschirmrand überlappen
                removeWindow(toggle);
                addWindow(view, params, "healbot grid");
            }
        } else {
            cancelSequence();
            removeWindow(view);
        }
        positionToggle();
        if (!isShown(toggle)) addWindow(toggle, toggleParams, "healbot toggle");
        else safeUpdateToggle();
        toggle.refresh();
    }

    private static boolean isShown(View v) {
        return v != null && (v.getParent() != null || v.isAttachedToWindow());
    }

    private void addWindow(View v, WindowManager.LayoutParams lp, String what) {
        try {
            windowManager.addView(v, lp);
        } catch (Exception e) {
            Log.w(TAG, "Couldn't show " + what, e);
        }
    }

    /**
     * Sofort entfernen: {@code removeView} löst das Fenster erst später, bis dahin hält
     * {@link #isShown} es noch für sichtbar. Dann würde z. B. das Auge, das beim Wieder-
     * einblenden des Rasters kurz entfernt und neu hinzugefügt wird, nicht neu hinzugefügt
     * und verschwände.
     */
    private void removeWindow(View v) {
        if (!isShown(v)) return;
        try {
            windowManager.removeViewImmediate(v);
        } catch (Exception ignored) {
        }
    }

    private void createViews() {
        view = new GridView(context);
        params = newWindowParams(host.dp(200), host.dp(120));
        toggle = new ToggleView(context);
        toggleParams = newWindowParams(host.dp(TOGGLE_DP), host.dp(TOGGLE_DP));
    }

    private WindowManager.LayoutParams newWindowParams(int w, int h) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h, host.overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        // Auch neben der Kamera-Aussparung ausrichtbar (Spiele laufen dort oft randlos)
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return lp;
    }

    private void applyModeToParams() {
        params.alpha = 1f;
    }

    /** Raster-Fenster aktualisieren; der Augen-Button wandert mit. */
    private void safeUpdate() {
        try {
            if (isShown(view)) windowManager.updateViewLayout(view, params);
        } catch (Exception ignored) {
        }
        positionToggle();
        safeUpdateToggle();
    }

    private void safeUpdateToggle() {
        try {
            if (isShown(toggle)) windowManager.updateViewLayout(toggle, toggleParams);
        } catch (Exception ignored) {
        }
    }

    /** Augen-Button linksbündig über das Raster setzen (auch wenn das Raster ausgeblendet ist). */
    private void positionToggle() {
        if (toggleParams == null || params == null) return;
        int[] s = screenSize();
        int[] p = HealbotGridLayout.toggleAnchor(params.x, params.y, params.width, params.height,
                toggleParams.width, s[0], s[1]);
        toggleParams.x = p[0];
        toggleParams.y = p[1];
    }

    /** Bildschirmgröße in der aktuellen Ausrichtung (inkl. Systemleisten und Aussparung). */
    private int[] screenSize() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Rect b = windowManager.getMaximumWindowMetrics().getBounds();
                return new int[]{b.width(), b.height()};
            } catch (Exception ignored) {
            }
        }
        DisplayMetrics dm = new DisplayMetrics();
        //noinspection deprecation
        windowManager.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private boolean isLandscape() {
        int[] s = screenSize();
        return s[0] > s[1];
    }

    private int minWidth() {
        return HealbotGridLayout.minSize(cols, host.dp(MIN_CELL_W_DP), host.dp(MIN_W_DP));
    }

    private int minHeight() {
        return HealbotGridLayout.minSize(rows, host.dp(MIN_CELL_H_DP), host.dp(MIN_H_DP));
    }

    /** Reihen/Spalten geändert: Mindestgröße kann wachsen, also neu einpassen und speichern. */
    private void onGeometryChanged() {
        if (params != null) {
            fit(params.x, params.y, params.width, params.height);
            safeUpdate();
            saveRect();
        }
        if (view != null) view.invalidate();
    }

    private void fit(int x, int y, int w, int h) {
        int[] s = screenSize();
        int[] r = HealbotGridLayout.fitRect(x, y, w, h, minWidth(), minHeight(), s[0], s[1]);
        setRect(r);
    }

    private void setRect(int[] r) {
        params.x = r[0];
        params.y = r[1];
        params.width = r[2];
        params.height = r[3];
    }

    // ------------------------------------------------------------------ Tasten-Sequenz

    private void onCellTapped(int row, int col) {
        if (busy || editMode) return;
        String selectText = rowKeyText(row);
        KeyNames.Result select = KeyNames.parse(selectText);
        if (selectText.isEmpty() || !select.isValid()) {
            toast("Healbot grid: party member " + (row + 1) + " has no valid select key (Keys tab)");
            flash(row, col, true);
            return;
        }
        String skillText = keyText(col);
        KeyNames.Result skill = KeyNames.parse(skillText);
        if (skillText.isEmpty() || !skill.isValid()) {
            toast("Healbot grid: column " + (col + 1) + " has no valid key (Keys tab)");
            flash(row, col, true);
            return;
        }
        if (!sender.canInject()) {
            toast("Healbot grid: key sending needs Shizuku or root (Keys tab)");
            flash(row, col, true);
            return;
        }
        final int[] skillCodes = skill.keyCodes;

        final int seq = ++sequence;
        busy = true;
        busySince = SystemClock.uptimeMillis();
        activeRow = row;
        activeCol = col;
        view.invalidate();
        ui.removeCallbacks(watchdog);
        ui.postDelayed(watchdog, WATCHDOG_MS);

        sender.send(select.keyCodes, (ok, message, millis) -> onSelectDone(seq, ok, message, skillCodes));
    }

    /** Auswahltaste ist raus (UI-Thread): nach {@code delayMs} die Skill-Taste senden. */
    private void onSelectDone(int seq, boolean ok, String message, int[] skillCodes) {
        if (seq != sequence) return; // abgebrochen
        if (!ok) {
            Log.w(TAG, "Select key failed: " + message);
            toast("Healbot grid: select key failed" + (message != null ? " (" + message + ")" : ""));
            int r = activeRow, c = activeCol;
            finishSequence(seq);
            flash(r, c, true);
            return;
        }
        ui.postDelayed(() -> {
            if (seq != sequence) return;
            sender.send(skillCodes);
            long rest = busySince + MIN_LOCK_MS - SystemClock.uptimeMillis();
            if (rest > 0) ui.postDelayed(() -> finishSequence(seq), rest);
            else finishSequence(seq);
        }, delayMs);
    }

    private void finishSequence(int seq) {
        if (seq != sequence) return;
        ui.removeCallbacks(watchdog);
        busy = false;
        activeRow = -1;
        activeCol = -1;
        if (view != null) view.invalidate();
    }

    /** Laufende Sequenz verwerfen (Deaktivieren, Drehen, Watchdog …) und Raster freigeben. */
    private void cancelSequence() {
        sequence++;
        ui.removeCallbacks(watchdog);
        busy = false;
        activeRow = -1;
        activeCol = -1;
        if (view != null) view.invalidate();
    }

    private void flash(int row, int col, boolean error) {
        flashRow = row;
        flashCol = col;
        flashError = error;
        ui.removeCallbacks(clearFlash);
        ui.postDelayed(clearFlash, FLASH_MS * (error ? 2 : 1));
        if (view != null) view.invalidate();
    }

    private void toast(String text) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ Speichern

    private String suffix() {
        return isLandscape() ? "_land" : "_port";
    }

    /** Gespeicherte Position/Größe der aktuellen Ausrichtung, sonst der anderen, sonst Standard. */
    private void loadRect() {
        String own = suffix();
        String other = own.equals("_land") ? "_port" : "_land";
        String s = prefs.contains(KEY_W + own) ? own : prefs.contains(KEY_W + other) ? other : null;
        int[] screen = screenSize();
        int x, y, w, h;
        if (s != null) {
            x = prefs.getInt(KEY_X + s, 0);
            y = prefs.getInt(KEY_Y + s, 0);
            w = prefs.getInt(KEY_W + s, 0);
            h = prefs.getInt(KEY_H + s, 0);
        } else {
            // Standard: links, etwas unter der Mitte (wo das Gruppenfenster oft liegt)
            x = host.dp(16);
            y = screen[1] / 4;
            w = host.dp(56) * cols;
            h = host.dp(30) * rows;
        }
        fit(x, y, w, h);
    }

    private void saveRect() {
        if (params == null) return;
        String s = suffix();
        prefs.edit()
                .putInt(KEY_X + s, params.x)
                .putInt(KEY_Y + s, params.y)
                .putInt(KEY_W + s, params.width)
                .putInt(KEY_H + s, params.height)
                .apply();
    }

    private void loadKeys() {
        load(KEY_KEYS, keys, HealbotGridLayout.MAX_COLS, true);
        load(KEY_ROW_KEYS, rowKeys, HealbotGridLayout.MAX_ROWS, false);
        colColors.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_COL_COLORS, "[]"));
            for (int i = 0; i < arr.length() && i < HealbotGridLayout.MAX_COLS; i++) {
                colColors.add(HealbotGridLayout.normalizeColor(arr.optInt(i, HealbotGridLayout.COLOR_NONE)));
            }
        } catch (Exception ignored) {
            colColors.clear();
        }
        ensureKeys();
    }

    private void load(String prefKey, List<String> into, int max, boolean columns) {
        into.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString(prefKey, "[]"));
            for (int i = 0; i < arr.length() && i < max; i++) {
                into.add(arr.optString(i, columns ? HealbotGridLayout.defaultKey(i)
                        : HealbotGridLayout.defaultSelectKey(i)));
            }
        } catch (Exception ignored) {
            into.clear();
        }
    }

    /** Für jede Spalte bzw. Reihe bis zur aktuellen Anzahl eine Taste (Spalten: 1, 2, 3 …). */
    private void ensureKeys() {
        while (keys.size() < Math.max(cols, 1)) keys.add(HealbotGridLayout.defaultKey(keys.size()));
        while (colColors.size() < keys.size()) colColors.add(HealbotGridLayout.COLOR_NONE);
        while (rowKeys.size() < Math.max(rows, 1)) {
            rowKeys.add(HealbotGridLayout.defaultSelectKey(rowKeys.size()));
        }
    }

    private void saveKeys() {
        prefs.edit()
                .putString(KEY_KEYS, toJson(keys))
                .putString(KEY_ROW_KEYS, toJson(rowKeys))
                .putString(KEY_COL_COLORS, new JSONArray(colColors).toString())
                .apply();
    }

    private static String toJson(List<String> list) {
        JSONArray arr = new JSONArray();
        for (String k : list) arr.put(k);
        return arr.toString();
    }

    /** Kurzer Text für die Zelle: erkannter Tastenname oder "?" bei ungültiger Eingabe. */
    private String keyLabel(int col) {
        String t = keyText(col);
        if (t.isEmpty()) return "–";
        KeyNames.Result r = KeyNames.parse(t);
        return r.isValid() ? r.label : "?";
    }

    // ------------------------------------------------------------------ View

    /** Griffe im Edit-Modus. */
    private static final int ZONE_MOVE = 0;
    private static final int ZONE_LOCK = 1;
    private static final int ZONE_RESIZE_BOTH = 2;
    private static final int ZONE_RESIZE_W = 3;
    private static final int ZONE_RESIZE_H = 4;

    private final class GridView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rowText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final int touchSlop;

        // Touch-Zustand
        private int zone = -1;
        private float downRawX, downRawY;
        private int startX, startY, startW, startH;
        private boolean moved;
        private int pressedRow = -1, pressedCol = -1;

        GridView(Context c) {
            super(c);
            touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            rowText.setTextAlign(Paint.Align.LEFT);
            rowText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setContentDescription("Healbot grid");
        }

        // --- Zeichnen

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            // Fläche: im Edit-Modus leicht abgedunkelt, im Lock-Modus kaum sichtbar
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(editMode ? 0x33121317 : 0x0D121317);
            canvas.drawRect(0, 0, w, h, fill);

            // Spaltenfarben: sehr transparent, damit die HP-Balken dahinter sichtbar bleiben
            for (int c = 0; c < cols; c++) {
                int tint = HealbotGridLayout.columnTint(columnColor(c));
                if (tint == 0) continue;
                fill.setColor(tint);
                canvas.drawRect(HealbotGridLayout.lineAt(c, w, cols), 0,
                        HealbotGridLayout.lineAt(c + 1, w, cols), h, fill);
            }

            // Gedrückte / laufende / fehlgeschlagene Zelle
            drawCellHighlight(canvas, pressedRow, pressedCol, 0x73E3B341);
            drawCellHighlight(canvas, activeRow, activeCol, 0x99E3B341);
            if (flashRow >= 0) {
                drawCellHighlight(canvas, flashRow, flashCol, flashError ? 0xB3FF6B5E : 0x99E3B341);
            }

            // Linien zwischen Reihen und Spalten (kräftig, damit die Fertigkeiten gut erkennbar sind)
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(host.dp(1.5f));
            line.setColor(editMode ? 0xE6E3B341 : 0xB3E3B341);
            for (int r = 1; r < rows; r++) {
                float y = HealbotGridLayout.lineAt(r, h, rows);
                canvas.drawLine(0, y, w, y, line);
            }
            line.setColor(editMode ? 0xB3FFFFFF : 0x8CE3B341);
            for (int c = 1; c < cols; c++) {
                float x = HealbotGridLayout.lineAt(c, w, cols);
                canvas.drawLine(x, 0, x, h, line);
            }

            // Rahmen
            line.setStrokeWidth(host.dp(2));
            line.setColor(editMode ? HubTheme.ACCENT : 0xE6E3B341);
            float inset = line.getStrokeWidth() / 2f;
            canvas.drawRect(inset, inset, w - inset, h - inset, line);

            drawKeyLabels(canvas, w, h);
            if (editMode) {
                drawRowKeyLabels(canvas, h);
                drawHandles(canvas, w, h);
            }
        }

        private void drawCellHighlight(Canvas canvas, int row, int col, int color) {
            if (row < 0 || col < 0 || row >= rows || col >= cols) return;
            int w = getWidth(), h = getHeight();
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
            canvas.drawRect(HealbotGridLayout.lineAt(col, w, cols), HealbotGridLayout.lineAt(row, h, rows),
                    HealbotGridLayout.lineAt(col + 1, w, cols), HealbotGridLayout.lineAt(row + 1, h, rows),
                    fill);
        }

        /** Tastenname in jeder Zelle (nur wenn die Zellen groß genug sind). */
        private void drawKeyLabels(Canvas canvas, int w, int h) {
            float cellW = (float) w / cols, cellH = (float) h / rows;
            float size = Math.min(cellH * 0.45f, host.dp(12));
            if (size < host.dp(7)) return;
            text.setTextSize(size);
            text.setColor(editMode ? 0xFFF5F3EE : 0xF2FFE08A);
            // Dunkler Schatten: Beschriftung bleibt auf hellem Spielhintergrund lesbar
            text.setShadowLayer(host.dp(2), 0, host.dp(0.5f), 0xE6000000);
            Paint.FontMetrics fm = text.getFontMetrics();
            float baseline = -(fm.ascent + fm.descent) / 2f;
            for (int c = 0; c < cols; c++) {
                String label = keyLabel(c);
                if (text.measureText(label) > cellW - host.dp(4)) continue;
                float cx = (c + 0.5f) * cellW;
                for (int r = 0; r < rows; r++) {
                    // Auswahltaste der Reihe (Edit-Modus, links) nicht überdecken
                    if (editMode && c == 0 && cols > 1) continue;
                    canvas.drawText(label, cx, HealbotGridLayout.rowCenterY(r, h, rows) + baseline, text);
                }
            }
        }

        /** Edit-Modus: Auswahltaste je Reihe am linken Rand ("–" wenn leer, "?" wenn ungültig). */
        private void drawRowKeyLabels(Canvas canvas, int h) {
            float cellH = (float) h / rows;
            float size = Math.min(cellH * 0.45f, host.dp(11));
            if (size < host.dp(7)) return;
            rowText.setTextSize(size);
            Paint.FontMetrics fm = rowText.getFontMetrics();
            float baseline = -(fm.ascent + fm.descent) / 2f;
            for (int r = 0; r < rows; r++) {
                String t = rowKeyText(r);
                KeyNames.Result k = KeyNames.parse(t);
                boolean ok = !t.isEmpty() && k.isValid();
                rowText.setColor(ok ? HubTheme.ACCENT : HubTheme.ERROR);
                String label = t.isEmpty() ? "–" : ok ? k.label : "?";
                canvas.drawText(label, host.dp(4), HealbotGridLayout.rowCenterY(r, h, rows) + baseline, rowText);
            }
        }

        private void drawHandles(Canvas canvas, int w, int h) {
            fill.setStyle(Paint.Style.FILL);

            // Ecke unten rechts: Breite + Höhe
            float corner = cornerSize(w, h);
            fill.setColor(HubTheme.ACCENT);
            path.reset();
            path.moveTo(w, h - corner);
            path.lineTo(w, h);
            path.lineTo(w - corner, h);
            path.close();
            canvas.drawPath(path, fill);

            // Griffe an der rechten und unteren Kante
            float grip = host.dp(4);
            float len = Math.min(host.dp(24), Math.min(w, h) / 3f);
            fill.setColor(0xE6E3B341);
            rect.set(w - grip, h / 2f - len / 2f, w, h / 2f + len / 2f);
            canvas.drawRoundRect(rect, grip / 2f, grip / 2f, fill);
            rect.set(w / 2f - len / 2f, h - grip, w / 2f + len / 2f, h);
            canvas.drawRoundRect(rect, grip / 2f, grip / 2f, fill);

            // Verschieben: Punkte-Griff oben in der Mitte
            fill.setColor(0xCCF5F3EE);
            float dot = host.dp(1.5f), gap = host.dp(5);
            float gy = Math.min(host.dp(6), h / 6f);
            for (int i = -1; i <= 1; i++) {
                canvas.drawCircle(w / 2f + i * gap, gy, dot, fill);
                canvas.drawCircle(w / 2f + i * gap, gy + gap * 0.8f, dot, fill);
            }

            // Schloss oben rechts: fixieren
            float size = lockSize(w, h);
            float cx = w - size / 2f, cy = size / 2f;
            fill.setColor(HubTheme.ACCENT);
            canvas.drawCircle(cx, cy, size / 2f - host.dp(2), fill);
            float bw = size * 0.36f, bh = size * 0.26f;
            fill.setColor(HubTheme.ON_ACCENT);
            rect.set(cx - bw / 2f, cy - bh * 0.15f, cx + bw / 2f, cy + bh * 0.85f);
            canvas.drawRoundRect(rect, host.dp(1.5f), host.dp(1.5f), fill);
            marker.setStyle(Paint.Style.STROKE);
            marker.setStrokeWidth(Math.max(1f, size * 0.07f));
            marker.setColor(HubTheme.ON_ACCENT);
            float sr = bw * 0.32f;
            rect.set(cx - sr, cy - bh * 0.15f - sr * 1.6f, cx + sr, cy - bh * 0.15f + sr * 0.4f);
            canvas.drawArc(rect, 180, 180, false, marker);
        }

        private float lockSize(int w, int h) {
            return Math.min(host.dp(LOCK_BUTTON_DP), Math.min(w / 3f, h / 2f));
        }

        private float cornerSize(int w, int h) {
            return Math.min(host.dp(CORNER_DP), Math.min(w / 3f, h / 2f));
        }

        // --- Touch

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            return editMode ? onEditTouch(e) : onLockTouch(e);
        }

        /** Lock-Modus: erster Finger wählt die Zelle, beim Loslassen wird ausgelöst. */
        private boolean onLockTouch(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressedRow = -1;
                    pressedCol = -1;
                    if (busy) return true; // Sequenz läuft: Eingabe schlucken
                    pressedRow = HealbotGridLayout.rowAt(e.getY(), getHeight(), rows);
                    pressedCol = HealbotGridLayout.colAt(e.getX(), getWidth(), cols);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP: {
                    int r = pressedRow, c = pressedCol;
                    pressedRow = -1;
                    pressedCol = -1;
                    invalidate();
                    // Erst beim Loslassen auslösen
                    if (r >= 0 && c >= 0 && !busy) onCellTapped(r, c);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    pressedRow = -1;
                    pressedCol = -1;
                    invalidate();
                    return true;
                default:
                    return true; // weitere Finger ignorieren
            }
        }

        /** Edit-Modus: verschieben, Größe ändern, Schloss. */
        private boolean onEditTouch(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    zone = zoneAt(e.getX(), e.getY());
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = params.x;
                    startY = params.y;
                    startW = params.width;
                    startH = params.height;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int dx = Math.round(e.getRawX() - downRawX);
                    int dy = Math.round(e.getRawY() - downRawY);
                    if (!moved && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) moved = true;
                    if (!moved || zone == ZONE_LOCK) return true;
                    int[] s = screenSize();
                    int[] r;
                    switch (zone) {
                        case ZONE_RESIZE_BOTH:
                            r = HealbotGridLayout.resizeRect(startX, startY, startW + dx, startH + dy,
                                    minWidth(), minHeight(), s[0], s[1]);
                            break;
                        case ZONE_RESIZE_W:
                            r = HealbotGridLayout.resizeRect(startX, startY, startW + dx, startH,
                                    minWidth(), minHeight(), s[0], s[1]);
                            break;
                        case ZONE_RESIZE_H:
                            r = HealbotGridLayout.resizeRect(startX, startY, startW, startH + dy,
                                    minWidth(), minHeight(), s[0], s[1]);
                            break;
                        default:
                            r = HealbotGridLayout.fitRect(startX + dx, startY + dy, startW, startH,
                                    minWidth(), minHeight(), s[0], s[1]);
                            break;
                    }
                    setRect(r);
                    safeUpdate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (zone == ZONE_LOCK && !moved) {
                        setEditMode(false);
                        host.onGridChanged();
                    } else if (moved) {
                        saveRect();
                    }
                    zone = -1;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (moved) saveRect();
                    zone = -1;
                    return true;
                default:
                    return true;
            }
        }

        private int zoneAt(float x, float y) {
            int w = getWidth(), h = getHeight();
            float lock = lockSize(w, h);
            if (x >= w - lock && y <= lock) return ZONE_LOCK;
            float corner = Math.max(cornerSize(w, h), host.dp(20));
            if (x >= w - corner && y >= h - corner) return ZONE_RESIZE_BOTH;
            if (x >= w - Math.min(host.dp(EDGE_DP), w / 4f)) return ZONE_RESIZE_W;
            if (y >= h - Math.min(host.dp(EDGE_DP), h / 4f)) return ZONE_RESIZE_H;
            return ZONE_MOVE;
        }
    }

    /** Augen-Button über dem Raster: Tipp blendet das Raster im Spiel ein bzw. aus. */
    private final class ToggleView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final HubIcons.Icon eyeOn = HubIcons.eye();
        private final HubIcons.Icon eyeOff = HubIcons.eyeOff();
        private boolean pressed;

        ToggleView(Context c) {
            super(c);
            setClickable(true);
            setOnClickListener(v -> setActive(!active));
            refresh();
        }

        void refresh() {
            setContentDescription(active ? "Hide healbot grid" : "Show healbot grid");
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = true;
                    invalidate();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pressed = false;
                    invalidate();
                    break;
                default:
                    break;
            }
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - host.dp(2);

            // Dunkle Glasfläche, an: goldener Rand, aus: gedämpft
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(pressed ? 0xE6121317 : active ? 0xB3121317 : 0x80121317);
            canvas.drawCircle(cx, cy, r, fill);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(host.dp(1.5f));
            fill.setColor(active ? HubTheme.ACCENT : HubTheme.HAIRLINE);
            canvas.drawCircle(cx, cy, r, fill);

            HubIcons.Icon icon = active ? eyeOn : eyeOff;
            icon.setTint(active ? HubTheme.ACCENT : HubTheme.TEXT_SECONDARY);
            int half = Math.min(host.dp(TOGGLE_ICON_DP), Math.round(r * 2 * 0.7f)) / 2;
            icon.setBounds(Math.round(cx) - half, Math.round(cy) - half,
                    Math.round(cx) + half, Math.round(cy) + half);
            icon.draw(canvas);
        }
    }
}
