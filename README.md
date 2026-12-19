# Tapa

Tapa blocks the apps you choose until you hold your phone to an NFC tag: your key. If the key lives in another room, opening the app means getting up first, and that is usually enough to drop the habit.

It runs on Android and iOS, it has no accounts and no servers, and nothing you do leaves the phone. The apps are free software under the GPL-3.0; the 3D-printable key holder is CC BY-SA 4.0.

*[Leer en español](LEEME.md)*

![Tapa on Android](docs/img/screens-en.png)

## What it does

| | Android | iOS |
|---|---|---|
| Lock until you tap your key | Yes | Yes |
| Timer: 30 min, 1 h, 2 h or custom | Yes | Yes |
| Weekly schedules (a night schedule, for example) | Yes | Yes |
| Breathing pause before opening an app | A 6-second breathing screen, then *Better not* or 10 minutes of use | The shield asks you to breathe; *Open* works after 6 seconds and lasts 15 minutes |
| Daily limit per app, with a different limit for any day of the week (more time on Saturdays, for example) | Yes | Yes |
| When a limit runs out, the key gives 10 more minutes and then the limit is back; loosening a limit already used up needs the key | Yes | Yes |
| Emergency unlock after a 10-minute wait | Yes | Yes |
| Strict mode | While locked, no Settings and no uninstalling (not in the Google Play build) | While locked, no app can be deleted |
| Parental control with a PIN | Yes, plus optional protection of Settings, Play Store and the installer | Yes, plus authorisation through Family Sharing |
| Statistics by day, week and month: hours, categories, apps, unlocks, longest stretch, night-time use, a day × hour heatmap, a monthly calendar, a weekly report and a daily goal with streaks | Yes, with a detail page per app and CSV export | Yes, drawn by Apple's Screen Time report (with pickups and notifications) |
| Home Screen widgets in a dot-matrix style | 16 widgets, 8 themes, dots or pixels | Status, quick lock, focus and Lock Screen; 7 themes |
| Languages | English, Spanish | English, Spanish |

While something is locked you can only make the rules stricter, never looser: adding apps or shortening a limit works, removing them does not.

![Widget themes](docs/img/widgets.png)

## The key

Any NFC tag will do. Tapa does not write anything to it; it only reads the tag's serial number, so the tag can stay blank.

- **NFC stickers, NTAG213 or NTAG215.** The cheapest option, a few cents each in packs of 10 or 20. Search for "NTAG215 NFC stickers 25 mm". They work with every NFC phone, iPhone included.
- **NFC keyrings and cards** carry the same chip. Check that they say NTAG or NFC 13.56 MHz.
- **A printed holder.** [`stl/`](stl/) has a 36 × 36 × 12 mm model with a slot for a 25 mm sticker, in one piece (pause the print to drop the sticker in) or as a body and a lid.

Bank cards and phones do not work, because they show a different number on every read. Neither do 125 kHz RFID fobs (old garage or gym keys). Transit and hotel cards often work; try yours.

Where you leave the key matters more than which one you buy. Somewhere you have to walk to works best: another room, by the front door, in a drawer.

![3D models](docs/img/stl-preview.png)

## Installing

**Android**
- [Releases](../../releases): the full build (`tapa-full-*.apk`), with strict mode and Settings protection. Android 13 and later treat the accessibility permission of sideloaded apps as a *restricted setting*; if it is greyed out, go to Settings → Apps → Tapa → ⋮ → *Allow restricted settings* and try again.
- Google Play: in preparation. The Play build leaves out strict mode and Settings protection, because Google's accessibility policy does not allow them.
- F-Droid: in preparation (full build).

