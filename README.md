# Google Dialer Patches

Patches compatible with Morphe for Google Phone (`com.google.android.dialer`).

**Supported versions:** `251.0.1043207106-publicbeta-downloadable`, `249.0.1032220020-publicbeta-pixel2026` (experimental), `248.0.1033038984-downloadable`, `248.0.1022333004`

| Patch | Default | Description |
|---|---|---|
| **Do not require telephony hardware (optional)** | Off | Sets `android:required="false"` on `<uses-feature android:name="android.hardware.telephony" />` when declared. |
| **Enable call recording for all calls** | On | Unlocks built-in call recording and geofence checks, and makes 'Numbers not in your contacts' auto-record all calls (including saved contacts). |
| **Handle rejected DroidGuard connection (clone crash fix)** | Off | Reports a rejected DroidGuard broker connection as `DEVELOPER_ERROR` instead of crashing a renamed clone. |
| **Incoming call speed and delay reduction** | On | Skips non-critical caller ID, spam, photo, remote flag and DroidGuard waits and caps identifiable incoming-call delays at 50 ms. |
| **Material 3 in-call buttons and end-call press effect** | On | Adds safe ripple, pressed state and touch-target styling to in-call and end-call buttons, with pressed scale feedback. |
| **Optional ShizuCallRecorder gate + redirect (experimental)** | Off | Enables Google Phone's manual recording gate and redirects the Record action to ShizuCallRecorder when a unique call site is found. |
| **Performance and UI smoothness** | On | Skips non-critical blur work, halves animation scales and durations without setting them to zero, and avoids blocking contact sync on startup. |
| **Remove dialer support library declaration (optional)** | Off | Removes `<uses-library android:name="com.google.android.dialer.support" />` from the manifest when present. |

## Build

```bash
./gradlew :patches:buildAndroid :patches:generatePatchesList
```

Built `.mpp` bundles are written to `patches/build/libs/patches-*.mpp`.

## License

[GPLv3](LICENSE). See [NOTICE](NOTICE).
