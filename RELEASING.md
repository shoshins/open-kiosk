# Releasing

Releases are built, signed and published by
[`.github/workflows/release.yml`](.github/workflows/release.yml) when a
version tag is pushed. The APK lands on the
[Releases page](https://github.com/shoshins/open-kiosk/releases), and the
latest one is always at:

```
https://github.com/shoshins/open-kiosk/releases/latest/download/open-kiosk.apk
```

## One-time setup: the signing key

Android only installs an update if it is signed with the same key as the
installed app, so this key must be kept safe for the life of the project.
**Back it up somewhere other than this machine. Never commit it.**

1. Create the key (you will be asked for passwords; use a password manager):

   ```bash
   keytool -genkeypair -v -keystore open-kiosk-release.jks \
     -alias open-kiosk -keyalg RSA -keysize 4096 -validity 10000
   ```

2. In the repository: **Settings → Secrets and variables → Actions → New
   repository secret**, add:

   | Secret | Value |
   |---|---|
   | `OPEN_KIOSK_KEYSTORE_BASE64` | output of `base64 -i open-kiosk-release.jks` |
   | `OPEN_KIOSK_KEYSTORE_PASSWORD` | the keystore password |
   | `OPEN_KIOSK_KEY_ALIAS` | `open-kiosk` |
   | `OPEN_KIOSK_KEY_PASSWORD` | the key password |

On Google Play this is also the upload key; see
[Publishing on Google Play](#publishing-on-google-play).

## Cutting a release

1. Update `CHANGELOG.md`: move the `Unreleased` items under the new version.
2. Either create the release in GitHub (**Releases → Draft a new release**,
   new tag such as `v1.0.0`, **Publish**), or push just a tag:

   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```

Either way the **Release** workflow builds, signs and attaches the APK. If
the release already exists it adds the files to it; otherwise it creates it.

To rebuild the files of an existing release, run the workflow by hand:
**Actions → Release → Run workflow**, with the tag (for example `v1.0.0`).

The workflow derives `versionName` from the tag (`1.0.0`) and `versionCode`
as `major × 10000 + minor × 100 + patch` (`10000` for `1.0.0`), so versions must only go
up. Each release carries a versioned APK, a fixed-name `open-kiosk.apk`, and
`SHA256SUMS`.

## Publishing on Google Play

The listing text and graphics are in
[`fastlane/metadata/android/en-US`](fastlane/metadata/android/en-US). Upload
the versioned `.aab` from the release; Google Play does not take the APK.

**Choose the app signing key before the first rollout.** With a key generated
by Google, the Play version and the APK from the Releases page have different
signatures, so neither can update the other. To keep them interchangeable,
give Play App Signing the existing release key instead.

Answers for the **App content** forms (check them against the current
questions before submitting):

| Form | Answer |
|---|---|
| Privacy policy | `https://open-kiosk.shoshins.com/privacy.html` |
| Ads | No |
| App access | No login. Reviewers can enter `https://open-kiosk.shoshins.com/` as the dashboard URL. Settings: tap the top-left corner five times within three seconds, then choose a PIN. |
| Target audience | 18 and over; not directed at children |
| Data safety | Nothing is sent to the developer. MQTT and REST are off by default and talk only to systems the owner configures. |

## Verifying a download

```bash
sha256sum -c SHA256SUMS
apksigner verify --print-certs open-kiosk.apk
```
