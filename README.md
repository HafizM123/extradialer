# Phone

A native Android phone app for Android 8.0 and later. It uses Android Telecom for voice calls and the system Contacts Provider for phone numbers and favorites. It follows the supplied Pixel dialer designs and switches themes with Android.

## Installing Phone

The package is `hafiz.secretary.phone`. Android installs it alongside the old Extra Dialer package. Choose Phone as your default dialer and grant access again. Android contacts and call history remain on the device. App-specific settings and local spam flags stay with the old installation.

## Use the app

1. Install the signed APK and open **Phone**. Choose **Set as default** to answer calls and show recent calls. Grant phone, call history, contacts and notification access for the corresponding features. On Android 14 and later, review **More options → Full-screen incoming calls** if calls only show a notification.
2. Tap the **Keypad** tab to dial. Hold **0** for +, **1** for voicemail, the number display to paste, or delete to clear. The SIM selector uses your phone's available calling accounts. If a selected line disappears, choose a replacement or explicitly return to the system default. Opening a phone link fills the keypad. Press **Call** to dial. A rejected number clears the keypad and disables redial until corrected or reopened. If the number changes during a permission prompt, tap Call again after reviewing it.
3. In **Contacts → Create new contact**, review the selected Google account, enter the name and number, and tap **Save to Google**. Phone selects the Google account you last successfully saved to if it is still available. Otherwise, it uses Contacts access to select the Google account with the most distinct contacts on this device. Linked records count once per account. If multiple accounts tie for the most contacts, choose an account. Tap the account to change it before saving. The app writes to that account on the phone. Android's Google Contacts sync adapter handles the upload when sync is enabled and connectivity is available. Use **Open device contact editor** for other accounts and fields.
4. In **Recents**, consecutive calls from the same person on the same day appear together. Tap the group to see individual calls. The phone icon calls the most recent number. Tap an individual call to copy, message, save or block the number.
5. Tap **Favorites** above the Keypad tab in Recents. Choose **Add** to star a contact. Tap a tile to call. If a contact has multiple numbers, Phone uses your saved choice, the default number in Contacts, or the last number you dialed for that contact. If none applies, choose a number once. To change it, hold the tile, select a number and tap **Use this number for favorites**. Frequently dialed contacts appear below the tiles. The Spam filter shows blocked calls and numbers you mark on this device. Recents and frequent contacts use the latest 500 calls.

Search matches names, phone numbers and T9 prefixes. Voice recognition and Maps search open compatible apps when installed. The APK requests no internet permission. Locally marked numbers stay in app preferences. Android manages contacts, blocked numbers and call logs. Calls depend on device, network and carrier capabilities.

## Build and check

Use JDK 17, Android SDK platform 35 and build-tools 35.0.0. Set ANDROID_HOME or configure sdk.dir in local.properties.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest assembleRelease
```

The UI tests render sample data into `app/build/reports/screens/`. Debug and unsigned release packages appear under `app/build/outputs/apk/`. Sign releases outside the checkout with Android's apksigner. Retain the same signing key and increment versionCode for updates.

Run `bash tools/emulator-smoke.sh` on a fresh, disposable AOSP x86_64 emulator. CI exercises Android 8, 11 and 15 (API 26, 30 and 35). Each run starts with navigation and editing before granting permissions. On API 30 and 35, the suite then grants permissions, sets the default dialer role and tests a synthetic Google contact, photo loading, number deduplication, account selection and incoming and outgoing modem calls. The tests use synthetic data. They do not sign into Google or call a carrier.

On a real test phone, verify incoming calls on the lock screen, audio routing, dual SIM selection, voicemail, and a round trip to Google Contacts. Enable Google Contacts sync, save a unique test contact to the chosen account, confirm it appears under that same account at contacts.google.com, then delete the test entry.

## Attribution

The drawable icons are adapted from Google Material Icons via @material-design-icons/svg 0.14.15 under the [Apache License 2.0](licenses/Material-Icons.txt).
