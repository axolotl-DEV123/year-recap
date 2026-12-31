package app.yearrecap;

import android.app.AlertDialog;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.concurrent.*;

/** Plays the recap full screen. Tap pauses and resumes. */
public class Player extends Base {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable next = () -> show(this.at + 1);
    private List<Store.Slide> slides;
    private ImageView image;
    private VideoView video;
    private CaptionView text;
    private int year;
    private LinearLayout end;
    private Export export;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private String music;
    private MediaPlayer track;
    private boolean trackReady, running, userPaused, photoReady, videoLost;
    private int at = -1, videoPos;
    private long left, since;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        year = getIntent().getIntExtra("year", 0);
        slides = Store.load(this, year);
        music = Store.music(this, year);
        audio = getSystemService(AudioManager.class);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        image = new ImageView(this);
        video = new VideoView(this);
        text = new CaptionView(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));
        root.addView(text, new FrameLayout.LayoutParams(-1, -1));
        end = column();
        end.setGravity(Gravity.CENTER);
        end.setBackgroundColor(Color.BLACK);
        end.setVisibility(View.GONE);
        end.addView(button(R.string.download_as, v -> download()), dp(240), -2);
        end.addView(button(R.string.again, v -> {
            end.setVisibility(View.GONE);
            userPaused = false;
            show(0);
            run(true);
        }), dp(240), -2);
        end.addView(button(R.string.close, v -> finish()), dp(240), -2);
        root.addView(end, new FrameLayout.LayoutParams(-1, -1));
        root.setOnClickListener(v -> {
            if (ended()) return;
            userPaused = running;
            run(!running);
            if (!running) Toast.makeText(this, R.string.paused, Toast.LENGTH_SHORT).show();
        });
        setContentView(root);

        // With music on, videos are silent and must not take sound away from the music.
        if (!music.isEmpty()) video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
        video.setOnPreparedListener(m -> { if (!music.isEmpty()) m.setVolume(0, 0); });
        video.setOnCompletionListener(m -> show(at + 1));
        video.setOnErrorListener((m, a, c) -> { skip(null); return true; });
        if (!music.isEmpty() && !music.startsWith("app:")) openTrack();
        show(0);
    }

    private void openTrack() {
        AudioAttributes attr = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attr)
                .setOnAudioFocusChangeListener(f -> {
                    if (f == AudioManager.AUDIOFOCUS_LOSS || f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        userPaused = true; // a call or another player took over; tap to go on
                        run(false);
                    }
                }, h).build();
        track = new MediaPlayer();
        track.setAudioAttributes(attr);
        track.setLooping(true);
        track.setOnPreparedListener(m -> { trackReady = true; if (running) m.start(); });
        track.setOnErrorListener((m, a, c) -> { trackFailed(null); return true; });
        try {
            track.setDataSource(this, Uri.parse(music));
            track.prepareAsync();
        } catch (Exception e) { trackFailed(e); }
    }

    private void trackFailed(Exception e) {
        Log.w("YearRecap", "track", e);
        trackReady = false;
        toast(getString(R.string.no_track));
    }

    private void skip(Exception e) {
        Log.w("YearRecap", "slide " + at, e);
        toast(getString(R.string.missing));
        show(at + 1);
    }

    private void show(int n) {
        h.removeCallbacks(next);
        photoReady = false;
        videoPos = 0;
        video.stopPlayback();
        if (n >= slides.size()) {
            run(false);
            end.setVisibility(View.VISIBLE);
            return;
        }
        at = n;
        Store.Slide s = slides.get(n);
        if (s.video) {
            image.setVisibility(View.GONE);
            video.setVisibility(View.VISIBLE);
            text.show(s);
            video.setVideoURI(Uri.parse(s.uri)); // a missing file skips ahead before this returns
            if (at == n && running) video.start();
            return;
        }
        io.execute(() -> {
            try {
                Bitmap b = Store.photo(this, s.uri);
                runOnUiThread(() -> { if (at == n && !isDestroyed()) photo(s, b); });
            } catch (Exception e) { runOnUiThread(() -> { if (at == n && !isDestroyed()) skip(e); }); }
        });
    }

    private void photo(Store.Slide s, Bitmap b) {
        video.setVisibility(View.GONE);
        image.setVisibility(View.VISIBLE);
        image.setImageBitmap(b);
        image.setAlpha(0f);
        image.animate().alpha(1f).setDuration(400);
        text.show(s);
        photoReady = true;
        left = Store.seconds(this) * 1000L;
        if (running) arm();
    }

    private boolean ended() { return end.getVisibility() == View.VISIBLE; }

    private void download() {
        String[] names = {getString(R.string.fmt_phone), getString(R.string.fmt_wide), getString(R.string.fmt_small)};
        int[][] sizes = {{1080, 1920}, {1920, 1080}, {720, 1280}};
        new AlertDialog.Builder(this).setTitle(R.string.download_as).setItems(names, (d, i) -> {
            if (music.startsWith("app:")) toast(getString(R.string.app_music_skipped));
            export = new Export(this, year, sizes[i][0], sizes[i][1]);
            export.start();
        }).show();
    }

    private void arm() {
        since = SystemClock.uptimeMillis();
        h.postDelayed(next, left);
    }

    /** Runs or pauses the photo timer, the video and the music together. */
    private void run(boolean on) {
        if (on == running) return;
        running = on;
        boolean v = slides.get(at).video;
        if (on) {
            if (photoReady) arm();
            if (v) {
                if (videoLost) video.seekTo(videoPos);
                video.start();
            }
            videoLost = false;
        } else {
            h.removeCallbacks(next);
            if (photoReady) left = Math.max(0, left - (SystemClock.uptimeMillis() - since));
            if (v) { videoPos = video.getCurrentPosition(); video.pause(); }
        }
        if (music.startsWith("app:")) {
            int key = on ? KeyEvent.KEYCODE_MEDIA_PLAY : KeyEvent.KEYCODE_MEDIA_PAUSE;
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        } else if (track != null) {
            if (on) audio.requestAudioFocus(focus);
            if (trackReady) { if (on) track.start(); else track.pause(); }
        }
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!userPaused && !ended()) run(true);
    }

    @Override protected void onPause() {
        super.onPause();
        run(false);
    }

    @Override protected void onStop() {
        super.onStop();
        videoLost = true; // the hidden screen frees the video; continue from videoPos later
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (export != null) export.cancel();
        video.stopPlayback();
        if (track != null) { track.release(); audio.abandonAudioFocusRequest(focus); }
    }
}
