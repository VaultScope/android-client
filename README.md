# VaultScope for Android

The VaultScope customer app for Android phones, tablets and foldables. It covers the dashboard: services
(VPS, dedicated, storage, OCD apps and game servers), support tickets, billing and invoices, and account
settings. Ordering and payments stay on vaultscope.de.

- Kotlin and Jetpack Compose with Material 3. The list and detail panes adapt to the window: one pane on
  phones, two side by side on tablets and unfolded foldables, kept off the hinge.
- Talks to `https://api.vaultscope.de/api` with the storefront JWT. The session token is encrypted with
  an Android Keystore key.
- Notifications: VAMOS has no customer push channel, so a WorkManager job checks the account about every
  15 minutes and posts local notifications. They cover support replies, services that become ready, are
  suspended or end, and new or overdue invoices. The job can be turned off in App settings.
- Optional screen lock (biometrics or device credential) under App settings.

## Build

Requires Android Studio's JDK and an SDK with platform `android-37.2` (`compileSdk 37`, `compileSdkMinor 2`).

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease -PvaultscopeSigning=C:/Users/<you>/.android/vaultscope-release.properties
```

The release signing properties file holds `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
Without `-PvaultscopeSigning` the release build is signed with the debug key. **Back up the keystore and
its properties file**: updates to an installed app must be signed with the same key.

## Debug-only helpers

These live in `app/src/debug` and are not in release builds:

- **Demo sign-in**: `demo@vaultscope.test` with any password serves sample data from an OkHttp
  interceptor (`DemoBackend.kt`) and never contacts the API.
- **Run the notification check now**:
  `adb shell am broadcast -n com.vaultscope.client/.notify.CheckNowReceiver` (adb only).

## License

[PolyForm Noncommercial 1.0.0](LICENSE)
