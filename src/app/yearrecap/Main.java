package app.yearrecap;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.media.session.MediaController;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Slide list with Add, Music and Play. */
public class Main extends Base {
    static final int MEDIA = 1, TRACK = 2;
    /** Name, app and website of each music service. */
    static final String[][] SERVICES = {{"Amazon Music", "com.amazon.mp3", "https://music.amazon.com"},
            {"Spotify", "com.spotify.music", "https://open.spotify.com"},
            {"YouTube Music", "com.google.android.apps.youtube.music", "https://music.youtube.com"},
            {"Apple Music", "com.apple.android.music", "https://music.apple.com"},
            {"Deezer", "deezer.android.app", "https://www.deezer.com"},
            {"SoundCloud", "com.soundcloud.android", "https://soundcloud.com"}};
    private int year;
    private TextView title, song;
    private ProgressBar importing;
    private List<Store.Slide> slides = new ArrayList<>();
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> thumbs = new LruCache<>(150);

    // An import may finish after this screen was rebuilt, so always follow what is stored.
    private final SharedPreferences.OnSharedPreferenceChangeListener stored = (p, key) -> {
        if (key != null && key.startsWith("slides-")) reload();
    };

    private final BaseAdapter list = new BaseAdapter() {
        public int getCount() { return slides.size(); }
        public Object getItem(int i) { return slides.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View old, ViewGroup parent) { return row(i, (LinearLayout) old); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.prefs(this).registerOnSharedPreferenceChangeListener(stored);
        LinearLayout root = column();
        LinearLayout head = header(R.string.app_name);
        title = (TextView) head.getChildAt(0);
        Button past = new Button(this, null, android.R.attr.borderlessButtonStyle);
        past.setText(R.string.past_years);
        past.setTextColor(0xFFFFFFFF);
        past.setOnClickListener(v -> years());
        head.addView(past);
        Button gear = new Button(this, null, android.R.attr.borderlessButtonStyle);
        gear.setText(R.string.settings);
        gear.setTextColor(0xFFFFFFFF);
        gear.setOnClickListener(v -> startActivity(new Intent(this, Settings.class)));
        head.addView(gear);
        root.addView(head);

        FrameLayout mid = new FrameLayout(this);
        ListView lv = new ListView(this);
        lv.setAdapter(list);
        TextView empty = label(getString(R.string.empty));
        empty.setGravity(Gravity.CENTER);
        mid.addView(lv);
        mid.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        lv.setEmptyView(empty);
        root.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1));

        song = label("");
        song.setPadding(dp(16), dp(12), dp(16), dp(8));
        song.setMaxLines(2);
        song.setOnClickListener(v -> music());
        root.addView(song);

        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        bar.addView(button(R.string.add, v -> pick(MEDIA)), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button(R.string.music, v -> music()), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button(R.string.play, v -> {
            if (slides.isEmpty()) toast(getString(R.string.empty));
            else startActivity(new Intent(this, Player.class).putExtra("year", year));
        }), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);
        importing = new ProgressBar(this);
        importing.setVisibility(View.GONE);
        mid.addView(importing, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        songPicked();
        reload();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(stored);
        io.shutdown(); // lets a running import finish and save
    }

    private void reload() {
        year = Store.year(this);
        title.setText(getString(R.string.title, year));
        String m = Store.music(this, year), s = Store.song(this, year);
        song.setVisibility(m.isEmpty() ? View.GONE : View.VISIBLE);
        song.setText("♪ " + (!s.isEmpty() ? s : m.startsWith("app:") ? appName(m.substring(4)) : getString(R.string.pick_file)));
        slides = Store.load(this, year);
        list.notifyDataSetChanged();
    }

