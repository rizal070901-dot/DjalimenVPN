# Djalimen VPN

Android WireGuard client built with Kotlin and the official embeddable WireGuard tunnel library.

## Current scope
- Import a WireGuard `.conf` profile using Android's document picker.
- Parse and validate the profile before saving it in app-private storage.
- Request Android's VPN consent and start/stop a real WireGuard userspace tunnel.
- No root access required.

**A working VPN server is required.** This repository is a client app, not a VPN service or server provider. Obtain a client profile from a WireGuard server you own or are authorized to use. The profile contains a private key: never commit it, share it, or include it in screenshots/issues.

## Build
Requirements: JDK 17, Android SDK Platform 35, Build Tools 35, Gradle 8.9.

From the project root:
```sh
gradle wrapper --gradle-version 8.9
chmod +x gradlew
./gradlew assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`

The GitHub Actions workflow builds the debug APK on pushes and pull requests and uploads it as an artifact.

## Install and connect
1. Install the debug APK on an Android 8.0+ device.
2. Open Djalimen VPN and import your authorized WireGuard `.conf` profile.
3. Tap Connect and approve Android's VPN permission dialog.
4. Confirm the server peer reports a recent handshake and traffic. A local tunnel start alone does not prove that the remote server is reachable.

## Security notes
- Imported profile text is stored in app-private SharedPreferences in this starter. Treat app data as sensitive and do not back it up or expose it. A production release should migrate secrets to encrypted storage and provide a clear delete-profile action.
- Do not add real `.conf` files, private keys, or server credentials to Git.
- This starter does not create accounts, deploy servers, provide free endpoints, or guarantee anonymity.
- Verify the connection and DNS behavior on a test network before relying on it.

## License
The application source in this repository is provided under the MIT License. The WireGuard tunnel library is a separate dependency under its own Apache-2.0 license.