**iOS**
- App Store: in preparation. Apple has to approve the Family Controls entitlement first.
- You can build it yourself with Xcode; see [Building](#building).

Requirements: Android 8.0 or later with NFC; iOS 17 or later on an iPhone XS or newer (NFC tag reading).

## How it works

**Android.** An accessibility service watches which app comes to the foreground; it reads only the package name, never the screen content. If the app is locked, paused or over its limit, Tapa covers it with its own screen. Usage figures come from Android's usage statistics (*Usage access*). The app does not request the `INTERNET` permission.

**iOS.** Tapa uses Apple's Screen Time APIs. `ManagedSettings` applies the shields, `DeviceActivity` wakes an extension when a timer ends, a schedule starts or a limit is reached, and the usage tab is drawn by a report extension that Tapa itself cannot read from. NFC tags are read with Core NFC when you press *Tap your key*; iOS does not let apps read blank tags in the background.

## Parental control

For a child's or teenager's phone, set a PIN in Settings → Parental control. From then on, anything that relaxes the rules asks for it: removing apps from the list, lengthening or removing limits, editing schedules, changing the key or switching off strict mode. The 10-minute emergency button becomes *Adult PIN*. After five wrong attempts the PIN locks for a minute, then two, four, and so on up to an hour; wrong attempts are written to a log the adult can read.

- **Android (GitHub and F-Droid builds):** *Protect Settings and uninstalling* also puts Android Settings, the Play Store and the package installer behind the PIN, so the service cannot be switched off and Tapa cannot be uninstalled. The log also records any time the service was switched off.
- **iOS:** if the child's Apple Account is in your Family Sharing group, authorise Tapa with yours. iOS then prevents Tapa from being deleted or losing its Screen Time permission without you. *Prevent deleting apps* blocks deleting any app.

What Tapa cannot prevent on its own: on Android, restarting in safe mode (which disables third-party accessibility services until the next restart) or a factory reset. For a determined teenager, combine Tapa with Google Family Link on Android or a Screen Time passcode on iOS.

## Building

### Android

JDK 17 or later and the Android SDK (platform 36).

```sh
./gradlew assembleFullDebug        # full build, debug
./gradlew assembleFullRelease      # full build, signed APK for GitHub/F-Droid
./gradlew bundlePlayRelease        # Google Play build (AAB)
```

There are two flavours. `full` includes strict mode and Settings protection; `play` leaves them out (`BuildConfig.STRICT_MODE`). Release signing reads `keystore.properties` from the project root, which is not in the repository:

```properties
storeFile=../your-key.jks
storePassword=...
keyAlias=...
keyPassword=...
```

### iOS

Xcode 16 or later and [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```sh
brew install xcodegen
cd ios
xcodegen            # generates Tapa.xcodeproj from project.yml
open Tapa.xcodeproj
```

Before running it on a device, set `DEVELOPMENT_TEAM` in `project.yml` and, if you are publishing your own version, change `BASE_BUNDLE_ID` and `APP_GROUP`. The Family Controls capability needs a paid Apple Developer account. It works on your own devices during development; distributing through TestFlight or the App Store requires Apple to approve the *Family Controls (Distribution)* entitlement for the app and for each extension that uses it.

The project has six targets: the app, `TapaMonitor` (timers, schedules and limits), `TapaShieldConfig` and `TapaShieldAction` (what a blocked app shows and what its buttons do), `TapaReport` (usage) and `TapaWidgets`.

## Repository layout

```
app/                     Android app (Kotlin, no external dependencies)
ios/                     iOS app and extensions (SwiftUI)
stl/                     3D models of the key holder and the script that generates them
docs/                    Privacy policy (published with GitHub Pages) and images
```

## Translating

- Android: copy `app/src/main/res/values/strings.xml` to `values-xx/strings.xml` (for example `values-fr`) and translate it.
- iOS: copy `ios/Shared/es.lproj/Localizable.strings` to `xx.lproj/` and translate the right-hand side. The keys are the English texts.

Pull requests with new languages are welcome.

## Licence

- Apps (`app/`, `ios/`): [GPL-3.0](LICENSE).
- 3D models and their script (`stl/`): [CC BY-SA 4.0](stl/LICENSE).
