package app.yearrecap;

import android.app.NotificationManager;
import android.content.*;
import android.media.MediaMetadata;
import android.media.session.*;
import android.service.notification.NotificationListenerService;

/**
 * Sees and controls the song in a music app. Android allows that only to apps with notification access, which needs
 * this service to exist. It does nothing, and the manifest asks Android to send it no notifications.
 */
public class Song extends NotificationListenerService {
    static ComponentName id(Context c) { return new ComponentName(c, Song.class); }

    static boolean allowed(Context c) {
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(id(c));
    }

    /** The player of a music app, or null while that app has none or access is off. */
    static MediaController player(Context c, String app) {
        if (!allowed(c)) return null;
        for (MediaController m : c.getSystemService(MediaSessionManager.class).getActiveSessions(id(c)))
            if (m.getPackageName().equals(app)) return m;
        return null;
    }

    /** "Title – Artist" of the loaded song, or "" if there is none. */
    static String name(MediaController m) {
        MediaMetadata d = m == null ? null : m.getMetadata();
        String title = d == null ? null : d.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null || title.isEmpty()) return "";
        String artist = d.getString(MediaMetadata.METADATA_KEY_ARTIST);
        return artist == null || artist.isEmpty() ? title : title + " – " + artist;
    }
}
