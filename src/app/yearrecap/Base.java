package app.yearrecap;

import android.app.Activity;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Applies the chosen language and app color to every screen, plus small view helpers. */
class Base extends Activity {
    static final int[] THEMES = {R.style.A0, R.style.A1, R.style.A2, R.style.A3, R.style.A4, R.style.A5};
    private String look;

    @Override protected void attachBaseContext(Context c) {
        String lang = Store.prefs(c).getString("lang", "");
        if (!lang.isEmpty()) {
            Configuration k = new Configuration(c.getResources().getConfiguration());
            k.setLocale(Locale.forLanguageTag(lang));
            c = c.createConfigurationContext(k);
        }
        super.attachBaseContext(c);
    }

    @Override protected void onCreate(Bundle b) {
        look = look();
        setTheme(THEMES[accent()]);
        super.onCreate(b);
        Store.migrate(this);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!look.equals(look())) recreate();
    }

    int accent() { return Store.prefs(this).getInt("accent", 0); }
    private String look() { return Store.prefs(this).getString("lang", "") + accent(); }

    String appName(String app) {
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0)).toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return app; } // uninstalled since
    }

    /** Opens the music app of a year, or its website in the chosen browser. Null if the app is gone. */
    Intent musicIntent(int year) {
        String app = Store.music(this, year).substring(4), site = Store.site(this, year);
        return site.isEmpty() ? getPackageManager().getLaunchIntentForPackage(app)
                : new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(site)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(app);
    }

    void openMusic(int year) {
        Intent open = musicIntent(year);
        try { if (open != null) startActivity(open); }
        catch (ActivityNotFoundException e) { toast(getString(R.string.no_browser)); }
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(16);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    Button button(int text, View.OnClickListener click) {
        Button b = new Button(this, null, 0, android.R.style.Widget_Material_Button_Colored);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setMaxLines(1);
        b.setAutoSizeTextTypeUniformWithConfiguration(8, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setOnClickListener(click);
        return b;
    }

    /** Colored bar with the screen title. */
    LinearLayout header(int title) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setBackgroundColor(getResources().getIntArray(R.array.accents)[accent()]);
        h.setPadding(dp(16), dp(4), dp(4), dp(4));
        h.setMinimumHeight(dp(56));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(20);
        t.setTextColor(0xFFFFFFFF);
        h.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return h;
    }

    /** Scrolling row of color dots; the chosen one has a thick ring. */
    View swatches(int[] colors, int chosen, IntConsumer pick) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < colors.length; i++) {
            final int n = i;
            Button v = new Button(this);
            v.setContentDescription(String.format("#%06X", colors[i] & 0xFFFFFF));
            v.setOnClickListener(x -> {
                for (int j = 0; j < row.getChildCount(); j++) dot(row.getChildAt(j), colors[j], j == n);
                pick.accept(n);
            });
            dot(v, colors[i], i == chosen);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(48), dp(48));
            p.setMarginEnd(dp(8));
            row.addView(v, p);
        }
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.addView(row);
        return s;
    }

    private void dot(View v, int color, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setStroke(dp(on ? 5 : 1), on && color != 0xFFFFFFFF ? 0xFFFFFFFF : 0xFF888888);
        v.setBackground(g);
        v.setSelected(on);
    }

    SeekBar slider(int min, int max, int value, IntConsumer change) {
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(value);
        s.setMinimumHeight(dp(48));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int v, boolean user) { change.accept(v); }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        return s;
    }
}
