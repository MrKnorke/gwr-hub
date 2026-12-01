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
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Toast;

/**
 * Geteilter Button über dem Spiel: zwei Hälften, jede drückt eine eigene Taste (über
 * {@link KeySender}). Zwei Formen:
 * <ul>
 *   <li>{@link #compass}: großer runder Button (für den Kompass), waagerecht geteilt in obere
 *       und untere Hälfte; Größe ändert sich nur gleichmäßig (bleibt rund).</li>
 *   <li>{@link #leftRight}: Rechteck, senkrecht geteilt in linke und rechte Hälfte; Breite und
 *       Höhe frei.</li>
 * </ul>
 *
 * <p><b>Lock-Modus:</b> vollständig durchsichtig, nur eine dünne, halbtransparente Linie in der
 * Mitte trennt die Hälften. <b>Edit-Modus:</b> Form sichtbar, Ziehen verschiebt, die Ecke unten
 * rechts (beim Rechteck auch die rechte/untere Kante) ändert die Größe, das Schloss oben rechts
 * fixiert den Button.
 */
final class SplitButton {

    interface Host {
        int overlayType();

        int dp(float v);

        /** Einstellungen haben sich geändert (z. B. über das Schloss am Button). */
        void onChanged();
    }

    /** Runder Kompass-Button, obere/untere Hälfte. */
    static SplitButton compass(Context c, WindowManager wm, SharedPreferences prefs,
                               KeySender sender, Host host) {
        return new SplitButton(c, wm, prefs, sender, host, true, "compass",
                "Compass button", "top", "bottom");
    }

    /** Rechteck, linke/rechte Hälfte. */
    static SplitButton leftRight(Context c, WindowManager wm, SharedPreferences prefs,
                                 KeySender sender, Host host) {
        return new SplitButton(c, wm, prefs, sender, host, false, "splitrect",
                "Health button", "left", "right");
    }

    private static final int LOCK_BUTTON_DP = 30;
    private static final int CORNER_DP = 26;
    private static final int EDGE_DP = 16;
    /** Trennlinie im Lock-Modus: dünn und halbtransparent. */
    private static final int DIVIDER_COLOR = 0x80FFFFFF;
    private static final float DIVIDER_DP = 1f;

    private static final String TAG = "GWRHub.SplitButton";

    private final Context context;
    private final WindowManager windowManager;
    private final SharedPreferences prefs;
    private final KeySender sender;
    private final Host host;

    /** true = Kreis, oben/unten geteilt; false = Rechteck, links/rechts geteilt. */
    private final boolean round;
    private final String title;
    private final String[] halfNames;

    private final String keyEnabled;
    private final String keyEdit;
    private final String[] keyHalf;
    /** Position/Größe je Ausrichtung: Schlüssel + "_port" / "_land". */
    private final String keyX, keyY, keyW, keyH;

    private boolean enabled;
    private boolean editMode;
    private final String[] keys = new String[2];

    /** Sichtbar, solange das Hub-Popup zu ist (Tasten gingen sonst ans Popup). */
    private boolean visible;
    private boolean keysEnabled = true;
    private boolean keysInPortrait = true;
    private ButtonView view;
    private WindowManager.LayoutParams params;

    private SplitButton(Context context, WindowManager windowManager, SharedPreferences prefs,
                        KeySender sender, Host host, boolean round, String prefix, String title,
                        String firstName, String secondName) {
        this.context = context;
        this.windowManager = windowManager;
        this.prefs = prefs;
        this.sender = sender;
        this.host = host;
        this.round = round;
        this.title = title;
        this.halfNames = new String[]{firstName, secondName};
        keyEnabled = prefix + "_enabled";
        keyEdit = prefix + "_edit";
        keyHalf = new String[]{prefix + "_key_" + firstName, prefix + "_key_" + secondName};
        keyX = prefix + "_x";
        keyY = prefix + "_y";
        // Rund: ein Durchmesser ("_size"); Rechteck: Breite und Höhe
        keyW = prefix + (round ? "_size" : "_w");
        keyH = prefix + "_h";

        enabled = prefs.getBoolean(keyEnabled, false);
        // Neu eingeschaltet zuerst im Edit-Modus, damit man ihn ausrichtet
        editMode = prefs.getBoolean(keyEdit, true);
        keys[0] = prefs.getString(keyHalf[0], "");
        keys[1] = prefs.getString(keyHalf[1], "");
    }

    // ------------------------------------------------------------------ öffentliche API

    boolean isRound() {
        return round;
    }

