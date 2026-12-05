# NetHunter IR

A local-first infrared remote for Android, built around the [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB) database. Browse IR remotes, search by category/brand/model, and transmit commands through the phone's IR blaster. No account, no cloud, no network permission.

Built for phones used with Kali NetHunter, but it does **not** require NetHunter or root: it runs on any Android 7+ device with an IR emitter.

[Download the signed APK](../../releases/latest) · [File guide](FILES.md)

![Main screen](docs/screenshot-main.png)

## Features

- Browse Flipper-IRDB `.ir` files through Android's Storage Access Framework.
- Favorite remotes and individual commands; filter by favorites or recently opened remotes.
- Search by category, brand, model, or command name, with category/brand filters.
- Parse and transmit NEC, NECext, Samsung32, SIRC, SIRC15, SIRC20, RC5, RC6, and raw signals.
- Universal Power / TV-B-Gone sequence using the Power and Power_off codes in your database.
- Persistent folder permission and an on-device index cache for fast startup.
- English and Italian UI.
- No internet permission, analytics, or telemetry.

Only protocols supported by the built-in encoder are enabled. Other commands remain visible but disabled.

## Screenshots

| Browse | Remote | Universal Power |
| --- | --- | --- |
| ![Browse](docs/screenshot-main.png) | ![Remote](docs/screenshot-remote.png) | ![Universal Power](docs/screenshot-universal.png) |

## Requirements

- Android 7.0 (API 24) or newer.
- A phone with an IR emitter for transmission. Browsing still works without one.
- Android SDK 34 and JDK 17 to build from source.
- The app was tested on a Redmi Note 9 Pro running Android 15.

## Download

Signed APKs are attached to [GitHub Releases](../../releases/latest). The full source code is in this repository.

## Install

Download the latest signed APK from [Releases](../../releases/latest) and install it on the phone.

To build a debug APK locally:

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Database setup

The full Flipper-IRDB repository is not bundled with the app. Only a few demo remotes are included in `app/src/main/assets/irdb/`.

1. Download or clone [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB).
2. Copy the main database folders to your phone, for example:
   `Documents/NetHunter-IR/Flipper-IRDB`.
3. Open NetHunter IR and tap **SELECT FLIPPER-IRDB**.
4. Select the `Flipper-IRDB` folder and grant read access.
5. Wait for the first index. It can take about a minute on a large database; later launches load from cache.
6. Use **RESCAN FOLDER** after adding or changing files, or **CHANGE FOLDER** to select another database.

The `_Converted_` directory contains many duplicates and can be omitted. The app does not need broad storage access: it only reads the tree selected through SAF.

## Build and test

```bash
./gradlew test
./gradlew lintDebug
./gradlew assembleDebug
```

Set `ANDROID_HOME` (or `sdk.dir` in `local.properties`) to an SDK that contains Android 34 and Build Tools 34.0.0.

The JVM test suite covers the parser, encoder, search normalizer, and Universal Power planning. There are 19 tests per build variant (38 executions total).

## Release signing

Release APKs are signed with a local keystore. The keystore and `keystore.properties` are intentionally not committed. Without that file, `assembleRelease` still builds but leaves the APK unsigned.

## Project structure

```text
app/src/main/java/com/giu998/nethunterir/
  MainActivity.kt              database browsing, search, favorites, recents, scan UI
  data/IrRepository.kt         SAF scanning, parallel parsing, index cache
  data/UserDataStore.kt        favorite remotes/commands and recent history
  ir/IrParser.kt               Flipper .ir parser
  ir/IrEncoder.kt              protocol encoders and timing conversion
  ir/IrTransmitter.kt          ConsumerIrManager wrapper
  ir/UniversalPowerPlan.kt     TV-B-Gone sequence planner
  ui/RemoteActivity.kt         remote command grid and transmission feedback
  ui/UniversalPowerActivity.kt Universal Power sequence UI
app/src/main/res/values/       English strings (default)
app/src/main/res/values-it/    Italian strings
```

See [FILES.md](FILES.md) for a one-line description of every tracked file.

## Permissions and privacy

- `TRANSMIT_IR`: send IR patterns through the phone's emitter.
- `VIBRATE`: haptic feedback on buttons.
- `READ_EXTERNAL_STORAGE` (max API 32): legacy read access only; modern Android uses SAF.

NetHunter IR does not request `INTERNET` and does not collect or transmit data.

## Limitations

- IR transmission depends on the phone's hardware and supported carrier frequencies.
- There is no optical feedback, so the app can only confirm that the Android IR API accepted the signal.
- The first scan of a large SAF tree can take around a minute; subsequent launches use the cache.
- Flipper-IRDB contains protocols and codes beyond this app's encoder. Those commands are shown as unsupported.

## License

The application source is released under the [MIT License](LICENSE).

The Flipper-IRDB database is a separate third-party project and is not covered by this repository's MIT license. Check its license and attribution requirements before redistributing the database.

NetHunter IR is an independent project and is not affiliated with Kali NetHunter, Offensive Security, or Flipper Devices. Use IR transmitters responsibly and in accordance with local regulations.