    private View row(int i, LinearLayout r) {
        Store.Slide s = slides.get(i);
        if (r == null) {
            r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(8), dp(4), dp(4), dp(4));
            ImageView im = new ImageView(this);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            r.addView(im, dp(72), dp(72));
            TextView t = new TextView(this);
            t.setMaxLines(2);
            t.setTextSize(16);
            t.setPadding(dp(12), 0, dp(4), 0);
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(small("▲", R.string.up), dp(48), dp(48));
            r.addView(small("▼", R.string.down), dp(48), dp(48));
            r.addView(small("✕", R.string.remove), dp(48), dp(48));
        }
        ImageView im = (ImageView) r.getChildAt(0);
        im.setImageBitmap(thumbs.get(s.uri));
        im.setTag(s.uri);
        if (thumbs.get(s.uri) == null) io.execute(() -> {
            try {
                Bitmap b = Store.thumb(this, s, 256);
                runOnUiThread(() -> {
                    thumbs.put(s.uri, b);
                    if (s.uri.equals(im.getTag())) im.setImageBitmap(b);
                });
            } catch (Exception e) { Log.w("YearRecap", "thumbnail", e); } // row stays usable without a picture
        });
        String text = s.text.isEmpty() ? getString(R.string.no_text) : s.text;
        ((TextView) r.getChildAt(1)).setText(s.video ? getString(R.string.video) + " · " + text : text);
        r.setOnClickListener(v -> startActivity(new Intent(this, Edit.class).putExtra("i", i).putExtra("year", year)));
        r.getChildAt(2).setEnabled(i > 0);
        r.getChildAt(3).setEnabled(i < slides.size() - 1);
        r.getChildAt(2).setOnClickListener(v -> swap(i, i - 1));
        r.getChildAt(3).setOnClickListener(v -> swap(i, i + 1));
        r.getChildAt(4).setOnClickListener(v -> {
            slides.remove(i);
            changed();
            Store.releaseUnused(this);
        });
        return r;
    }

    private Button small(String sign, int description) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(sign);
        b.setContentDescription(getString(description));
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private void swap(int a, int b) {
        Collections.swap(slides, a, b);
        changed();
    }

    private void changed() {
        Store.save(this, year, slides);
        list.notifyDataSetChanged();
    }

    private void pick(int what) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        if (what == TRACK) i.setType("audio/*");
        else i.setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, what); }
        catch (ActivityNotFoundException e) { toast(getString(R.string.no_picker)); }
    }

    @Override protected void onActivityResult(int what, int result, Intent d) {
        if (result != RESULT_OK || d == null) return;
        if (what == TRACK) {
            if (d.getData() == null || !keep(d.getData())) { toast(getString(R.string.no_track)); return; }
            setMusic(d.getData().toString(), fileName(d.getData()));
            return;
        }
        List<Uri> picked = new ArrayList<>();
        if (d.getClipData() != null)
            for (int i = 0; i < d.getClipData().getItemCount(); i++) picked.add(d.getClipData().getItemAt(i).getUri());
        else if (d.getData() != null) picked.add(d.getData());

        importing.setVisibility(View.VISIBLE);
        int into = Store.year(this);
        io.execute(() -> add(picked, into));
    }

    /** Runs off the main thread: hundreds of files take seconds, and a frozen app gets closed by Android. */
    private void add(List<Uri> picked, int into) {
        // Oldest first, so a year of photos starts in the right order.
        Map<Uri, Long> dates = new HashMap<>();
        for (Uri u : picked) dates.put(u, date(u));
        picked.sort(Comparator.comparing(dates::get));

        int room = Store.MAX_SLIDES;
        for (int y : Store.years(this)) room -= Store.load(this, y).size();
        boolean full = picked.size() > room, failed = false;
        List<Store.Slide> fresh = new ArrayList<>();
        for (Uri u : full ? picked.subList(0, Math.max(0, room)) : picked) {
            if (!keep(u)) { failed = true; continue; }
            Store.Slide s = new Store.Slide();
            s.uri = u.toString();
            String type = getContentResolver().getType(u);
            s.video = type != null && type.startsWith("video/");
            fresh.add(s);
        }
        boolean missing = failed;
        runOnUiThread(() -> {
            List<Store.Slide> all = Store.load(this, into);
            all.addAll(fresh);
            Store.save(this, into, all);
            importing.setVisibility(View.GONE);
            reload();
            if (full) toast(getString(R.string.full, Store.MAX_SLIDES));
            if (missing) toast(getString(R.string.missing));
        });
    }

    /** Opens a finished year, this year, or any other year. */
    private void years() {
        List<Integer> all = Store.years(this);
        if (!all.contains(Store.thisYear())) all.add(0, Store.thisYear());
        List<String> names = new ArrayList<>();
        for (int y : all) names.add(getString(R.string.year_count, y, Store.load(this, y).size()));
        names.add(getString(R.string.other_year));
        new AlertDialog.Builder(this).setTitle(R.string.past_years).setItems(names.toArray(new String[0]), (d, i) -> {
            if (i < all.size()) { open(all.get(i)); return; }
            NumberPicker n = new NumberPicker(this);
            n.setMinValue(1950);
            n.setMaxValue(Store.thisYear() + 1);
            n.setValue(Store.thisYear() - 1);
            n.setWrapSelectorWheel(false);
            new AlertDialog.Builder(this).setTitle(R.string.other_year).setView(n)
                    .setPositiveButton(android.R.string.ok, (x, k) -> { n.clearFocus(); open(n.getValue()); })
                    .setNegativeButton(android.R.string.cancel, null).show();
        }).show();
    }

    private void open(int y) {
        Store.prefs(this).edit().putInt("year", y).apply();
        reload();
    }

    /** Keeps read access to the file after the app restarts. */
    private boolean keep(Uri u) {
        try {
            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (SecurityException e) { Log.w("YearRecap", "keep", e); return false; }
    }

    private long date(Uri u) {
        try (Cursor c = getContentResolver().query(u,
                new String[]{DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
            return c != null && c.moveToFirst() ? c.getLong(0) : 0;
        } catch (RuntimeException e) { Log.w("YearRecap", "date", e); return 0; } // provider without dates
    }

    private String fileName(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            String n = c != null && c.moveToFirst() ? c.getString(0) : null;
            return n == null ? "" : n.replaceFirst("\\.\\w{2,4}$", "");
        } catch (RuntimeException e) { Log.w("YearRecap", "name", e); return ""; } // provider without names
    }

    private void setMusic(String m, String name) {
        Store.prefs(this).edit().putString("music-" + Store.year(this), m).putString("song-" + Store.year(this), name)
                .remove("start-" + Store.year(this)).remove("site-" + Store.year(this)).apply();
        Store.releaseUnused(this);
        reload();
    }

    // Choosing a song in a music app leaves this screen, so the step is stored: 1 = getting access, 2 = in the music app.
    private void step(int n) { Store.prefs(this).edit().putInt("pick", n).apply(); }

    private void pickSong(String app) {
        if (Song.allowed(this)) {
            step(2);
            openApp(app, R.string.pick_hint);
            return;
        }
        step(1);
        new AlertDialog.Builder(this).setMessage(R.string.access_why)
                .setPositiveButton(R.string.allow, (d, i) -> {
                    Intent all = new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                    try {
                        startActivity(android.os.Build.VERSION.SDK_INT < 30 ? all
                                : new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                                        Song.id(this).flattenToString()));
                    } catch (ActivityNotFoundException e) { startActivity(all); }
                })
                .setNegativeButton(R.string.not_now, (d, i) -> { step(0); openApp(app, R.string.music_hint); })
                .setOnCancelListener(d -> step(0)).show();
    }

    private void openApp(String app, int hint) {
        toast(getString(hint, appName(app)));
        openMusic(Store.year(this));
    }

    /** Back on this screen: goes on with choosing a song, if that was under way. */
    private void songPicked() {
        int step = Store.prefs(this).getInt("pick", 0);
        String m = Store.music(this, Store.year(this));
        if (step == 0 || !m.startsWith("app:")) return;
        String app = m.substring(4);
        if (step == 1 && Song.allowed(this)) { pickSong(app); return; }
        step(0);
        if (step == 1) return; // access was refused: the recap still sends a plain "play"
        MediaController p = Song.player(this, app);
        String name = Song.name(p);
        if (name.isEmpty()) { toast(getString(R.string.no_song, appName(app))); return; }
        p.getTransportControls().pause(); // it starts with the recap
        Store.prefs(this).edit().putString("song-" + Store.year(this), name).apply(); // same app, site and start point
        reload();
        toast(getString(R.string.song_picked, name));
    }

    private void music() {
        List<String> names = new ArrayList<>(Arrays.asList(getString(R.string.no_music), getString(R.string.pick_file)));
        String now = Store.music(this, year), site = Store.site(this, year);
        int chosen = now.isEmpty() ? 0 : now.startsWith("app:") ? -1 : 1;
        for (String[] s : SERVICES) {
            if (site.isEmpty() ? now.equals("app:" + s[1]) : site.equals(s[2])) chosen = names.size();
            names.add(s[0]);
        }
        new AlertDialog.Builder(this).setTitle(R.string.music)
                .setSingleChoiceItems(names.toArray(new String[0]), chosen, (dlg, n) -> {
                    dlg.dismiss();
                    if (n == 0) setMusic("", "");
                    else if (n == 1) pick(TRACK);
                    else openWith(SERVICES[n - 2]);
                }).show();
    }

    /** Asks whether a service plays in its own app or in one of the browsers on this phone. */
    private void openWith(String[] service) {
        PackageManager pm = getPackageManager();
        List<String> apps = new ArrayList<>(), names = new ArrayList<>();
        boolean own = pm.getLaunchIntentForPackage(service[1]) != null;
        if (own) {
            apps.add(service[1]);
            names.add(getString(R.string.own_app, service[0]));
        }
        // An address no app claims for itself, so that only browsers answer.
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE);
        for (ResolveInfo b : pm.queryIntentActivities(web, PackageManager.MATCH_ALL))
            if (!apps.contains(b.activityInfo.packageName)) {
                apps.add(b.activityInfo.packageName);
                names.add(appName(b.activityInfo.packageName));
            }
        if (apps.isEmpty()) { toast(getString(R.string.no_browser)); return; }
        new AlertDialog.Builder(this).setTitle(getString(R.string.open_with, service[0]))
                .setItems(names.toArray(new String[0]), (d, i) -> {
                    setMusic("app:" + apps.get(i), "");
                    if (i > 0 || !own)
                        Store.prefs(this).edit().putString("site-" + Store.year(this), service[2]).apply();
                    pickSong(apps.get(i));
                }).show();
    }
}
