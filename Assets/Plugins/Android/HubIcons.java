package com.gwrhub.overlay;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Schlichte Linien-Icons (24er-Raster, 2er-Strich, runde Enden) statt Unicode-Zeichen:
 * ←, ⏱, ▶ usw. werden je nach Gerät unterschiedlich oder als bunte Emojis gezeichnet.
 * Farbe über {@link #setTint(int)} / {@link #setTintList(ColorStateList)}.
 */
final class HubIcons {
    private HubIcons() {}

    static Icon back() {
        Path p = new Path();
        p.moveTo(19f, 12f); p.lineTo(5f, 12f);
        p.moveTo(11f, 6f); p.lineTo(5f, 12f); p.lineTo(11f, 18f);
        return new Icon(p, false);
    }

    static Icon forward() {
        Path p = new Path();
        p.moveTo(5f, 12f); p.lineTo(19f, 12f);
        p.moveTo(13f, 6f); p.lineTo(19f, 12f); p.lineTo(13f, 18f);
        return new Icon(p, false);
    }

    static Icon reload() {
        Path p = new Path();
        // Kreisbogen im Uhrzeigersinn von -30° bis 270° (oben), Lücke oben rechts
        p.arcTo(new RectF(5f, 5f, 19f, 19f), -30f, 300f, true);
        // Pfeilspitze am Ende (oben), Laufrichtung dort nach rechts
        p.moveTo(9.5f, 2.5f); p.lineTo(12.2f, 5f); p.lineTo(9.5f, 7.5f);
        return new Icon(p, false);
    }

    static Icon home() {
        Path p = new Path();
        p.moveTo(3.5f, 11f); p.lineTo(12f, 4f); p.lineTo(20.5f, 11f);
        p.moveTo(6f, 9.5f); p.lineTo(6f, 20f); p.lineTo(18f, 20f); p.lineTo(18f, 9.5f);
        p.moveTo(10f, 20f); p.lineTo(10f, 14.5f); p.lineTo(14f, 14.5f); p.lineTo(14f, 20f);
        return new Icon(p, false);
    }

    static Icon external() {
        Path p = new Path();
        p.moveTo(18f, 13.5f); p.lineTo(18f, 19f); p.lineTo(5f, 19f); p.lineTo(5f, 6f);
        p.lineTo(10.5f, 6f);
        p.moveTo(14f, 4f); p.lineTo(20f, 4f); p.lineTo(20f, 10f);
        p.moveTo(20f, 4f); p.lineTo(11f, 13f);
        return new Icon(p, false);
    }

    static Icon timer() {
        Path p = new Path();
        p.addCircle(12f, 13.5f, 7.5f, Path.Direction.CW);
        p.moveTo(12f, 13.5f); p.lineTo(12f, 9.5f);
        p.moveTo(9.5f, 3f); p.lineTo(14.5f, 3f);
        p.moveTo(12f, 3f); p.lineTo(12f, 6f);
        p.moveTo(18.5f, 6.5f); p.lineTo(19.8f, 5.2f);
        return new Icon(p, false);
    }

    static Icon minimize() {
        Path p = new Path();
        p.moveTo(6f, 12f); p.lineTo(18f, 12f);
        return new Icon(p, false);
    }

    static Icon close() {
        Path p = new Path();
        p.moveTo(6.5f, 6.5f); p.lineTo(17.5f, 17.5f);
        p.moveTo(17.5f, 6.5f); p.lineTo(6.5f, 17.5f);
        return new Icon(p, false);
    }

    static Icon plus() {
        Path p = new Path();
        p.moveTo(12f, 5f); p.lineTo(12f, 19f);
        p.moveTo(5f, 12f); p.lineTo(19f, 12f);
        return new Icon(p, false);
    }

    /** Vier Ecken: zurück in den Hub (Mini-Player). */
    static Icon expand() {
        Path p = new Path();
        p.moveTo(4f, 9f); p.lineTo(4f, 4f); p.lineTo(9f, 4f);
        p.moveTo(15f, 4f); p.lineTo(20f, 4f); p.lineTo(20f, 9f);
        p.moveTo(20f, 15f); p.lineTo(20f, 20f); p.lineTo(15f, 20f);
        p.moveTo(9f, 20f); p.lineTo(4f, 20f); p.lineTo(4f, 15f);
        return new Icon(p, false);
    }

    static Icon play() {
        Path p = new Path();
        p.moveTo(8f, 5.5f); p.lineTo(18.5f, 12f); p.lineTo(8f, 18.5f); p.close();
        return new Icon(p, true);
    }

    static Icon pause() {
        Path p = new Path();
        p.addRoundRect(new RectF(6.5f, 5.5f, 10f, 18.5f), 1f, 1f, Path.Direction.CW);
        p.addRoundRect(new RectF(14f, 5.5f, 17.5f, 18.5f), 1f, 1f, Path.Direction.CW);
        return new Icon(p, true);
    }

    static Icon stop() {
        Path p = new Path();
        p.addRoundRect(new RectF(6.5f, 6.5f, 17.5f, 17.5f), 2f, 2f, Path.Direction.CW);
        return new Icon(p, true);
    }

    /** Zahnrad, gefüllt, mit Loch in der Mitte. */
    static Icon gear() {
        Path p = new Path();
        p.setFillType(Path.FillType.EVEN_ODD);
        final int teeth = 8;
        final float cx = 12f, cy = 12f, outer = 10f, inner = 7.4f;
        final double seg = Math.PI / teeth;
        for (int i = 0; i < teeth * 2; i++) {
            float r = i % 2 == 0 ? outer : inner;
            double taper = i % 2 == 0 ? seg * 0.14 : -seg * 0.14;
            double a0 = i * seg - seg / 2 + taper;
            double a1 = i * seg + seg / 2 - taper;
            float x0 = cx + (float) (r * Math.cos(a0)), y0 = cy + (float) (r * Math.sin(a0));
            float x1 = cx + (float) (r * Math.cos(a1)), y1 = cy + (float) (r * Math.sin(a1));
            if (i == 0) p.moveTo(x0, y0);
            else p.lineTo(x0, y0);
            p.lineTo(x1, y1);
        }
        p.close();
        p.addCircle(cx, cy, 3.2f, Path.Direction.CW);
        return new Icon(p, true);
    }

    /** Auge: Healbot-Raster ist an. */
    static Icon eye() {
        return new Icon(eyePath(), false);
    }

    /** Durchgestrichenes Auge: Healbot-Raster ist aus. */
    static Icon eyeOff() {
        Path p = eyePath();
        p.moveTo(4f, 4f); p.lineTo(20f, 20f);
        return new Icon(p, false);
    }

    private static Path eyePath() {
        Path p = new Path();
        p.moveTo(2.5f, 12f);
        p.quadTo(12f, 2f, 21.5f, 12f);
        p.quadTo(12f, 22f, 2.5f, 12f);
        p.close();
        p.addCircle(12f, 12f, 3f, Path.Direction.CW);
        return p;
    }

    /** Kleines Play-Dreieck für den YouTube-Tab. */
    static Icon playSmall() {
        Path p = new Path();
        p.moveTo(6f, 3f); p.lineTo(20f, 12f); p.lineTo(6f, 21f); p.close();
        return new Icon(p, true);
    }

    /** Ein Pfad im 24 × 24-Raster, auf die Bounds skaliert. */
    static final class Icon extends Drawable {
        private static final float VIEWPORT = 24f;
        private final Path path;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ColorStateList tint;
        private int size = -1;

        Icon(Path path, boolean filled) {
            this.path = path;
            paint.setColor(HubTheme.TEXT);
            paint.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeWidth(2f); // in Raster-Einheiten, wird mitskaliert
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        /** Eigengröße in Pixeln (für ImageView/Compound-Drawables). */
        Icon sized(int px) {
            size = px;
            setBounds(0, 0, px, px);
            return this;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            if (b.isEmpty()) return;
            float s = Math.min(b.width(), b.height()) / VIEWPORT;
            int save = canvas.save();
            canvas.translate(b.exactCenterX() - VIEWPORT * s / 2f, b.exactCenterY() - VIEWPORT * s / 2f);
            canvas.scale(s, s);
            canvas.drawPath(path, paint);
            canvas.restoreToCount(save);
        }

        @Override
        public void setTint(int color) {
            tint = null;
            paint.setColor(color);
            invalidateSelf();
        }

        @Override
        public void setTintList(ColorStateList list) {
            tint = list;
            if (list != null) paint.setColor(list.getColorForState(getState(), list.getDefaultColor()));
            invalidateSelf();
        }

        @Override
        public boolean isStateful() {
            return tint != null && tint.isStateful();
        }

        @Override
        protected boolean onStateChange(int[] state) {
            if (tint == null) return false;
            int c = tint.getColorForState(state, tint.getDefaultColor());
            if (c == paint.getColor()) return false;
            paint.setColor(c);
            return true;
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
