# Google Dialer Patches

Patches compatible with Morphe for Google Phone (`com.google.android.dialer`).

Adapted from [MoHamed-B-M/Google-phone-enhancement](https://github.com/MoHamed-B-M/Google-phone-enhancement) (GPLv3), scoped strictly to `com.google.android.dialer` as a clean baseline for enhancements.

## Patches list

<!-- PATCHES_START -->
> **[v1.0.0](https://github.com/imhiccup7/Google-Dialer-Patches/releases/tag/v1.0.0)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**7 patches** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Google Phone**](PATCHES.md#google-phone-comgoogleandroiddialer) | 7 | `251.0.1043207106-publicbeta-downloadable`, `experimental 249.0.1032220020-publicbeta-pixel2026`, `248.0.1033038984-downloadable`, `248.0.1022333004` | [`com.google.android.dialer`](https://play.google.com/store/apps/details?id=com.google.android.dialer) |
<!-- PATCHES_END -->

## Building locally

- Run `./gradlew :patches:buildAndroid` (also runs `checkAndroidApi` against Android API 26)
- Run `./gradlew :patches:generatePatchesList` to regenerate `patches-list.json`
- Refresh `PATCHES.md` and the table above with:
  ```bash
  python3 .github/scripts/generate_patches_readme.py imhiccup7/Google-Dialer-Patches main patches-list.json README.md PATCHES.md
  ```
- Built `.mpp` bundles are written to `patches/build/libs/patches-*.mpp`

## License

Licensed under the [GNU General Public License v3.0](LICENSE). See [NOTICE](NOTICE) for project naming restrictions from upstream.
