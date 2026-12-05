# File guide

Short description of every tracked file in this repository.

## Build and project

| File | Description |
| --- | --- |
| `app/build.gradle.kts` | Android app module: SDK levels, version `1.1.2`, build types and Kotlin/Java setup. The namespace is `com.giu998.nethunterir`; the application ID stays `com.cyberdeck.irdb` so existing installs keep their data. Release builds are signed from a local, uncommitted `keystore.properties`. |
| `app/proguard-rules.pro` | Empty ProGuard/R8 rule file reserved for release shrinking. |
| `build.gradle.kts` | Root Gradle build: Android and Kotlin plugin versions. |
| `settings.gradle.kts` | Gradle project name and repositories. |
| `gradle.properties` | Gradle/JVM settings such as AndroidX opt-in and Kotlin style. |
| `gradle/wrapper/gradle-wrapper.properties` | Pinned Gradle distribution version. |
| `gradle/wrapper/gradle-wrapper.jar` | Gradle Wrapper bootstrap jar. |
| `gradlew` | Gradle Wrapper launcher for Linux/macOS. |
| `gradlew.bat` | Gradle Wrapper launcher for Windows. |
| `.gitignore` | Ignores local SDK paths, build output and IDE files. |
| `.github/workflows/android.yml` | GitHub Actions CI: builds, tests, lints and uploads the debug APK. |
| `LICENSE` | MIT license for the application source. |
| `README.md` | Project homepage: overview, features, signed APK download, install/build instructions and screenshots. |
| `FILES.md` | This file guide. |

## Android manifest and resources

| File | Description |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | Declares the three activities, IR/vibration permissions, locale config and app theme. |
| `app/src/main/res/xml/locales_config.xml` | Declares English and Italian as supported app languages. |
| `app/src/main/res/values/strings.xml` | Default English UI strings. |
| `app/src/main/res/values-it/strings.xml` | Italian UI strings. |
| `app/src/main/res/values/colors.xml` | Cyber/terminal color palette shared by all screens. |
| `app/src/main/res/values/dimens.xml` | Shared spacing, corner and panel dimensions. |
| `app/src/main/res/values/styles.xml` | App theme, text appearances, buttons, chips, inputs and spinner styles. |
| `app/src/main/res/color/chip_text_state.xml` | Selected/unselected text color for filter chips. |
| `app/src/main/res/color/command_text_state.xml` | Enabled/disabled text color for command buttons. |
| `app/src/main/res/drawable/bg_screen.xml` | Main screen background gradient/grid. |
| `app/src/main/res/drawable/bg_panel.xml` | Reusable bordered panel background. |
| `app/src/main/res/drawable/bg_console.xml` | Console-like status panel background. |
| `app/src/main/res/drawable/bg_input.xml` | Search field and spinner background. |
| `app/src/main/res/drawable/bg_remote_item.xml` | Pressed and normal background for remote rows. |
| `app/src/main/res/drawable/bg_command_button.xml` | Enabled/pressed/disabled background for command buttons. |
| `app/src/main/res/drawable/bg_chip.xml` | Selected/normal background for filter chips. |
| `app/src/main/res/drawable/bg_button_primary.xml` | Primary action button background. |
| `app/src/main/res/drawable/bg_button_secondary.xml` | Secondary action button background. |
| `app/src/main/res/drawable/bg_button_danger.xml` | Destructive/stop action button background. |
| `app/src/main/res/drawable/bg_badge_green.xml` | Green metadata badge background. |
| `app/src/main/res/drawable/bg_badge_cyan.xml` | Cyan metadata badge background. |
| `app/src/main/res/drawable/progress_cyber.xml` | Scan progress bar drawable. |
| `app/src/main/res/drawable/ic_launcher.xml` | Vector app icon. |
| `app/src/main/res/layout/activity_main.xml` | Main screen: header, folder actions, search, filters, remote list, scan status and Universal Power button. |
| `app/src/main/res/layout/activity_remote.xml` | Remote screen: title, metadata, warnings, command grid and transmission indicator. |
| `app/src/main/res/layout/activity_universal_power.xml` | Universal Power screen: sequence controls and live log. |
| `app/src/main/res/layout/item_remote.xml` | Remote row with model, badges, command count and favorite star. |
| `app/src/main/res/layout/item_command_button.xml` | Command button with name, protocol/status and favorite star. |
| `app/src/main/res/layout/item_spinner.xml` | Shared spinner item/dropdown layout. |

