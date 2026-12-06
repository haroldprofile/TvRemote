# TV Remote

Android TV remote (Kotlin + Jetpack Compose + Material 3). It controls:

- **Samsung Tizen TVs** over WebSocket (`SamsungTvClient`).
- **TCL / Google TV** over the Android TV Remote protocol v2 (`TclGoogleTvClient`): mDNS discovery, one-time pairing with the code on the TV, then control with Android key codes.
- **Bluetooth keyboard mode** (`BluetoothHidController`): a backup for when the phone and TV share no Wi-Fi. Android 9 or newer.

All screens talk to the `TvController` interface and the brand-neutral `RemoteKey` enum. A controller that cannot do something returns `SendResult.NotSupported(message)` and the app shows that message.

## What each mode can do

| | Samsung | TCL Google TV | Bluetooth |
|---|---|---|---|
| Keys, volume, media | yes | yes | yes (Source: no, Power: maybe) |
| Typing text | yes | yes, if a text field is open on the TV (unverified) | yes (US layout) |
| Touchpad cursor | yes | no, arrows mode only | optional mouse, off by default |
| Launch apps | by app ID | by package name or link | no |
| List apps on the TV | yes | no, the protocol has no app list | no |

## Build and test

Needs JDK 17 and the Android SDK.

    gradle assembleDebug          # or ./gradlew if you add the wrapper
    gradle testDebugUnitTest      # unit tests, no phone or TV needed

Unit tests cover:

- Samsung message encoding and key names, against a **fake Samsung TV** (a local WebSocket server, `SamsungFakeServerTest`).
- Google TV protobuf framing, key codes, pairing secret and code checks, and the generated client certificate. There is deliberately no fake Google TV server, since the protocol is TLS plus protobuf.
- Bluetooth HID usages, typing map and descriptor.

## Only testable on a real TV or phone

Nothing below is covered by the automated tests.

**Google TV (TCL)**
- Finding the TV with mDNS (`_androidtvremote2._tcp.`).
- Pairing: TLS on port 6467, the code check, the saved certificate, and pairing only once.
- Control on port 6466: key codes, volume, power, the keep-alive ping.
- Launching apps with `market://launch?id=<package>` or an app link. YouTube is `com.google.android.youtube.tv` and Netflix is `com.netflix.ninja`. The TV's own app list is not available, so these names are not checked against the TV.
- Typing text into the TV. The message layout follows the open-source reference clients and may need adjusting.

**Samsung**
- The existing flow still needs a check on a real Samsung TV after the interface change: pairing pop-up, keys, text, cursor, launching apps, Find apps.
- Scanning for Samsung TVs uses `_samsungmsf._tcp.`, which is unverified.

**Bluetooth**
- Whether the phone allows the HID device profile (some manufacturers block it). The app shows a message after about 6 seconds if it does not answer.
- Permission prompts on Android 12+ and the discoverable prompt.
- Pairing steps on the TCL: Settings, Remotes & accessories, Pair accessory. Then tap Connect next to the TV in the app.
- Which keys the TV accepts (Home, Back, Menu, media, Power).

**Phone**
- The launcher icon with the circle and rounded-square masks of your launcher.

## Release a new version

    git tag v1.1.0
    git push origin v1.1.0

GitHub Actions builds the signed APK and attaches it to a GitHub release.
The app finds it under Settings > Updates. Tags must start with `v`.

## One-time signing key setup

    keytool -genkeypair -v -keystore tvremote-release.jks -alias tvremote -keyalg RSA -keysize 2048 -validity 10000

Never commit the .jks file. Back it up: without it, updates cannot be installed over older versions.

Repository secrets needed: KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
