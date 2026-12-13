# LYRA Android build

The LYRA integration is built as a native Android APK. The original LYRA HTML/CSS/JS is packaged in the app's assets and hosted by an Android WebView; Agent execution remains in the native Kotlin layer.

## Local debug build

```bash
./gradlew :app:assembleFullDebug
```

The debug APK is written to:

```
app/build/outputs/apk/full/debug/
```

The GitHub Actions workflow `LYRA Android build` runs this task on pushes to `feat/lyra-agent-chat` and `feat/lyra-personal-agent` and uploads the debug APK as a 14-day artifact.

A distributable release APK still needs the project's release signing keystore. Do not publish an unsigned or debug-signed build as an update to an existing signed installation.
