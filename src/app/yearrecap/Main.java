package app.yearrecap;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Slide list with Add, Music and Play. */
public class Main extends Base {
    static final int MEDIA = 1, TRACK = 2;
    static final String[] MUSIC_APPS = {"com.amazon.mp3", "com.spotify.music", "com.google.android.apps.youtube.music",
            "com.apple.android.music", "deezer.android.app", "com.soundcloud.android"};
    private int year;
    private TextView title;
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
            setMusic(d.getData().toString());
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

    private void setMusic(String m) {
        Store.prefs(this).edit().putString("music-" + Store.year(this), m).apply();
        Store.releaseUnused(this);
    }

    private void music() {
        PackageManager pm = getPackageManager();
        List<String> names = new ArrayList<>(Arrays.asList(getString(R.string.no_music), getString(R.string.pick_file)));
        List<String> apps = new ArrayList<>(), labels = new ArrayList<>();
        for (String p : MUSIC_APPS) try {
            String l = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString();
            apps.add(p);
            labels.add(l);
            names.add(getString(R.string.open_app, l));
        } catch (PackageManager.NameNotFoundException e) { /* not installed: not offered */ }
        String now = Store.music(this, year);
        int chosen = now.isEmpty() ? 0 : now.startsWith("app:") ? apps.indexOf(now.substring(4)) + 2 : 1;
        new AlertDialog.Builder(this).setTitle(R.string.music)
                .setSingleChoiceItems(names.toArray(new String[0]), chosen, (dlg, n) -> {
                    dlg.dismiss();
                    if (n == 0) setMusic("");
                    else if (n == 1) pick(TRACK);
                    else {
                        setMusic("app:" + apps.get(n - 2));
                        toast(getString(R.string.music_hint, labels.get(n - 2)));
                        Intent open = pm.getLaunchIntentForPackage(apps.get(n - 2));
                        if (open != null) startActivity(open);
                    }
                }).show();
    }
}
