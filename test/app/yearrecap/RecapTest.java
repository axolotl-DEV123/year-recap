package app.yearrecap;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w384dp-h832dp-450dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RecapTest {
    private final Context c = RuntimeEnvironment.getApplication();

    private static Store.Slide slide(String text) {
        Store.Slide s = new Store.Slide();
        s.uri = "content://none/" + text;
        s.text = text;
        return s;
    }

    private static String texts(View v) {
        if (v instanceof TextView) return ((TextView) v).getText() + "\n";
        StringBuilder b = new StringBuilder();
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) b.append(texts(((ViewGroup) v).getChildAt(i)));
        return b.toString();
    }

    private static <T extends View> T find(View v, Class<T> type) {
        if (type.isInstance(v)) return type.cast(v);
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                T hit = find(((ViewGroup) v).getChildAt(i), type);
                if (hit != null) return hit;
            }
        return null;
    }

    @Test public void yearsAreKeptApart() {
        Store.Slide a = slide("a");
        a.x = 0.25f;
        a.y = 0.1f;
        Store.save(c, 2024, Arrays.asList(a, slide("b")));
        Store.save(c, 2026, Arrays.asList(slide("c")));
        Store.save(c, 2025, new ArrayList<>());
        assertEquals(Arrays.asList(2026, 2024), Store.years(c));
        assertEquals(2, Store.load(c, 2024).size());
        assertEquals(0.25f, Store.load(c, 2024).get(0).x, 0);
        assertEquals(0.1f, Store.load(c, 2024).get(0).y, 0);
    }

    @Test public void oldRecapBecomes2026() {
        Store.prefs(c).edit().putString("slides", "[{\"uri\":\"u\",\"video\":false,\"text\":\"hi\",\"font\":\"serif\",\"size\":20,\"color\":-1}]")
                .putString("music", "app:x").commit();
        Store.migrate(c);
        Store.migrate(c);
        assertEquals("hi", Store.load(c, 2026).get(0).text);
        assertEquals("app:x", Store.music(c, 2026));
    }

    @Test public void lastYearOpensAgainAfterRestart() {
        Store.save(c, 2024, Arrays.asList(slide("lake")));
        Store.prefs(c).edit().putInt("year", 2024).commit();
        try (ActivityController<Main> m = Robolectric.buildActivity(Main.class).setup().visible()) {
            String all = texts(m.get().getWindow().getDecorView());
            assertTrue(all, all.contains("Recap 2024"));
            assertTrue(all, all.contains("Past years"));
            assertTrue(all, all.contains("lake"));
        }
    }

    @Test public void dragMovesTextAndSavesItWithoutLosingNewSlides() {
        Store.save(c, 2024, Arrays.asList(slide("move me")));
        try (ActivityController<Edit> e = Robolectric.buildActivity(Edit.class,
                new Intent().putExtra("year", 2024).putExtra("i", 0)).setup().visible()) {
            CaptionView v = find(e.get().getWindow().getDecorView(), CaptionView.class);
            assertTrue(v.getWidth() > 0);
            touch(v, MotionEvent.ACTION_DOWN, 500, 1500);
            touch(v, MotionEvent.ACTION_MOVE, 500, 1500 - v.getHeight() / 2f);
            touch(v, MotionEvent.ACTION_UP, 500, 1500 - v.getHeight() / 2f);
            Store.save(c, 2024, Arrays.asList(slide("move me"), slide("added meanwhile")));
            e.pause();
        }
        List<Store.Slide> now = Store.load(c, 2024);
        assertEquals(2, now.size());
        assertEquals(0.35f, now.get(0).y, 0.01);
        assertEquals(0.5f, now.get(0).x, 0.01);
    }

    @Test public void recapWaitsForTheMusicApp() {
        Store.save(c, 2024, Arrays.asList(slide("x")));
        Store.prefs(c).edit().putString("music-2024", "app:com.example.music").commit();
        Intent i = new Intent().putExtra("year", 2024);
        android.media.AudioManager a = c.getSystemService(android.media.AudioManager.class);

        org.robolectric.Shadows.shadowOf(a).setIsMusicActive(false);
        try (ActivityController<Player> p = Robolectric.buildActivity(Player.class, i).setup().visible()) {
            assertNull(ShadowDialog.getLatestDialog());
            ShadowLooper.idleMainLooper(8, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue("says that no music plays", ShadowDialog.getLatestDialog().isShowing());
            p.pause(); // off to the music app, where a song is started
            org.robolectric.Shadows.shadowOf(a).setIsMusicActive(true);
            p.resume();
            ShadowLooper.idleMainLooper();
            assertFalse(ShadowDialog.getLatestDialog().isShowing());
        }
    }

    private static void touch(View v, int action, float x, float y) {
        long t = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(t, t, action, x, y, 0);
        v.dispatchTouchEvent(e);
        e.recycle();
    }

    @Test public void textNeverLeavesTheFrame() {
        assertEquals(0.1f, CaptionView.inside(-3, 200, 1000), 1e-6);
        assertEquals(0.9f, CaptionView.inside(3, 200, 1000), 1e-6);
        assertEquals(0.5f, CaptionView.inside(0.9f, 5000, 1000), 1e-6);
    }

    @Test public void everyScreenOpensInEveryLanguage() {
        Store.save(c, 2024, Arrays.asList(slide("x")));
        for (String lang : Settings.LANGS) {
            Store.prefs(c).edit().putString("lang", lang).putInt("accent", 3).putInt("year", 2024).commit();
            Intent i = new Intent().putExtra("year", 2024).putExtra("i", 0);
            Robolectric.buildActivity(Main.class).setup().visible().close();
            Robolectric.buildActivity(Settings.class).setup().visible().close();
            Robolectric.buildActivity(Edit.class, i).setup().visible().close();
            Robolectric.buildActivity(Player.class, i).setup().visible().close();
        }
    }
}