    /** Name der Hälfte für Texte: "top"/"bottom" bzw. "left"/"right". */
    String halfName(int half) {
        return halfNames[half == SplitButtonLayout.HALF_FIRST ? 0 : 1];
    }

    boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean on) {
        if (enabled == on) return;
        enabled = on;
        prefs.edit().putBoolean(keyEnabled, on).apply();
        updateAttached();
    }

    boolean isEditMode() {
        return editMode;
    }

    void setEditMode(boolean on) {
        if (editMode == on) return;
        editMode = on;
        prefs.edit().putBoolean(keyEdit, on).apply();
        if (view != null) view.invalidate();
    }

    /** Eingegebene Taste der Hälfte ({@link SplitButtonLayout#HALF_FIRST} / HALF_SECOND). */
    String keyText(int half) {
        return keys[half == SplitButtonLayout.HALF_FIRST ? 0 : 1];
    }

    /**
     * Setzt die Taste der Hälfte (Namen wie im Keys-Tab, {@link KeyNames}).
     *
     * @return Fehlermeldung oder null; ungültige Eingaben werden trotzdem gespeichert, damit
     *         das Feld beim Tippen nicht springt, lösen aber nichts aus
     */
    String setKeyText(int half, String text) {
        int i = half == SplitButtonLayout.HALF_FIRST ? 0 : 1;
        String t = text == null ? "" : text.trim();
        keys[i] = t;
        prefs.edit().putString(keyHalf[i], t).apply();
        if (view != null) view.invalidate();
        if (t.isEmpty()) return capitalize(halfNames[i]) + " half has no key";
        KeyNames.Result r = KeyNames.parse(t);
        return r.isValid() ? null : r.error;
    }

    void setVisible(boolean show) {
        visible = show;
        updateAttached();
    }

    /** Schalter des Keys-Features übernehmen (wie beim Healbot-Raster). */
    void setKeysFeature(boolean enabled, boolean showInPortrait) {
        keysEnabled = enabled;
        keysInPortrait = showInPortrait;
        updateAttached();
    }

    /** Nach dem Drehen: gespeicherte Position/Größe der neuen Ausrichtung übernehmen. */
    void onConfigurationChanged() {
        if (params != null) {
            loadRect();
            safeUpdate();
        }
        updateAttached();
    }

    void release() {
        removeWindow();
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ Fenster

    private void updateAttached() {
        boolean show = SplitButtonLayout.shouldShow(enabled, visible, keysEnabled,
                keysInPortrait, isLandscape());
        if (!show) {
            removeWindow();
            return;
        }
        if (view == null) createView();
        if (isShown()) return;
        loadRect();
        try {
            windowManager.addView(view, params);
        } catch (Exception e) {
            Log.w(TAG, "Couldn't show " + title, e);
        }
    }

    private boolean isShown() {
        return view != null && (view.getParent() != null || view.isAttachedToWindow());
    }

    private void removeWindow() {
        if (!isShown()) return;
        try {
            windowManager.removeView(view);
        } catch (Exception ignored) {
        }
    }

    private void createView() {
        view = new ButtonView(context);
        params = new WindowManager.LayoutParams(host.dp(100), host.dp(100), host.overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 30) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private void safeUpdate() {
        try {
            if (isShown()) windowManager.updateViewLayout(view, params);
        } catch (Exception ignored) {
        }
    }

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

    private int minW() {
        return host.dp(round ? SplitButtonLayout.ROUND_MIN_DP : SplitButtonLayout.RECT_MIN_W_DP);
    }

    private int minH() {
        return host.dp(round ? SplitButtonLayout.ROUND_MIN_DP : SplitButtonLayout.RECT_MIN_H_DP);
    }

    /** Verschieben bzw. Größe übernehmen, eingepasst in den Bildschirm. */
    private void fit(int x, int y, int w, int h, boolean resize) {
        int[] s = screenSize();
        if (round) {
            int[] r = resize
                    ? SplitButtonLayout.resizeSquare(x, y, w, minW(), s[0], s[1])
                    : SplitButtonLayout.fitSquare(x, y, w, minW(), s[0], s[1]);
            params.x = r[0];
            params.y = r[1];
            params.width = r[2];
            params.height = r[2];
        } else {
            int[] r = resize
                    ? SplitButtonLayout.resizeRect(x, y, w, h, minW(), minH(), s[0], s[1])
                    : SplitButtonLayout.fitRect(x, y, w, h, minW(), minH(), s[0], s[1]);
            params.x = r[0];
            params.y = r[1];
            params.width = r[2];
            params.height = r[3];
        }
    }

    // ------------------------------------------------------------------ Speichern

    private String suffix() {
        return isLandscape() ? "_land" : "_port";
    }

    /** Gespeicherte Position/Größe der aktuellen Ausrichtung, sonst der anderen, sonst Standard. */
    private void loadRect() {
        String own = suffix();
        String other = own.equals("_land") ? "_port" : "_land";
        String s = prefs.contains(keyW + own) ? own : prefs.contains(keyW + other) ? other : null;
        int[] screen = screenSize();
        int x, y, w, h;
        if (s != null) {
            x = prefs.getInt(keyX + s, 0);
            y = prefs.getInt(keyY + s, 0);
            w = prefs.getInt(keyW + s, 0);
            h = round ? w : prefs.getInt(keyH + s, 0);
        } else if (round) {
            // Standard: oben rechts, wo der Kompass meist liegt
            w = h = host.dp(SplitButtonLayout.ROUND_DEFAULT_DP);
            x = screen[0] - w - host.dp(24);
            y = host.dp(24);
        } else {
            // Standard: waagerecht mittig, im unteren Drittel
            w = host.dp(SplitButtonLayout.RECT_DEFAULT_W_DP);
            h = host.dp(SplitButtonLayout.RECT_DEFAULT_H_DP);
            x = (screen[0] - w) / 2;
            y = screen[1] * 2 / 3;
        }
        fit(x, y, w, h, false);
    }

    private void saveRect() {
        if (params == null) return;
        String s = suffix();
        SharedPreferences.Editor e = prefs.edit()
                .putInt(keyX + s, params.x)
                .putInt(keyY + s, params.y)
                .putInt(keyW + s, params.width);
        if (!round) e.putInt(keyH + s, params.height);
        e.apply();
    }

    // ------------------------------------------------------------------ Tasten

    private void onHalfTapped(int half) {
        String text = keyText(half);
        KeyNames.Result r = KeyNames.parse(text);
        if (text.isEmpty() || !r.isValid()) {
            toast(title + ": the " + halfName(half) + " half has no valid key (Keys tab)");
            return;
        }
        if (!sender.canInject()) {
            toast(title + ": key sending needs Shizuku or root (Keys tab)");
            return;
        }
        sender.send(r.keyCodes);
    }

    private void toast(String text) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }

    /** Kurzer Text für den Edit-Modus: erkannter Tastenname, "–" leer, "?" ungültig. */
    private String keyLabel(int half) {
        String t = keyText(half);
        if (t.isEmpty()) return "–";
        KeyNames.Result r = KeyNames.parse(t);
        return r.isValid() ? r.label : "?";
    }

    // ------------------------------------------------------------------ View

    private static final int ZONE_MOVE = 0;
    private static final int ZONE_LOCK = 1;
    private static final int ZONE_RESIZE = 2;
    private static final int ZONE_RESIZE_W = 3;
    private static final int ZONE_RESIZE_H = 4;

    private final class ButtonView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final int touchSlop;

        private int zone = -1;
        private float downRawX, downRawY;
        private int startX, startY, startW, startH;
        private boolean moved;
        private int pressedHalf = -1;

        ButtonView(Context c) {
            super(c);
            touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setContentDescription(title);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f;

            if (editMode) {
                // Form sichtbar, damit man sie ausrichten kann
                fill.setStyle(Paint.Style.FILL);
                fill.setColor(0x33121317);
                line.setStyle(Paint.Style.STROKE);
                line.setStrokeWidth(host.dp(2));
                line.setColor(HubTheme.ACCENT);
                float inset = line.getStrokeWidth() / 2f;
                if (round) {
                    canvas.drawCircle(cx, cy, r, fill);
                    canvas.drawCircle(cx, cy, r - inset, line);
                } else {
                    canvas.drawRect(0, 0, w, h, fill);
                    canvas.drawRect(inset, inset, w - inset, h - inset, line);
                }
            }

            // Trennlinie zwischen den Hälften (im Lock-Modus das Einzige, was man sieht)
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Math.max(1f, host.dp(DIVIDER_DP)));
            line.setColor(editMode ? 0xB3FFFFFF : DIVIDER_COLOR);
            if (round) canvas.drawLine(cx - r, cy, cx + r, cy, line);
            else canvas.drawLine(cx, 0, cx, h, line);

            if (editMode) {
                drawKeyLabels(canvas, w, h, cx, cy, r);
                drawHandles(canvas, w, h);
            }
        }

        private void drawKeyLabels(Canvas canvas, int w, int h, float cx, float cy, float r) {
            float size = round ? Math.min(r * 0.22f, host.dp(14))
                    : Math.min(h * 0.32f, host.dp(14));
            if (size < host.dp(7)) return;
            text.setTextSize(size);
            text.setColor(0xFFF5F3EE);
            text.setShadowLayer(host.dp(2), 0, host.dp(0.5f), 0xE6000000);
            Paint.FontMetrics fm = text.getFontMetrics();
            float baseline = -(fm.ascent + fm.descent) / 2f;
            String first = keyLabel(SplitButtonLayout.HALF_FIRST);
            String second = keyLabel(SplitButtonLayout.HALF_SECOND);
            if (round) {
                canvas.drawText("▲ " + first, cx, cy - r / 2f + baseline, text);
                canvas.drawText("▼ " + second, cx, cy + r / 2f + baseline, text);
            } else {
                canvas.drawText("◀ " + first, w / 4f, cy + baseline, text);
                canvas.drawText(second + " ▶", w * 3 / 4f, cy + baseline, text);
            }
        }

        private void drawHandles(Canvas canvas, int w, int h) {
            fill.setStyle(Paint.Style.FILL);

            // Ecke unten rechts: Größe
            float corner = cornerSize(w, h);
            fill.setColor(HubTheme.ACCENT);
            path.reset();
            path.moveTo(w, h - corner);
            path.lineTo(w, h);
            path.lineTo(w - corner, h);
            path.close();
            canvas.drawPath(path, fill);

            if (!round) {
                // Griffe an der rechten und unteren Kante
                float grip = host.dp(4);
                float len = Math.min(host.dp(24), Math.min(w, h) / 3f);
                fill.setColor(0xE6E3B341);
                rect.set(w - grip, h / 2f - len / 2f, w, h / 2f + len / 2f);
                canvas.drawRoundRect(rect, grip / 2f, grip / 2f, fill);
                rect.set(w / 4f - len / 2f, h - grip, w / 4f + len / 2f, h);
                canvas.drawRoundRect(rect, grip / 2f, grip / 2f, fill);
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

        /** Schloss und Größen-Ecke dürfen sich beim flachen Rechteck nicht überlappen. */
        private float lockSize(int w, int h) {
            return Math.min(host.dp(LOCK_BUTTON_DP), round ? Math.min(w, h) / 3f
                    : Math.min(w / 4f, h / 2f));
        }

        private float cornerSize(int w, int h) {
            return Math.min(host.dp(CORNER_DP), round ? Math.min(w, h) / 3f
                    : Math.min(w / 4f, h / 2f));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            return editMode ? onEditTouch(e) : onLockTouch(e);
        }

        /** Lock-Modus: Hälfte beim Aufsetzen merken, beim Loslassen die Taste drücken. */
        private boolean onLockTouch(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressedHalf = round ? SplitButtonLayout.halfAt(e.getY(), getHeight())
                            : SplitButtonLayout.halfAt(e.getX(), getWidth());
                    return true;
                case MotionEvent.ACTION_UP: {
                    int half = pressedHalf;
                    pressedHalf = -1;
                    if (half >= 0) onHalfTapped(half);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    pressedHalf = -1;
                    return true;
                default:
                    return true;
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
                    switch (zone) {
                        case ZONE_RESIZE:
                            if (round) {
                                int d = Math.max(dx, dy);
                                fit(startX, startY, startW + d, startH + d, true);
                            } else {
                                fit(startX, startY, startW + dx, startH + dy, true);
                            }
                            break;
                        case ZONE_RESIZE_W:
                            fit(startX, startY, startW + dx, startH, true);
                            break;
                        case ZONE_RESIZE_H:
                            fit(startX, startY, startW, startH + dy, true);
                            break;
                        default:
                            fit(startX + dx, startY + dy, startW, startH, false);
                            break;
                    }
                    safeUpdate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (zone == ZONE_LOCK && !moved) {
                        setEditMode(false);
                        host.onChanged();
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
            float corner = Math.max(cornerSize(w, h), Math.min(host.dp(20), h / 2f));
            if (x >= w - corner && y >= h - corner) return ZONE_RESIZE;
            if (!round) {
                if (x >= w - Math.min(host.dp(EDGE_DP), w / 4f)) return ZONE_RESIZE_W;
                if (y >= h - Math.min(host.dp(EDGE_DP), h / 4f)) return ZONE_RESIZE_H;
            }
            return ZONE_MOVE;
        }
    }
}
