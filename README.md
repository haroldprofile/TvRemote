# TV Remote

Samsung Tizen TV remote for Android (Kotlin + Jetpack Compose).

## Release a new version

    git tag v1.1.0
    git push origin v1.1.0

GitHub Actions builds the signed APK and attaches it to a GitHub release.
The app finds it under Settings > Updates.

## One-time signing key setup

    keytool -genkeypair -v -keystore tvremote-release.jks -alias tvremote -keyalg RSA -keysize 2048 -validity 10000

Never commit the .jks file. Back it up: without it, updates cannot be installed over older versions.

Repository secrets needed: KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
