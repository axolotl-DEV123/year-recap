package app.yearrecap;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.widget.TextView;
import java.util.*;
import org.json.*;

/** Saved recap (slides, music) and settings. */
class Store {
    // Android keeps at most 512 lasting file permissions per app (128 on Android 10); music files need some too.
    static final int MAX_SLIDES = android.os.Build.VERSION.SDK_INT < 30 ? 115 : 480; // all years together
    static final String[] FONTS = {"sans-serif", "sans-serif-light", "sans-serif-condensed", "sans-serif-black",
            "sans-serif-smallcaps", "serif", "monospace", "serif-monospace", "casual", "cursive"};
    static final int[] TEXT_COLORS = {0xFFFFFFFF, 0xFF000000, 0xFFFFEB3B, 0xFFFF9800, 0xFFF44336,
            0xFFFF80AB, 0xFFB388FF, 0xFF40C4FF, 0xFF69F0AE};

    static class Slide {
        String uri, text = "", font = FONTS[0];
        boolean video;
        int size = 32, color = TEXT_COLORS[0];
        int seconds; // 0: use the time from the settings
        float x = 0.5f, y = 0.85f; // center of the text, as a part of the frame
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("recap", Context.MODE_PRIVATE); }

    static int thisYear() { return Calendar.getInstance().get(Calendar.YEAR); }

    /** The year that was open last. Stays open after a restart. */
    static int year(Context c) { return prefs(c).getInt("year", thisYear()); }

    /** Years that hold at least one slide, newest first. */
    static List<Integer> years(Context c) {
        List<Integer> out = new ArrayList<>();
        for (String k : prefs(c).getAll().keySet())
            if (k.startsWith("slides-")) {
                int y = Integer.parseInt(k.substring(7));
                if (!load(c, y).isEmpty()) out.add(y);
            }
        out.sort(Collections.reverseOrder());
        return out;
    }

    /** Versions 1.0 and 1.1 (December 2026) had one recap without a year. */
    static void migrate(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains("slides"))
            p.edit().putString("slides-2026", p.getString("slides", "[]")).putString("music-2026", p.getString("music", ""))
                    .remove("slides").remove("music").apply();
    }

    static List<Slide> load(Context c, int year) {
        List<Slide> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("slides-" + year, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Slide s = new Slide();
                s.uri = o.getString("uri");
                s.video = o.getBoolean("video");
                s.text = o.getString("text");
                s.font = o.getString("font");
                s.size = o.getInt("size");
                s.color = o.getInt("color");
                s.seconds = o.optInt("seconds");
                s.x = (float) o.optDouble("x", s.x);
                s.y = (float) o.optDouble("y", s.y);
                out.add(s);
            }
        } catch (JSONException e) { throw new IllegalStateException(e); } // only save() writes this
        return out;
    }

    static void save(Context c, int year, List<Slide> slides) {
        JSONArray a = new JSONArray();
        try {
            for (Slide s : slides)
                a.put(new JSONObject().put("uri", s.uri).put("video", s.video).put("text", s.text)
                        .put("font", s.font).put("size", s.size).put("color", s.color)
                        .put("seconds", s.seconds).put("x", s.x).put("y", s.y));
        } catch (JSONException e) { throw new IllegalStateException(e); }
        prefs(c).edit().putString("slides-" + year, a.toString()).apply();
    }

    static int seconds(Context c) { return prefs(c).getInt("seconds", 4); }
    static int seconds(Context c, Slide s) { return s.seconds > 0 ? s.seconds : seconds(c); }
    /** Second of the song at which the music of a year begins. */
    static int songStart(Context c, int year) { return prefs(c).getInt("start-" + year, 0); }
    /** "" for none, "app:<package>" for a music app, else the uri of an audio file. */
    static String music(Context c, int year) { return prefs(c).getString("music-" + year, ""); }

    /** Website of the music service if it plays in a browser, else "". The browser is then the music app. */
    static String site(Context c, int year) { return prefs(c).getString("site-" + year, ""); }

    /** Name of the chosen song, or "" if it is not known. */
    static String song(Context c, int year) { return prefs(c).getString("song-" + year, ""); }

    /** Gives back file permissions that no slide and no track of any year uses any more. */
    static void releaseUnused(Context c) {
        Set<String> used = new HashSet<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet())
            if (e.getKey().startsWith("music-")) used.add((String) e.getValue());
        for (int y : years(c)) for (Slide s : load(c, y)) used.add(s.uri);
        ContentResolver r = c.getContentResolver();
        for (UriPermission p : r.getPersistedUriPermissions())
            if (!used.contains(p.getUri().toString()))
                r.releasePersistableUriPermission(p.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    static void style(TextView t, Slide s) {
        t.setText(s.text);
        t.setTextSize(s.size);
        t.setTextColor(s.color);
        t.setTypeface(Typeface.create(s.font, Typeface.NORMAL));
        t.setShadowLayer(8, 0, 2, s.color == Color.BLACK ? Color.WHITE : Color.BLACK);
    }

    /** Small picture of a photo or video. Call off the main thread. */
    static Bitmap thumb(Context c, Slide s, int size) throws java.io.IOException {
        Uri u = Uri.parse(s.uri);
        try { return c.getContentResolver().loadThumbnail(u, new android.util.Size(size, size), null); }
        catch (java.io.IOException e) {
            if (!s.video) throw e;
        }
        // Some file providers have no video thumbnails: read a frame instead.
        try (android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever()) {
            m.setDataSource(c, u);
            Bitmap b = m.getScaledFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size, size);
            if (b == null) throw new java.io.IOException("no frame");
            return b;
        }
    }

    /** Decodes a photo, upright, no larger than about twice the screen. Call off the main thread. */
    static Bitmap photo(Context c, String uri) throws java.io.IOException {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        int screen = Math.max(m.widthPixels, m.heightPixels);
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), Uri.parse(uri)),
                (d, info, src) -> d.setTargetSampleSize(Math.max(1,
                        Math.max(info.getSize().getWidth(), info.getSize().getHeight()) / screen)));
    }
}
