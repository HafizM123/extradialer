# Extra Dialer

A native Android phone app for Android 8.0 and later. It uses Android Telecom for voice calls and the system Contacts Provider for phone numbers and favorites. It follows the supplied Pixel dialer designs and switches themes with Android.

## Use the app

1. Install the signed APK and open Extra Dialer. Choose **Set as default** to answer calls and show recent calls. Grant phone, call history, contacts and notification access for the corresponding features. On Android 14 and later, review **More options → Full-screen incoming calls** if calls only show a notification.
2. Tap the blue keypad to dial. Hold **0** for +, **1** for voicemail, the number display to paste, or delete to clear. The SIM selector uses your phone's available calling accounts. Opening a phone link fills the keypad. Press **Call** to dial.
3. In **Contacts → Create new contact**, choose a signed-in Google account, enter the name and number, and tap **Save to Google**. The app writes to that account on the phone. Android's Google Contacts sync adapter handles the upload when sync is enabled and connectivity is available. Use **Open device contact editor** for other accounts and fields.
4. Use **Favorites → Add** to star a contact. Tap a tile to call or hold it to see options. Tap a recent call to copy, message, save or block the number. The Spam filter shows blocked calls and numbers you mark on this device. Recents and frequent contacts use the latest 500 calls.

Search matches names, phone numbers and T9 prefixes. Voice recognition and Maps search open compatible apps when installed. The APK requests no internet permission. Locally marked numbers stay in app preferences. Android manages contacts, blocked numbers and call logs. Calls depend on device, network and carrier capabilities.

## Build and check

Use JDK 17, Android SDK platform 35 and build-tools 35.0.0. Set ANDROID_HOME or configure sdk.dir in local.properties.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest assembleRelease
```

The UI tests render sample data into `app/build/reports/screens/`. Debug and unsigned release packages appear under `app/build/outputs/apk/`. Sign releases outside the checkout with Android's apksigner. Retain the same signing key and increment versionCode for updates.

To run the integration suite, boot a fresh Android 11 AOSP x86_64 emulator with a simulated modem and run `bash tools/emulator-smoke.sh`. This installs the debug and test APKs, selects Extra Dialer as the emulator's default phone app, checks keypad navigation and a synthetic contact transaction, and exercises outgoing and incoming calls on the simulated modem. It requires a disposable emulator and does not sign into a Google account.

On a real test phone, verify incoming calls on the lock screen, audio routing, dual SIM selection, voicemail, and a round trip to Google Contacts. Enable Google Contacts sync, save a unique test contact to the chosen account, confirm it appears under that same account at contacts.google.com, then delete the test entry.

## Attribution

The drawable icons are adapted from Google Material Icons via @material-design-icons/svg 0.14.15 under the [Apache License 2.0](licenses/Material-Icons.txt).
