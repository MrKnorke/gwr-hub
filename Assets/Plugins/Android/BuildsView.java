package com.gwrhub.overlay;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Builds-Tab: zeigt die Builds, die GWR Tools am PC in einen Ordner (Google Drive) kopiert hat,
 * ordnerweise. Ein Tipp auf einen Ordner öffnet ihn, ein Tipp auf einen Build zeigt Attribute und
 * Skills. Der Ordner wird einmal über den Android-Ordnerdialog gewählt; gelesen wird nur.
 *
 * <p>Alle Zugriffe auf den Ordner laufen im Hintergrund, die Ansicht wird im UI-Thread aktualisiert.
 */
final class BuildsView extends LinearLayout {

    /** Gespeicherter Ordner (Tree-URI). */
    static final String KEY_TREE_URI = "builds_tree_uri";

    /** Was die Ansicht vom Service braucht. */
    interface Host {
        /** Öffnet den Ordnerdialog (der Service minimiert dazu das Popup). */
        void pickBuildFolder();
    }

    private static final class Crumb {
        final String docId;
        final String name;

        Crumb(String docId, String name) {
            this.docId = docId;
            this.name = name;
        }
    }

    /** Eine Zeile der Liste: Ordner oder Build. */
    private static final class Row {
        final BuildSource.Entry entry;
        BuildSource.Meta meta;
        SkillTemplate template;
        String code = "";
        boolean loaded;
        TextView tile;
        TextView sub;

        Row(BuildSource.Entry entry) {
            this.entry = entry;
        }
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final SkillIcons icons;
    private final float density;

    private final TextView upButton;
    private final TextView pathLabel;
    private final TextView refreshButton;
    private final TextView folderButton;
    private final FrameLayout content;
    private final ScrollView listScroll;
    private final LinearLayout listBox;
    private final ScrollView detailScroll;
    private final LinearLayout detailBox;
    private final LinearLayout messageBox;

    private final ArrayList<Crumb> stack = new ArrayList<>();
    private Uri tree;
    private int generation;
    private boolean detailOpen;
    private String detailTitle = "";
    private boolean started;