## Kotlin source

| File | Description |
| --- | --- |
| `app/src/main/java/com/giu998/nethunterir/MainActivity.kt` | Main screen logic: SAF folder selection, scan lifecycle, search, category/brand filters, All/Favorites/Recent modes, remote favorites and recent history. |
| `app/src/main/java/com/giu998/nethunterir/data/IrRepository.kt` | Reads `.ir` files from assets or SAF, parses them in parallel, reports progress and stores the binary index cache. |
| `app/src/main/java/com/giu998/nethunterir/data/UserDataStore.kt` | SharedPreferences store for favorite remotes, favorite commands and recent remotes. |
| `app/src/main/java/com/giu998/nethunterir/ir/IrModels.kt` | Serializable models for sources, remotes, commands, signals and parse results. |
| `app/src/main/java/com/giu998/nethunterir/ir/IrParser.kt` | Flipper-IRDB `.ir` parser, including raw and parsed signal headers. |
| `app/src/main/java/com/giu998/nethunterir/ir/IrEncoder.kt` | Converts supported parsed protocols and raw timings into `ConsumerIrManager` patterns. |
| `app/src/main/java/com/giu998/nethunterir/ir/IrTransmitter.kt` | Thin `ConsumerIrManager` wrapper with emitter checks and human-readable transmit results. |
| `app/src/main/java/com/giu998/nethunterir/ir/UniversalPowerPlan.kt` | Builds the Universal Power / TV-B-Gone sequence from Power and Power_off commands. |
| `app/src/main/java/com/giu998/nethunterir/ui/RemoteActivity.kt` | Remote command grid: favorite commands first, toggling stars, transmission and status feedback. |
| `app/src/main/java/com/giu998/nethunterir/ui/UniversalPowerActivity.kt` | Runs and displays the Universal Power sequence with start/stop controls. |
| `app/src/main/java/com/giu998/nethunterir/ui/Haptics.kt` | Short vibration/haptic feedback helper with Android 7/8 fallbacks. |

## Demo IR database

| File | Description |
| --- | --- |
| `app/src/main/assets/irdb/Air_Conditioners/Demo/AC_Raw_Demo.ir` | Raw-timing air-conditioner demo. |
| `app/src/main/assets/irdb/Audio/Denon/Denon_AVR_Demo.ir` | Denon audio receiver demo using parsed protocols. |
| `app/src/main/assets/irdb/Audio/Kaseikyo/Unsupported_Kaseikyo_Demo.ir` | Kaseikyo sample that intentionally shows an unsupported protocol. |
| `app/src/main/assets/irdb/TVs/LG/LG_TV_Demo.ir` | LG TV demo. |
| `app/src/main/assets/irdb/TVs/Philips/Philips_TV_Demo.ir` | Philips TV demo. |
| `app/src/main/assets/irdb/TVs/Samsung/Samsung_TV_Demo.ir` | Samsung TV demo. |
| `app/src/main/assets/irdb/TVs/Sony/Sony_TV_Demo.ir` | Sony TV demo. |

## Tests

| File | Description |
| --- | --- |
| `app/src/test/java/com/giu998/nethunterir/data/SearchNormalizerTest.kt` | Tests search accent/case normalization. |
| `app/src/test/java/com/giu998/nethunterir/ir/IrParserTest.kt` | Tests `.ir` parsing, raw data and unsupported protocols. |
| `app/src/test/java/com/giu998/nethunterir/ir/IrEncoderTest.kt` | Tests protocol encoders and timing conversion. |
| `app/src/test/java/com/giu998/nethunterir/ir/UniversalPowerPlanTest.kt` | Tests Universal Power candidate ordering and deduplication. |

## Documentation images

| File | Description |
| --- | --- |
| `docs/screenshot-main.png` | English main screen with favorites/recents filters. |
| `docs/screenshot-remote.png` | English remote screen with command favorites. |
| `docs/screenshot-universal.png` | English Universal Power screen. |
