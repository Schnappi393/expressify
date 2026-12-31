# Building Expressify

## Requirements
- JDK 17 or newer and the Android SDK (API 37)
- The Spotify App Remote SDK 0.8.0, which is not part of this repository

## Steps
1. Download `spotify-app-remote-release-0.8.0.aar` from the [Spotify Android SDK releases](https://github.com/spotify/android-sdk/releases) and place it in `app/libs/`.
2. Build the app:
   ```bash
   ./gradlew assembleDebug
   ```
   The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
3. In your own Spotify app (see [Set Up Your Own Free Spotify Client ID](../README.md#2-set-up-your-own-free-spotify-client-id)), register the SHA-1 fingerprint of **your** signing key instead of the one from the README. For debug builds:
   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android
   ```

An APK you build yourself is signed with your key, so it can't be installed over a release from this repository. Uninstall the release first.

## Tests
```bash
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```
Run the second command on an emulator: it uses the same package name as the installed app.
