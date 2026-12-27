# Google Dialer Patches

Patches compatible with Morphe for Google Phone (`com.google.android.dialer`).

[**Add to Morphe**](https://morphe.software/add-source?github=imhiccup7/Google-Dialer-Patches&name=Google%20Dialer%20Patches) · [Releases](https://github.com/imhiccup7/Google-Dialer-Patches/releases)

**Supported versions:** `250.0.1037633866`, `251.0.1043207106-publicbeta-downloadable` (experimental, omits Call recording Settings UI), `249.0.1032220020-publicbeta-pixel2026` (experimental), `248.0.1033038984-downloadable`, `248.0.1022333004`

## Add to Morphe

1. Install [Morphe Manager](https://github.com/MorpheApp/morphe-manager/releases).
2. Tap **[Add to Morphe](https://morphe.software/add-source?github=imhiccup7/Google-Dialer-Patches&name=Google%20Dialer%20Patches)**, or add `https://github.com/imhiccup7/Google-Dialer-Patches` as a source.
3. Patch a supported Google Phone APK (`250.0.1037633866` recommended — `251.0.1043207106-publicbeta-downloadable` omits the Call recording Settings UI). To import a local file instead, pick `patches-*.mpp` from [Releases](https://github.com/imhiccup7/Google-Dialer-Patches/releases) under **Sources → + → Local**.
4. After installing, open **Phone Settings → Call recording** and turn on **Numbers not in your contacts** to auto-record all eligible calls (including saved contacts).

> **Note:** Built-in call recording uses Android's privileged `CAPTURE_AUDIO_OUTPUT` permission (`VOICE_CALL`, `VOICE_DOWNLINK`, `VOICE_UPLINK`). Re-signed or cloned non-root APKs lose that permission and fail with *"Recording failed."* — use root mounting (without cloning) to keep privileged permissions, or use ShizuCallRecorder on non-root devices.

## Patches

| Patch | Default | Description |
|---|---|---|
| **Do not require telephony hardware (optional)** | Off | Sets `android:required="false"` on `<uses-feature android:name="android.hardware.telephony" />` when declared. |
| **Enable call recording for all calls** | On | Unlocks built-in call recording and geofence checks, and makes 'Numbers not in your contacts' auto-record all calls (including saved contacts). |
| **Handle rejected DroidGuard connection (clone crash fix)** | Off | Reports a rejected DroidGuard broker connection as `DEVELOPER_ERROR` instead of crashing a renamed clone. |
| **Optional ShizuCallRecorder gate + redirect (experimental)** | Off | Enables Google Phone's manual recording gate and redirects the Record action to ShizuCallRecorder when a unique call site is found. |
| **Remove dialer support library declaration (optional)** | Off | Removes `<uses-library android:name="com.google.android.dialer.support" />` from the manifest when present. |
| **Use beep instead of recording announcement** | On | Plays Google Phone's built-in start/end beep tone instead of the spoken call recording announcement. |
| **Use vertical swipe for incoming calls** | On | Restores the legacy swipe-up to answer and swipe-down to decline gesture instead of horizontal swipe (also replaces Single tap). |

## Build

```bash
./gradlew :patches:buildAndroid :patches:generatePatchesList
```

Built `.mpp` bundles are written to `patches/build/libs/patches-*.mpp`.

## License

[GPLv3](LICENSE). See [NOTICE](NOTICE).
