package app.yearrecap;

import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.util.List;

/** Text manager: words, size, color and font for one slide, with a live preview. */
public class Edit extends Base {
    private int year, at;
    private Store.Slide s;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        year = getIntent().getIntExtra("year", 0);
        at = getIntent().getIntExtra("i", 0);
        List<Store.Slide> slides = Store.load(this, year);
        if (at >= slides.size()) { finish(); return; }
        s = slides.get(at);

        ImageView image = new ImageView(this);
        CaptionView preview = new CaptionView(this);
        preview.makeMovable();
        preview.show(s);
        // A whole screen, shrunk to fit: the text sits and wraps exactly as in the player.
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);
        screen.addView(image, new FrameLayout.LayoutParams(-1, -1));
        screen.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        Point full = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(full);
        FrameLayout stage = new FrameLayout(this);
        stage.addView(screen, new FrameLayout.LayoutParams(full.x, full.y));
        screen.setPivotX(0);
        screen.setPivotY(0);
        stage.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            float k = Math.min((r - l) / (float) full.x, (bt - t) / (float) full.y);
            screen.setScaleX(k);
            screen.setScaleY(k);
            screen.setTranslationX((r - l - full.x * k) / 2);
        });
        new Thread(() -> {
            try {
                Bitmap p = s.video ? Store.thumb(this, s, 1024)
                        : Store.photo(this, s.uri);
                runOnUiThread(() -> image.setImageBitmap(p));
            } catch (Exception e) { Log.w("YearRecap", "preview", e); } // text can still be edited
        }).start();

        LinearLayout form = column();
        form.setPadding(dp(16), dp(8), dp(16), dp(16));
        EditText words = new EditText(this);
        words.setHint(R.string.text_hint);
        words.setText(s.text);
        words.setMaxLines(4);
        words.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int n, int m) {}
            public void onTextChanged(CharSequence c, int a, int n, int m) {}
            public void afterTextChanged(Editable e) { s.text = e.toString(); preview.show(s); }
        });
        form.addView(words);
        form.addView(label(getString(R.string.move_hint)));

        if (!s.video) {
            TextView time = label(time());
            form.addView(time);
            form.addView(slider(0, 20, s.seconds, v -> { s.seconds = v; time.setText(time()); }));
        }

        TextView size = label(getString(R.string.size, s.size));
        form.addView(size);
        form.addView(slider(12, 96, s.size, v -> {
            s.size = v;
            size.setText(getString(R.string.size, v));
            preview.show(s);
        }));

        form.addView(label(getString(R.string.color)));
        int at = 0;
        for (int i = 0; i < Store.TEXT_COLORS.length; i++) if (Store.TEXT_COLORS[i] == s.color) at = i;
        form.addView(swatches(Store.TEXT_COLORS, at, i -> { s.color = Store.TEXT_COLORS[i]; preview.show(s); }));

        form.addView(label(getString(R.string.font)));
        Spinner font = new Spinner(this);
        font.setMinimumHeight(dp(48));
        ArrayAdapter<String> fonts = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, Store.FONTS) {
            @Override public View getView(int i, View v, ViewGroup p) { return in(i, super.getView(i, v, p)); }
            @Override public View getDropDownView(int i, View v, ViewGroup p) { return in(i, super.getDropDownView(i, v, p)); }
            private View in(int i, View v) {
                ((TextView) v).setTypeface(Typeface.create(Store.FONTS[i], Typeface.NORMAL));
                return v;
            }
        };
        font.setAdapter(fonts);
        font.setSelection(fonts.getPosition(s.font));
        font.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> a, View v, int i, long id) { s.font = Store.FONTS[i]; preview.show(s); }
            public void onNothingSelected(AdapterView<?> a) {}
        });
        form.addView(font);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        LinearLayout root = column();
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 3));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 2));
        setContentView(root);
    }

    private String time() {
        return getString(s.seconds > 0 ? R.string.photo_time : R.string.photo_time_base, Store.seconds(this, s));
    }

    @Override protected void onPause() {
        super.onPause();
        List<Store.Slide> now = Store.load(this, year); // may have grown while this screen was open
        if (s == null || at >= now.size()) return;
        now.set(at, s);
        Store.save(this, year, now);
    }
}
