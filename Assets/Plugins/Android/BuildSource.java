package com.gwrhub.overlay;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Liest den Build-Ordner, den der Nutzer über den Android-Ordnerdialog (Storage Access Framework)
 * freigegeben hat: Unterordner, Build-Dateien (.txt mit Template-Code) und die Zusatzinfos
 * (_gwr_meta.json) aus der GWR Tools Build Library. Nur lesend; blockierend, also nicht im
 * UI-Thread aufrufen.
 */
final class BuildSource {

    static final String META_FILE = "_gwr_meta.json";
    private static final int MAX_FILE_BYTES = 256 * 1024;

    private BuildSource() {}

    /** Ein Eintrag eines Ordners. */
    static final class Entry {
        final String docId;
        final String name;
        final boolean dir;

        Entry(String docId, String name, boolean dir) {
            this.docId = docId;
            this.name = name;
            this.dir = dir;
        }
    }

    /** Zusatzinfos zu einer Build-Datei aus _gwr_meta.json. */
    static final class Meta {
        boolean pve, pvp, hero, favorite, meta, testing;
        String note = "";
    }

    static String rootDocId(Uri tree) {
        return DocumentsContract.getTreeDocumentId(tree);
    }

    /** Unterordner und .txt-Dateien (ohne die Meta-Datei), Ordner zuerst, jeweils nach Name. */
    static List<Entry> list(ContentResolver cr, Uri tree, String parentDocId) throws Exception {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        List<Entry> dirs = new ArrayList<>();
        List<Entry> files = new ArrayList<>();
        try (Cursor c = cr.query(children, cols, null, null, null)) {
            if (c == null) throw new IllegalStateException("Ordner nicht lesbar");
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (id == null || name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    dirs.add(new Entry(id, name, true));
                } else if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".txt")) {
                    files.add(new Entry(id, name, false));
                }
            }
        }
        java.util.Comparator<Entry> byName = (a, b) -> a.name.compareToIgnoreCase(b.name);
        dirs.sort(byName);
        files.sort(byName);
        List<Entry> all = new ArrayList<>(dirs);
        all.addAll(files);
        return all;
    }

    /** Sucht die Meta-Datei in einem Ordner; null, wenn es keine gibt. */
    static String findMetaDocId(ContentResolver cr, Uri tree, String parentDocId) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
        };
        try (Cursor c = cr.query(children, cols, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                if (META_FILE.equals(c.getString(1))) return c.getString(0);
            }
        } catch (Exception ignored) {
            // ohne Meta-Datei geht es auch
        }
        return null;
    }

    /** Textinhalt einer Datei (höchstens 256 KB, UTF-8). */
    static String readText(ContentResolver cr, Uri tree, String docId) throws Exception {
        Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        try (InputStream in = cr.openInputStream(doc)) {
            if (in == null) throw new IllegalStateException("Datei nicht lesbar");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < MAX_FILE_BYTES) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    /** Dateiname ohne ".txt". */
    static String displayName(String fileName) {
        if (fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".txt")) {
            return fileName.substring(0, fileName.length() - 4);
        }
        return fileName;
    }

    /** Liest _gwr_meta.json: Dateiname → Zusatzinfos. Leer bei Fehlern. */
    static Map<String, Meta> parseMeta(String json) {
        Map<String, Meta> result = new HashMap<>();
        if (json == null) return result;
        try {
            JSONObject builds = new JSONObject(json).optJSONObject("builds");
            if (builds == null) return result;
            java.util.Iterator<String> keys = builds.keys();
            while (keys.hasNext()) {
                String file = keys.next();
                JSONObject o = builds.optJSONObject(file);
                if (o == null) continue;
                Meta m = new Meta();
                JSONArray flags = o.optJSONArray("flags");
                if (flags != null) {
                    for (int i = 0; i < flags.length(); i++) {
                        String f = flags.optString(i);
                        if ("pve".equals(f)) m.pve = true;
                        else if ("pvp".equals(f)) m.pvp = true;
                        else if ("hero".equals(f)) m.hero = true;
                    }
                }
                JSONArray status = o.optJSONArray("status");
                if (status != null) {
                    for (int i = 0; i < status.length(); i++) {
                        String s = status.optString(i);
                        if ("favorite".equals(s)) m.favorite = true;
                        else if ("meta".equals(s)) m.meta = true;
                        else if ("testing".equals(s)) m.testing = true;
                    }
                }
                m.note = o.optString("note", "");
                result.put(file, m);
            }
        } catch (Exception ignored) {
            // kaputte Meta-Datei: Builds werden trotzdem ohne Zusatzinfos angezeigt
        }
        return result;
    }
}
