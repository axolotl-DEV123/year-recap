package app.yearrecap;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.TextView;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;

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

    /** A pretend music app with one loaded song that records the orders it gets. */
    private void musicApp(String title, List<String> orders) {
        Class<?> link = ReflectionHelpers.loadClass(getClass().getClassLoader(), "android.media.session.ISessionController");
        Object recorder = java.lang.reflect.Proxy.newProxyInstance(link.getClassLoader(), new Class<?>[]{link}, (p, m, args) -> {
            if (Arrays.asList("play", "pause", "seekTo", "playFromSearch").contains(m.getName()))
                orders.add(m.getName() + Arrays.asList(args).subList(1, args.length)); // args[0] is our package name
            return m.getName().equals("asBinder") ? new android.os.Binder() : ReflectionHelpers.defaultValueForType(m.getReturnType().getName());
        });
        MediaSession.Token token = ReflectionHelpers.callConstructor(MediaSession.Token.class,
                ReflectionHelpers.ClassParameter.from(int.class, 1), new ReflectionHelpers.ClassParameter(link, recorder));
        MediaController m = new MediaController(c, token);
        ShadowMediaController s = Shadows.shadowOf(m);
        s.setPackageName("com.example.music");
        s.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Band").build());
        s.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 60000, 1)
                .setActions(PlaybackState.ACTION_PLAY_FROM_SEARCH).build());
        Shadows.shadowOf(c.getSystemService(MediaSessionManager.class)).addController(m);
        Shadows.shadowOf(c.getSystemService(android.app.NotificationManager.class))
                .setNotificationListenerAccessGranted(Song.id(c), true);
    }

    @Test public void songFromMusicAppIsSelectedAndShown() {
        List<String> orders = new ArrayList<>();
        musicApp("Sun", orders);
        Store.prefs(c).edit().putInt("year", 2024).putString("music-2024", "app:com.example.music").putInt("pick", 2).commit();
        try (ActivityController<Main> m = Robolectric.buildActivity(Main.class).setup().visible()) {
            assertEquals("Sun – Band", Store.song(c, 2024));
            assertTrue(texts(m.get().getWindow().getDecorView()).contains("♪ Sun – Band"));
            assertEquals(Arrays.asList("pause[]"), orders);
            assertEquals(0, Store.prefs(c).getInt("pick", 0));
        }
    }

    @Test public void recapStartsTheSongFromTheBeginning() {
        List<String> orders = new ArrayList<>();
        musicApp("Sun", orders);
        play("Sun – Band");
        assertEquals(Arrays.asList("seekTo[0]", "play[]"), orders.subList(0, 2));
        assertNull(ShadowDialog.getLatestDialog());
    }

    @Test public void songStartsAtTheChosenPoint() {
        List<String> orders = new ArrayList<>();
        musicApp("Sun", orders);
        Store.prefs(c).edit().putInt("start-2024", 45).commit();
        play("Sun – Band");
        assertEquals(Arrays.asList("seekTo[45000]", "play[]"), orders.subList(0, 2));
    }

    @Test public void photoTimeFallsBackToTheSettings() {
        Store.prefs(c).edit().putInt("seconds", 7).commit();
        Store.Slide own = slide("a");
        own.seconds = 2;
        Store.save(c, 2024, Arrays.asList(own, slide("b")));
        assertEquals(2, Store.seconds(c, Store.load(c, 2024).get(0)));
        assertEquals(7, Store.seconds(c, Store.load(c, 2024).get(1)));
    }

    @Test public void serviceCanPlayInABrowser() {
        android.content.pm.ResolveInfo brave = new android.content.pm.ResolveInfo();
        brave.activityInfo = new android.content.pm.ActivityInfo();
        brave.activityInfo.packageName = "com.brave.browser";
        brave.activityInfo.name = "Browser";
        Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_VIEW,
                android.net.Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE), brave);
        Shadows.shadowOf(c.getSystemService(android.app.NotificationManager.class))
                .setNotificationListenerAccessGranted(Song.id(c), true);
        Store.prefs(c).edit().putInt("year", 2024).commit();
        try (ActivityController<Main> m = Robolectric.buildActivity(Main.class).setup().visible()) {
            ReflectionHelpers.callInstanceMethod(m.get(), "music");
            choose(4); // YouTube Music
            choose(0); // its app is not installed, so Brave comes first
            assertEquals("app:com.brave.browser", Store.music(c, 2024));
            Intent open = Shadows.shadowOf(m.get()).getNextStartedActivity();
            assertEquals("com.brave.browser", open.getPackage());
            assertEquals("https://music.youtube.com", open.getDataString());
        }
    }

    private static void choose(int row) {
        android.widget.ListView l = ((android.app.AlertDialog) ShadowDialog.getLatestDialog()).getListView();
        l.performItemClick(null, row, row);
        ShadowLooper.idleMainLooper();
    }

    @Test public void otherSongLoadedIsReplacedByTheChosenOne() {
        List<String> orders = new ArrayList<>();
        musicApp("Rain", orders);
        play("Sun – Band");
        assertEquals("playFromSearch[Sun Band, null]", orders.get(0));
        assertTrue("never starts with the wrong song", ShadowDialog.getLatestDialog().isShowing());
    }

    private void play(String song) {
        Store.save(c, 2024, Arrays.asList(slide("x")));
        Store.prefs(c).edit().putString("music-2024", "app:com.example.music").putString("song-2024", song).commit();
        Robolectric.buildActivity(Player.class, new Intent().putExtra("year", 2024)).setup().visible();
        ShadowLooper.idleMainLooper(8, java.util.concurrent.TimeUnit.SECONDS);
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
