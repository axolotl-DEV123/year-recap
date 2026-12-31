package app.yearrecap;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.widget.*;
import androidx.annotation.OptIn;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Renders the recap to an MP4 and puts it in the gallery. */
// shortcut: runs inside the open screen; move it to a foreground service if exports must survive leaving the app.
@OptIn(markerClass = UnstableApi.class)
class Export {
    private final Base ui;
    private final int year, w, h;
    private final String music;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final File file;
    private Transformer transformer;
    private AlertDialog dialog;
    private ProgressBar bar;
    private volatile boolean cancelled;

    /** music is the uri of an audio file, or "" to keep the sound of the videos. */
    Export(Base ui, int year, String music, int w, int h) {
        this.ui = ui;
        this.year = year;
        this.music = music;
        this.w = w;
        this.h = h;
        file = new File(ui.getCacheDir(), "export.mp4");
    }

    void start() {
        bar = new ProgressBar(ui, null, android.R.attr.progressBarStyleHorizontal);
        bar.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(8));
        bar.setIndeterminate(true);
        dialog = new AlertDialog.Builder(ui).setMessage(R.string.exporting).setView(bar).setCancelable(false)
                .setNegativeButton(android.R.string.cancel, (d, i) -> cancel()).show();
        new Thread(() -> {
            List<Store.Slide> found = new ArrayList<>(), all = Store.load(ui, year);
            for (Store.Slide s : all) if (readable(s.uri)) found.add(s);
            main.post(() -> {
                if (cancelled) return;
                if (found.size() < all.size()) ui.toast(ui.getString(R.string.missing));
                if (found.isEmpty()) failed(null); else render(found);
            });
        }).start();
    }

    void cancel() {
        cancelled = true;
        main.removeCallbacksAndMessages(null);
        if (transformer != null) transformer.cancel();
        dialog.dismiss();
        file.delete();
    }

    private boolean readable(String uri) {
        try (ParcelFileDescriptor f = ui.getContentResolver().openFileDescriptor(Uri.parse(uri), "r")) {
            return f != null;
        } catch (Exception e) { Log.w("YearRecap", "export skips a file", e); return false; }
    }

    private void render(List<Store.Slide> slides) {
        boolean track = !music.isEmpty();
        if (track && !readable(music)) {
            ui.toast(ui.getString(R.string.no_track));
            track = false;
        }
        List<EditedMediaItem> items = new ArrayList<>();
        for (Store.Slide s : slides) {
            MediaItem.Builder m = new MediaItem.Builder().setUri(s.uri);
            if (!s.video) m.setImageDurationMs(Store.seconds(ui, s) * 1000L);
            List<Effect> effects = new ArrayList<>();
            effects.add(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT));
            if (!s.text.isEmpty()) effects.add(new OverlayEffect(Collections.singletonList(new Caption(s))));
            EditedMediaItem.Builder e = new EditedMediaItem.Builder(m.build()).setRemoveAudio(track || !s.video)
                    .setEffects(new Effects(Collections.emptyList(), effects));
            if (!s.video) e.setFrameRate(30);
            items.add(e.build());
        }
        List<EditedMediaItemSequence> parts = new ArrayList<>();
        // Without a track, photos need silence so that the sound of later videos stays in place.
        parts.add(new EditedMediaItemSequence.Builder(items).experimentalSetForceAudioTrack(!track).build());
        if (track) parts.add(new EditedMediaItemSequence.Builder(
                new EditedMediaItem.Builder(new MediaItem.Builder().setUri(music).setClippingConfiguration(
                        new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(songStart()).build()).build()).setRemoveVideo(true).build())
                .setIsLooping(true).build());
        Composition c = new Composition.Builder(parts)
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build();
        transformer = new Transformer.Builder(ui).setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(new Transformer.Listener() {
                    @Override public void onCompleted(Composition x, ExportResult r) { save(); }
                    @Override public void onError(Composition x, ExportResult r, ExportException e) { failed(e); }
                }).build();
        transformer.start(c, file.getPath());
        progress();
    }

    /** Milliseconds into the song, or 0 if the song is not that long. */
    private long songStart() {
        long at = Store.songStart(ui, year) * 1000L;
        if (at == 0 || !music.equals(Store.music(ui, year))) return 0; // a file picked only for this video
        try (android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever()) {
            m.setDataSource(ui, Uri.parse(music));
            String length = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            return length != null && at < Long.parseLong(length) ? at : 0;
        } catch (Exception e) { Log.w("YearRecap", "song length", e); return 0; }
    }

    private void progress() {
        ProgressHolder p = new ProgressHolder();
        if (transformer.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) {
            bar.setIndeterminate(false);
            bar.setProgress(p.progress);
        }
        main.postDelayed(this::progress, 500);
    }

    private void failed(Exception e) {
        Log.e("YearRecap", "export", e);
        cancel();
        ui.toast(ui.getString(R.string.export_failed));
    }

    private void save() {
        main.removeCallbacksAndMessages(null);
        new Thread(() -> {
            ContentResolver r = ui.getContentResolver();
            Uri out = null;
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.DISPLAY_NAME, "Year Recap " + year + " saved "
                        + new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(new Date()) + ".mp4");
                v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Year Recap");
                v.put(MediaStore.Video.Media.IS_PENDING, 1);
                out = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
                try (InputStream i = new FileInputStream(file); OutputStream o = r.openOutputStream(out)) {
                    byte[] b = new byte[1 << 16];
                    for (int n; (n = i.read(b)) > 0; ) {
                        if (cancelled) throw new IOException("cancelled");
                        o.write(b, 0, n);
                    }
                }
                v.clear();
                v.put(MediaStore.Video.Media.IS_PENDING, 0);
                r.update(out, v, null, null);
                main.post(() -> {
                    file.delete();
                    dialog.dismiss();
                    ui.toast(ui.getString(R.string.saved));
                });
            } catch (Exception e) {
                if (out != null) r.delete(out, null, null);
                if (!cancelled) main.post(() -> failed(e));
            }
        }).start();
    }

    /** The slide's text as a picture, drawn only while its slide renders to save memory. */
    private class Caption extends BitmapOverlay {
        private final Store.Slide s;
        private Bitmap words;
        private OverlaySettings place;

        Caption(Store.Slide s) { this.s = s; }

        /** Lays the text out as on this screen, then enlarges it to the size of the video. */
        private void draw() {
            android.util.DisplayMetrics m = ui.getResources().getDisplayMetrics();
            float scale = Math.min(w, h) / (float) Math.min(m.widthPixels, m.heightPixels);
            int fw = Math.round(w / scale), fh = Math.round(h / scale);
            CaptionView v = new CaptionView(ui);
            v.show(s);
            v.measure(View.MeasureSpec.makeMeasureSpec(fw, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(fh, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, fw, fh);
            TextView t = v.text;
            words = Bitmap.createBitmap((int) Math.ceil(t.getWidth() * scale), (int) Math.ceil(t.getHeight() * scale),
                    Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(words);
            c.scale(scale, scale);
            t.draw(c);
            // Video coordinates run from -1 to 1, with 1 at the right and at the top.
            place = new StaticOverlaySettings.Builder().setBackgroundFrameAnchor(
                    (t.getLeft() + t.getRight()) / (float) fw - 1, 1 - (t.getTop() + t.getBottom()) / (float) fh).build();
        }

        @Override public Bitmap getBitmap(long timeUs) {
            if (words == null) draw();
            return words;
        }

        @Override public OverlaySettings getOverlaySettings(long timeUs) {
            if (words == null) draw();
            return place;
        }

        @Override public void release() throws VideoFrameProcessingException {
            super.release();
            words = null;
        }
    }
}
