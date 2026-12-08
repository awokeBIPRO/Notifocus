# Notifocus

Targeted, sub-second Android notification auto-clearer with full cleared-notification logging.

*(Previous implementation moved to [Notifocus-deprecated](https://github.com/awokeBIPRO/Notifocus-deprecated).)*

## What It Does

- **Targeted clearing**: Dismisses notifications matching specific people, usernames, or keywords — without muting anyone or disabling notifications for any app.
- **App-specific or universal**: Built-in quick presets for **WhatsApp**, **Instagram**, **WhatsApp Business**, **Telegram**, **Messenger**, **Snapchat**, **Discord**, and **Messages**, plus an installed-app picker and an **Any App** mode.
- **Fraction-of-a-second speed**: Rules are cached in memory inside Android's `NotificationListenerService` and `cancelNotification()` is called immediately before logging runs asynchronously.
- **Safe with grouped notifications**: Ignores `FLAG_GROUP_SUMMARY` notifications so clearing one person's message never wipes other people's unread notifications.
- **Complete log history**: Records every cleared notification's sender/title, full message content (including `MessagingStyle` and `BigText`), app name, matched rule, timestamp, and clear latency. Supports searching, filtering, copying, and exporting logs.
- **100% offline**: Requests no internet permission. All rules and logs stay strictly on your device.

## Building & Downloading APKs (GitHub Actions)

Every push to `main`, pull request, manual trigger (`workflow_dispatch`), or version tag (`v*`) runs unit tests and builds APKs in GitHub Actions (`.github/workflows/build-apk.yml`):

1. Go to the **Actions** tab in this repository and open the latest **Build Android APK** run.
2. Download either:
   - `notifocus-debug-apk` — Debug/test build (`com.notifocus.app.debug`, can be installed side-by-side with release).
   - `notifocus-release-apk` — Minified release build (`com.notifocus.app`).
3. Transfer the APK to your Android phone (Android 8.0 / API 26+) and install it.
4. Open **Notifocus**, tap **Grant Notification Access**, enable Notifocus, and create your first rule.

### Optional: Production Release Signing

If you want release APKs signed with your own production keystore, add these repository secrets in **Settings → Secrets and variables → Actions**:

- `KEYSTORE_BASE64`: Base64-encoded `.jks` / `.keystore` file
- `KEYSTORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Signing key alias
- `KEY_PASSWORD`: Signing key password

If those secrets are not set, the release APK is signed with the standard debug key so it remains directly installable on your phone.