    private static final int COLOR_GOLD = HubTheme.ACCENT;
    private static final Typeface FONT_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    BuildsView(Context context, SharedPreferences prefs, Host host) {
        super(context);
        this.ctx = context;
        this.prefs = prefs;
        this.host = host;
        this.density = context.getResources().getDisplayMetrics().density;
        this.icons = new SkillIcons(context);

        setOrientation(VERTICAL);
        setBackgroundColor(HubTheme.CONTENT_PANEL);

        // --- Leiste: zurück, Pfad, neu laden, Ordner wechseln
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        upButton = barButton("‹", 24);
        upButton.setOnClickListener(v -> goUp());
        bar.addView(upButton, new LayoutParams(dp(HubTheme.TOUCH), dp(HubTheme.TOUCH)));

        pathLabel = text("", 14, HubTheme.TEXT, FONT_MEDIUM);
        pathLabel.setSingleLine(true);
        pathLabel.setEllipsize(TextUtils.TruncateAt.START);
        bar.addView(pathLabel, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        refreshButton = barButton("↻", 20);
        refreshButton.setOnClickListener(v -> reload());
        bar.addView(refreshButton, new LayoutParams(dp(HubTheme.TOUCH), dp(HubTheme.TOUCH)));

        folderButton = barButton("Folder", 13);
        folderButton.setOnClickListener(v -> host.pickBuildFolder());
        bar.addView(folderButton, new LayoutParams(dp(64), dp(HubTheme.TOUCH)));

        addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));
        addView(divider(), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        content = new FrameLayout(ctx);
        addView(content, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listBox = new LinearLayout(ctx);
        listBox.setOrientation(VERTICAL);
        listBox.setPadding(dp(HubTheme.SPACE_M), dp(HubTheme.SPACE_S), dp(HubTheme.SPACE_M),
                dp(HubTheme.SPACE_L));
        listScroll = new ScrollView(ctx);
        listScroll.addView(listBox, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(listScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        detailBox = new LinearLayout(ctx);
        detailBox.setOrientation(VERTICAL);
        detailBox.setPadding(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_M), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_XL));
        detailScroll = new ScrollView(ctx);
        detailScroll.addView(detailBox, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        detailScroll.setVisibility(GONE);
        content.addView(detailScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        messageBox = new LinearLayout(ctx);
        messageBox.setOrientation(VERTICAL);
        messageBox.setGravity(Gravity.CENTER);
        messageBox.setPadding(dp(HubTheme.SPACE_XL), dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_XL),
                dp(HubTheme.SPACE_L));
        messageBox.setVisibility(GONE);
        content.addView(messageBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        updateBar();
    }

    // ------------------------------------------------------------------ Lebenszyklus

    /** Der Tab wird sichtbar: beim ersten Mal den Ordner lesen bzw. die Auswahl anbieten. */
    void onShown() {
        if (started) return;
        started = true;
        openSavedFolder();
    }

    /** Der Nutzer hat im Ordnerdialog einen Ordner gewählt. */
    void onFolderPicked() {
        started = true;
        openSavedFolder();
    }

    void destroy() {
        generation++;
        io.shutdownNow();
        icons.shutdown();
    }

    // ------------------------------------------------------------------ Navigation

    private void openSavedFolder() {
        String saved = prefs.getString(KEY_TREE_URI, null);
        stack.clear();
        detailOpen = false;
        if (saved == null) {
            tree = null;
            showSetup(null);
            return;
        }
        tree = Uri.parse(saved);
        stack.add(new Crumb(BuildSource.rootDocId(tree), "Builds"));
        loadFolder();
    }

    private void reload() {
        if (tree == null) {
            host.pickBuildFolder();
            return;
        }
        if (detailOpen) closeDetail();
        loadFolder();
    }

    private void goUp() {
        if (detailOpen) {
            closeDetail();
        } else if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            loadFolder();
        }
    }

    private void openFolder(BuildSource.Entry dir) {
        stack.add(new Crumb(dir.docId, dir.name));
        loadFolder();
    }

    // ------------------------------------------------------------------ Laden

    private void loadFolder() {
        if (tree == null || stack.isEmpty()) return;
        final int gen = ++generation;
        final Uri treeUri = tree;
        final String docId = stack.get(stack.size() - 1).docId;
        detailOpen = false;
        showMessageOnly("Loading…", null);
        updateBar();
        io.execute(() -> {
            try {
                List<BuildSource.Entry> entries = BuildSource.list(ctx.getContentResolver(), treeUri, docId);
                String metaId = BuildSource.findMetaDocId(ctx.getContentResolver(), treeUri, docId);
                String metaJson = null;
                if (metaId != null) {
                    try {
                        metaJson = BuildSource.readText(ctx.getContentResolver(), treeUri, metaId);
                    } catch (Exception ignored) {
                        // ohne Zusatzinfos weiter
                    }
                }
                final Map<String, BuildSource.Meta> meta = BuildSource.parseMeta(metaJson);
                ui.post(() -> {
                    if (gen != generation) return;
                    List<Row> rows = renderList(entries, meta);
                    startReading(rows, treeUri, gen);
                });
            } catch (SecurityException e) {
                ui.post(() -> {
                    if (gen == generation) showSetup("Access to the folder was lost. Please choose it again.");
                });
            } catch (Exception e) {
                ui.post(() -> {
                    if (gen == generation) showSetup("Could not read the folder. Check that it is still available.");
                });
            }
        });
    }

    /** Liest die Build-Dateien nacheinander und trägt Berufe und Name in die Zeilen ein. */
    private void startReading(final List<Row> rows, final Uri treeUri, final int gen) {
        io.execute(() -> {
            for (final Row row : rows) {
                if (gen != generation) return;
                if (row.entry.dir) continue;
                String text = "";
                try {
                    text = BuildSource.readText(ctx.getContentResolver(), treeUri, row.entry.docId);
                } catch (Exception ignored) {
                    // Zeile bleibt ohne Beruf
                }
                final String code = SkillTemplate.extractCode(text);
                final SkillTemplate t = SkillTemplate.parse(code);
                ui.post(() -> {
                    if (gen != generation) return;
                    row.code = code;
                    row.template = t;
                    row.loaded = true;
                    applyRow(row);
                });
            }
        });
    }

    // ------------------------------------------------------------------ Liste

    private List<Row> renderList(List<BuildSource.Entry> entries, Map<String, BuildSource.Meta> meta) {
        listBox.removeAllViews();
        List<Row> rows = new ArrayList<>();
        for (BuildSource.Entry e : entries) {
            Row row = new Row(e);
            row.meta = meta.get(e.name);
            rows.add(row);
            listBox.addView(buildRowView(row));
        }
        if (rows.isEmpty()) {
            showMessageOnly("This folder is empty.", null);
        } else {
            messageBox.setVisibility(GONE);
            detailScroll.setVisibility(GONE);
            listScroll.setVisibility(VISIBLE);
            listScroll.scrollTo(0, 0);
        }
        updateBar();
        return rows;
    }

    private View buildRowView(final Row row) {
        LinearLayout line = new LinearLayout(ctx);
        line.setOrientation(HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(HubTheme.SPACE_S), dp(HubTheme.SPACE_S), dp(HubTheme.SPACE_M), dp(HubTheme.SPACE_S));
        line.setBackground(ripple(HubTheme.FILL, 14));
        line.setClickable(true);

        TextView tile = new TextView(ctx);
        tile.setGravity(Gravity.CENTER);
        tile.setTypeface(FONT_MEDIUM);
        tile.setSingleLine(true);
        row.tile = tile;
        line.addView(tile, new LayoutParams(dp(52), dp(52)));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(VERTICAL);
        col.setPadding(dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_S), 0);
        TextView name = text(row.entry.dir ? row.entry.name : BuildSource.displayName(row.entry.name),
                15, HubTheme.TEXT, FONT_MEDIUM);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(name);
        TextView sub = text("", 12, HubTheme.TEXT_SECONDARY, null);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        row.sub = sub;
        col.addView(sub);
        line.addView(col, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (row.entry.dir) {
            line.addView(text("›", 22, HubTheme.TEXT_TERTIARY, null));
            line.setOnClickListener(v -> openFolder(row.entry));
        } else {
            line.setOnClickListener(v -> openBuild(row));
        }

        applyRow(row);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(HubTheme.SPACE_S);
        line.setLayoutParams(lp);
        return line;
    }

    /** Kachel und Untertitel einer Zeile nach dem aktuellen Stand setzen. */
    private void applyRow(Row row) {
        if (row.tile == null || row.sub == null) return;
        if (row.entry.dir) {
            row.tile.setText("📁");
            row.tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            row.tile.setBackground(rounded(HubTheme.ACCENT_SOFT, 12));
            row.sub.setText("Folder");
            return;
        }
        row.tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        if (!row.loaded) {
            row.tile.setText("…");
            row.tile.setTextColor(HubTheme.TEXT_SECONDARY);
            row.tile.setBackground(rounded(HubTheme.FILL_STRONG, 12));
            row.sub.setText("");
        } else if (row.template == null) {
            row.tile.setText("?");
            row.tile.setTextColor(HubTheme.TEXT_SECONDARY);
            row.tile.setBackground(rounded(HubTheme.FILL_STRONG, 12));
            row.sub.setText("Not a skill template");
        } else {
            SkillTemplate t = row.template;
            row.tile.setText(SkillTemplate.professionPair(t.primary, t.secondary));
            row.tile.setTextColor(0xFF15161A);
            row.tile.setBackground(rounded(SkillTemplate.professionColor(t.primary), 12));
            row.sub.setText(describe(t, row.meta));
        }
    }

    private static String describe(SkillTemplate t, BuildSource.Meta meta) {
        StringBuilder sb = new StringBuilder(SkillTemplate.professionName(t.primary));
        if (t.secondary > 0) sb.append(" / ").append(SkillTemplate.professionName(t.secondary));
        if (meta != null) {
            if (meta.favorite) sb.append("  ★");
            String tags = tags(meta);
            if (!tags.isEmpty()) sb.append("  ·  ").append(tags);
        }
        return sb.toString();
    }

    private static String tags(BuildSource.Meta m) {
        List<String> tags = new ArrayList<>();
        if (m.pve) tags.add("PvE");
        if (m.pvp) tags.add("PvP");
        if (m.hero) tags.add("Hero");
        if (m.meta) tags.add("Meta");
        if (m.testing) tags.add("Testing");
        return TextUtils.join(", ", tags);
    }

    // ------------------------------------------------------------------ Detail

    private void openBuild(Row row) {
        if (!row.loaded) return; // wird noch gelesen
        detailOpen = true;
        detailTitle = BuildSource.displayName(row.entry.name);
        detailBox.removeAllViews();
        listScroll.setVisibility(GONE);
        messageBox.setVisibility(GONE);
        detailScroll.setVisibility(VISIBLE);
        detailScroll.scrollTo(0, 0);

        if (row.template == null) {
            detailBox.addView(text("This file is not a Guild Wars skill template.", 14,
                    HubTheme.TEXT_SECONDARY, null));
            updateBar();
            return;
        }
        final SkillTemplate t = row.template;

        // Kopf: Name, Berufe, Etiketten, Notiz
        detailBox.addView(text(detailTitle, 20, HubTheme.TEXT, FONT_MEDIUM));
        LinearLayout profs = new LinearLayout(ctx);
        profs.setOrientation(HORIZONTAL);
        profs.setGravity(Gravity.CENTER_VERTICAL);
        TextView chip = text(SkillTemplate.professionPair(t.primary, t.secondary), 13, 0xFF15161A, FONT_MEDIUM);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(10), dp(3), dp(10), dp(3));
        chip.setBackground(rounded(SkillTemplate.professionColor(t.primary), 10));
        profs.addView(chip);
        TextView names = text(describeNames(t), 14, HubTheme.TEXT_SECONDARY, null);
        names.setPadding(dp(HubTheme.SPACE_S), 0, 0, 0);
        profs.addView(names);
        LayoutParams profsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        profsLp.topMargin = dp(HubTheme.SPACE_S);
        detailBox.addView(profs, profsLp);

        if (row.meta != null) {
            StringBuilder info = new StringBuilder();
            if (row.meta.favorite) info.append("★ Favorite");
            String tg = tags(row.meta);
            if (!tg.isEmpty()) info.append(info.length() > 0 ? "  ·  " : "").append(tg);
            if (info.length() > 0) detailBox.addView(spaced(text(info.toString(), 13, COLOR_GOLD, null), 8));
            if (!row.meta.note.isEmpty()) {
                detailBox.addView(spaced(text(row.meta.note, 14, HubTheme.TEXT, null), 8));
            }
        }

        // Attribute
        if (t.attributeIds.length > 0) {
            detailBox.addView(spaced(sectionLabel("Attributes"), HubTheme.SPACE_L));
            for (int i = 0; i < t.attributeIds.length; i++) {
                detailBox.addView(attributeRow(SkillTemplate.attributeName(t.attributeIds[i]),
                        t.attributeRanks[i]));
            }
        }

        // Skills: 2 Reihen mit je 4
        detailBox.addView(spaced(sectionLabel("Skills"), HubTheme.SPACE_L));
        for (int r = 0; r < 2; r++) {
            LinearLayout rowBox = new LinearLayout(ctx);
            rowBox.setOrientation(HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                rowBox.addView(skillTile(t.skills[r * 4 + c]),
                        new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            detailBox.addView(spaced(rowBox, HubTheme.SPACE_S));
        }

        // Code kopieren
        final String code = row.code;
        final TextView copy = text("Copy code", 14, HubTheme.ON_ACCENT, FONT_MEDIUM);
        copy.setGravity(Gravity.CENTER);
        copy.setPadding(dp(20), 0, dp(20), 0);
        copy.setBackground(ripple(COLOR_GOLD, 20));
        copy.setClickable(true);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Build code", code));
            copy.setText("Copied");
            ui.postDelayed(() -> copy.setText("Copy code"), 1500);
        });
        LayoutParams copyLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.BUTTON_H));
        copyLp.topMargin = dp(HubTheme.SPACE_L);
        detailBox.addView(copy, copyLp);
        TextView raw = text(code, 11, HubTheme.TEXT_TERTIARY, Typeface.MONOSPACE);
        raw.setTextIsSelectable(true);
        detailBox.addView(spaced(raw, HubTheme.SPACE_S));

