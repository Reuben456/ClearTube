# ClearTube

An ad-free YouTube client for Android with SponsorBlock, background play and a cinematic, touch-first UI.

- No ads: streams are extracted with NewPipeExtractor and played with ExoPlayer
- SponsorBlock auto-skip, Return YouTube Dislike, chapters, quality up to 8K
- Background playback, picture-in-picture, queue, autoplay and sleep timer
- Works without an account (subscriptions and history stay on the device), with optional Google sign-in

**Built with:** Kotlin · Jetpack Compose · Media3 / ExoPlayer · Room · NewPipeExtractor

## Build

```
./gradlew assembleRelease
```

Needs JDK 17 and the Android SDK (or open the folder in Android Studio).

**Optional Google sign-in:** create a Google Cloud project, enable YouTube Data API v3, and make an OAuth client of type "TVs and Limited Input devices". Paste its ID and secret into Account in the app.
