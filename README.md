# My Hourly Step Counter V2

[![CI](https://github.com/kimptoc/MyHourlyStepCounterV2/actions/workflows/ci.yml/badge.svg)](https://github.com/kimptoc/MyHourlyStepCounterV2/actions/workflows/ci.yml)

A native Android app that tracks your hourly step count using the device's step sensor. Built with Kotlin and Jetpack Compose.

## Install on a phone

Every push to `main` that passes CI publishes a signed APK. On the phone (Android 13+), open the
[latest APK](https://github.com/kimptoc/MyHourlyStepCounterV2/releases/latest/download/stepcounter.apk),
and allow the browser to install unknown apps if asked.

Don't uninstall the existing app to get past an "App not installed" error: that can delete the step
history. The error usually means the APK was signed with a different key from the installed app.

### Signing key (one-time setup)

CI publishes the release build, with unused code removed, after checking that it runs on an emulator.
It is signed with the debug keystore held in the `DEBUG_KEYSTORE_BASE64` secret. That is deliberate:
Android only installs an update signed with the same key, so treat this keystore as the app's real
signing key. It suits installing on your own phone, not publishing to an app store. Use the
keystore from the computer that installed the app on the phone, so updates install over it:

```bash
base64 < ~/.android/debug.keystore | tr -d '\n'
```

Under Settings > Environments, create an environment named `release`, limit its deployment branches
to `main`, and save the output there as an environment secret. Then run the CI workflow on `main`.
Never commit the keystore. Pull request builds, and any build without
the secret, still upload an APK artifact, but it has a throwaway key and can't update the installed
app.