        updateBar();
    }

    private static String describeNames(SkillTemplate t) {
        String s = SkillTemplate.professionName(t.primary);
        if (t.secondary > 0) s += " / " + SkillTemplate.professionName(t.secondary);
        return s;
    }

    private View attributeRow(String name, int rank) {
        LinearLayout line = new LinearLayout(ctx);
        line.setOrientation(HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(5), 0, dp(5));
        TextView label = text(name, 14, HubTheme.TEXT, null);
        line.addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));

        // Balken: Rang von 16 (12 + 3 Runen/Kopfteil + 1)
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(HORIZONTAL);
        bar.setBackground(rounded(HubTheme.FILL_STRONG, 4));
        View fill = new View(ctx);
        fill.setBackground(rounded(COLOR_GOLD, 4));
        bar.addView(fill, new LayoutParams(0, dp(8), Math.max(rank, 0)));
        View rest = new View(ctx);
        bar.addView(rest, new LayoutParams(0, dp(8), Math.max(16 - rank, 0)));
        line.addView(bar, new LayoutParams(0, dp(8), 1f));

        TextView value = text(String.valueOf(rank), 15, COLOR_GOLD, FONT_MEDIUM);
        value.setGravity(Gravity.END);
        value.setMinWidth(dp(32));
        line.addView(value);
        return line;
    }

    private View skillTile(final int skillId) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(2), dp(4), dp(2), dp(4));

        int size = dp(56);
        ImageView image = new ImageView(ctx);
        image.setScaleType(ImageView.ScaleType.FIT_XY);
        image.setBackground(rounded(skillId > 0 ? HubTheme.FILL_STRONG : HubTheme.FILL, 8));
        image.setClipToOutline(true);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(8));
            }
        });
        tile.addView(image, new LayoutParams(size, size));

        final TextView name = text(skillId > 0 ? SkillTemplate.skillName(skillId) : "Empty", 11,
                skillId > 0 ? HubTheme.TEXT_SECONDARY : HubTheme.TEXT_TERTIARY, null);
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        name.setMaxLines(3);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(0, dp(3), 0, 0);
        tile.addView(name, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (skillId > 0) {
            final ImageView target = image;
            icons.load(skillId, SkillTemplate.skillName(skillId), (bmp, title) -> {
                if (bmp != null) target.setImageBitmap(bmp);
                if (title != null && !title.isEmpty()) name.setText(title);
            });
        }
        return tile;
    }

    private void closeDetail() {
        detailOpen = false;
        detailScroll.setVisibility(GONE);
        listScroll.setVisibility(VISIBLE);
        updateBar();
    }

    // ------------------------------------------------------------------ Meldungen

    /** Erster Start oder Ordner weg: Erklärung und Knopf zum Wählen. */
    private void showSetup(String problem) {
        generation++;
        listScroll.setVisibility(GONE);
        detailScroll.setVisibility(GONE);
        messageBox.removeAllViews();
        messageBox.setVisibility(VISIBLE);
        if (problem != null) {
            TextView p = text(problem, 14, HubTheme.ERROR, null);
            p.setGravity(Gravity.CENTER);
            messageBox.addView(p);
        }
        TextView title = text("Your PC builds", 18, HubTheme.TEXT, FONT_MEDIUM);
        title.setGravity(Gravity.CENTER);
        messageBox.addView(spaced(title, problem != null ? HubTheme.SPACE_L : 0));
        TextView body = text("Choose the folder your GWR Tools builds were copied to, e.g. "
                + "Google Drive › GWR-Tools › Builds. The hub only reads it and remembers the choice.",
                14, HubTheme.TEXT_SECONDARY, null);
        body.setGravity(Gravity.CENTER);
        messageBox.addView(spaced(body, HubTheme.SPACE_S));
        TextView pick = text("Choose folder", 14, HubTheme.ON_ACCENT, FONT_MEDIUM);
        pick.setGravity(Gravity.CENTER);
        pick.setPadding(dp(24), 0, dp(24), 0);
        pick.setBackground(ripple(COLOR_GOLD, 20));
        pick.setClickable(true);
        pick.setOnClickListener(v -> host.pickBuildFolder());
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.BUTTON_H));
        lp.topMargin = dp(HubTheme.SPACE_L);
        messageBox.addView(pick, lp);
        updateBar();
    }

    private void showMessageOnly(String message, String unused) {
        listScroll.setVisibility(GONE);
        detailScroll.setVisibility(GONE);
        messageBox.removeAllViews();
        messageBox.setVisibility(VISIBLE);
        TextView m = text(message, 14, HubTheme.TEXT_SECONDARY, null);
        m.setGravity(Gravity.CENTER);
        messageBox.addView(m);
    }

    // ------------------------------------------------------------------ Leiste

    private void updateBar() {
        boolean canUp = detailOpen || stack.size() > 1;
        upButton.setAlpha(canUp ? 1f : 0.3f);
        upButton.setEnabled(canUp);
        if (tree == null) {
            pathLabel.setText("Builds");
        } else if (detailOpen) {
            pathLabel.setText(path() + " › " + detailTitle);
        } else {
            pathLabel.setText(path());
        }
        refreshButton.setVisibility(tree == null ? GONE : VISIBLE);
        folderButton.setText(tree == null ? "Choose" : "Folder");
    }

    private String path() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < stack.size(); i++) {
            if (i > 0) sb.append(" › ");
            sb.append(stack.get(i).name);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ Helfer

    private int dp(float v) {
        return Math.round(v * density);
    }

    private TextView text(String s, float sp, int color, Typeface face) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (face != null) tv.setTypeface(face);
        tv.setLineSpacing(0, 1.15f);
        return tv;
    }

    private TextView sectionLabel(String s) {
        TextView label = text(s.toUpperCase(java.util.Locale.ROOT), 12, COLOR_GOLD, FONT_MEDIUM);
        label.setLetterSpacing(0.08f);
        return label;
    }

    /** View mit Abstand nach oben (dp). */
    private <T extends View> T spaced(T view, int topDp) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        view.setLayoutParams(lp);
        return view;
    }

    private TextView barButton(String label, float sp) {
        TextView b = text(label, sp, HubTheme.TEXT, FONT_MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setBackground(ripple(0, 24));
        return b;
    }

    private View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(HubTheme.DIVIDER);
        return v;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private Drawable ripple(int fill, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(HubTheme.RIPPLE), rounded(fill, radiusDp), null);
    }
}
