# Year Recap

Android app that turns the photos and videos of a year into a full-screen recap.

- Add many photos and videos at once, sorted oldest first
- Text on each slide: size, color, font, and drag it to any place
- Music from an audio file, or a song picked in a music app (Amazon Music, Spotify, YouTube Music and others, in its app or in a browser such as Brave) that starts with the recap
- One recap per year; **Past years** lists the ones already made
- **Download as…** at the end saves an MP4: phone, wide or small
- Settings: seconds per photo (or set it on a single photo), where the song starts, app color, language (English, German, French, Spanish, Dutch)

Songs from a music app are copy-protected and cannot go into the MP4. The app then offers to use an audio file for the video.

## Install

Download the APK from [Releases](../../releases) and open it on the phone. Android 10 or newer.

## Build

Needs JDK 17 or newer and the Android SDK.

```
./gradlew assembleRelease testReleaseUnitTest
```

The APK is written to `build/outputs/apk/release/`.
