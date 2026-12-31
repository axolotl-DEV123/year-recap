package app.yearrecap;

import android.os.Bundle;
import android.widget.*;

/** Seconds per photo, language, app color. */
public class Settings extends Base {
    static final String[] LANGS = {"", "en", "de", "fr", "es", "nl"};
    static final String[] NAMES = {null, "English", "Deutsch", "Français", "Español", "Nederlands"};

    private String songStart(int s) {
        return getString(R.string.song_start, String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout form = column();
        form.setPadding(dp(16), 0, dp(16), dp(16));

        TextView sec = label(getString(R.string.seconds, Store.seconds(this)));
        form.addView(sec);
        form.addView(slider(1, 20, Store.seconds(this), v -> {
            Store.prefs(this).edit().putInt("seconds", v).apply();
            sec.setText(getString(R.string.seconds, v));
        }));

        int year = Store.year(this);
        TextView from = label(songStart(Store.songStart(this, year)));
        form.addView(from);
        form.addView(slider(0, 300, Store.songStart(this, year), v -> {
            Store.prefs(this).edit().putInt("start-" + year, v).apply();
            from.setText(songStart(v));
        }));

        form.addView(label(getString(R.string.app_color)));
        form.addView(swatches(getResources().getIntArray(R.array.accents), accent(), i -> {
            Store.prefs(this).edit().putInt("accent", i).apply();
            recreate();
        }));

        form.addView(label(getString(R.string.language)));
        RadioGroup g = new RadioGroup(this);
        String now = Store.prefs(this).getString("lang", "");
        for (int i = 0; i < LANGS.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setId(i + 1);
            r.setText(i == 0 ? getString(R.string.system) : NAMES[i]);
            r.setMinHeight(dp(48));
            r.setSaveEnabled(false); // recreate() must show the stored choice, not replay the old one
            g.addView(r);
            if (LANGS[i].equals(now)) g.check(i + 1);
        }
        g.setSaveEnabled(false);
        g.setOnCheckedChangeListener((x, id) -> {
            Store.prefs(this).edit().putString("lang", LANGS[id - 1]).apply();
            recreate();
        });
        form.addView(g);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        LinearLayout root = column();
        root.addView(header(R.string.settings));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }
}
