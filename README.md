# Nova

Android player that speaks the Stremio add-on protocol (manifest, catalog, meta, stream, subtitles).

The full source is stored in `source/` as base64 chunks of a `.tar.xz`, because the project was handed over as an archive. The workflow in `.github/workflows/build.yml` concatenates the chunks, verifies the sha256, unpacks and builds `assembleDebug`, then attaches the APK to a release.

## Build locally

Unpack `source/*.b64` (see the workflow), then from the `Nova` folder:

```
gradle wrapper   # once, to generate the wrapper
gradle assembleDebug
```

APK ends up in `app/build/outputs/apk/debug/`.

## Release download

Every build publishes `app-debug.apk` on the Releases page.
