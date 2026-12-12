# ROVER CTRL

Native Kotlin Android controller for a 4WD Arduino rover over HC-05 (Bluetooth Classic SPP / RFCOMM).

## Build
1. Open the `RoverCtrl` folder in Android Studio (Koala or newer, JDK 17). It will sync Gradle and create the wrapper.
2. Run on a physical phone (emulators have no Bluetooth Classic). Or `./gradlew assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`, then `adb install`.

## Use
1. Pair the HC-05 in Android Settings (PIN usually 1234 or 0000).
2. Open the app, tap CONNECT (or the device text), pick the HC-05. Allow the Nearby devices permission on Android 12+.
3. Hold buttons to drive. Several can be held together.

## Protocol (single ASCII bytes, no newline)
F/f forward down/up, B/b backward, L/l left, R/r right, S emergency stop, T test toggle.
Press sends only on change (no repeats). Multi-touch is tracked per pointer ID in `ControlSurface`.

## Safety
- On connect the client queues `S` ahead of everything else, so driving can only start after it.
- On link loss, all local state is cleared, CONNECTION LOST is shown, and controls stay disabled until reconnect.
- The app cannot guarantee a stop after an unexpected Bluetooth failure. **Add a firmware watchdog**: stop the motors if no byte (or heartbeat) arrives within ~300-500 ms. This needs a heartbeat command in the firmware; the current protocol has none, so the app does not send one.
- TEST RUNNING stays on until you press STOP or T again: the firmware reports nothing back, so the app cannot know when the routine ends by itself.

## Layout
Landscape only, matching the supplied mockup (the brief said portrait).
To change: edit `android:screenOrientation` in the manifest and the rect math in `ControlSurface.onSizeChanged`.

## Get an APK without installing Android Studio
Push this folder to a new GitHub repo. The `Build APK` workflow runs automatically (Actions tab);
download `RoverCtrl-debug-apk` from the finished run, unzip, and install `app-debug.apk`
(enable "Install unknown apps" on the phone). The APK is debug-signed, which is fine for personal use.
