package com.gwrhub.overlay;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Skill-Icons aus dem Guild Wars Wiki, mit Speicher- und Festplatten-Cache (Cache-Ordner der App).
 *
 * <p>Die Skill-Namen kommen aus GWCA ohne Apostrophe ("Reapers Mark"). Findet das Wiki unter dem
 * Namen kein Bild, wird über die Wiki-Suche der echte Titel ("Reaper's Mark") nachgeschlagen; er
 * ersetzt dann auch den Namen in der Anzeige.
 */
final class SkillIcons {

    /** Wird im UI-Thread aufgerufen. {@code icon} ist null, wenn nichts gefunden wurde. */
    interface Callback {
        void done(Bitmap icon, String title);
    }

    private static final String WIKI = "https://wiki.guildwars.com";
    private static final int MAX_BYTES = 300 * 1024;

    private final File dir;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final LruCache<Integer, Bitmap> memory = new LruCache<>(96);
    private final LruCache<Integer, String> titles = new LruCache<>(512);
    /** Skills, für die dieser Start nichts gefunden wurde (kein ständiges Neuversuchen). */
    private final Set<Integer> failed = new HashSet<>();

    SkillIcons(Context context) {
        dir = new File(context.getCacheDir(), "skill-icons");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
    }

    void shutdown() {
        pool.shutdownNow();
    }

    void load(final int skillId, final String guessName, final Callback cb) {
        Bitmap cached = memory.get(skillId);
        if (cached != null) {
            String t = titles.get(skillId);
            cb.done(cached, t != null ? t : guessName);
            return;
        }
        synchronized (failed) {
            if (failed.contains(skillId)) {
                cb.done(null, guessName);
                return;
            }
        }
        try {
            pool.execute(() -> {
                Bitmap bmp = null;
                String title = guessName;
                try {
                    File img = new File(dir, skillId + ".jpg");
                    File titleFile = new File(dir, skillId + ".title");
                    if (img.isFile()) {
                        bmp = BitmapFactory.decodeFile(img.getAbsolutePath());
                        if (bmp != null && titleFile.isFile()) title = readString(titleFile);
                    }
                    if (bmp == null) {
                        byte[] data = fetchIcon(guessName);
                        if (data == null) {
                            String real = searchTitle(guessName);
                            if (real != null) {
                                data = fetchIcon(real);
                                if (data != null) title = real;
                            }
                        }
                        if (data != null) {
                            bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                            if (bmp != null) {
                                writeBytes(img, data);
                                writeBytes(titleFile, title.getBytes("UTF-8"));
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // Netzwerkfehler: Kachel bleibt ohne Bild
                }
                if (bmp != null) {
                    memory.put(skillId, bmp);
                    titles.put(skillId, title);
                } else {
                    synchronized (failed) {
                        failed.add(skillId);
                    }
                }
                final Bitmap fb = bmp;
                final String ft = title;
                ui.post(() -> cb.done(fb, ft));
            });
        } catch (Exception e) {
            cb.done(null, guessName);
        }
    }

    /** Bild-Bytes von Special:FilePath/<Name>.jpg, oder null. */
    private static byte[] fetchIcon(String name) {
        String file = Uri.encode(name.replace(' ', '_'));
        byte[] data = get(WIKI + "/wiki/Special:FilePath/" + file + ".jpg");
        if (data == null) return null;
        return BitmapFactory.decodeByteArray(data, 0, data.length) != null ? data : null;
    }

    /** Titel der Wiki-Seite, die zum Skill-Namen passt (ohne Satzzeichen und Groß-/Kleinschreibung gleich). */
    private static String searchTitle(String name) {
        byte[] data = get(WIKI + "/api.php?action=query&list=search&srnamespace=0&srlimit=3&format=json&srsearch="
                + Uri.encode(name));
        if (data == null) return null;
        try {
            JSONArray hits = new JSONObject(new String(data, "UTF-8"))
                    .getJSONObject("query").getJSONArray("search");
            String want = normalize(name);
            for (int i = 0; i < hits.length(); i++) {
                String title = hits.getJSONObject(i).getString("title");
                if (normalize(title).equals(want)) return title;
            }
        } catch (Exception ignored) {
            // keine brauchbare Antwort
        }
        return null;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static byte[] get(String address) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(address).openConnection();
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "GWRHub/1.0 (Android overlay)");
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_BYTES) return null;
                }
                return out.toByteArray();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void writeBytes(File f, byte[] data) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        } catch (Exception ignored) {
            // Cache ist nur eine Beschleunigung
        }
    }

    private static String readString(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[512];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
}
