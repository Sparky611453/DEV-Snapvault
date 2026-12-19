# VocaMind AI / DEV-Snapvault

Android prototype for saving receipts and reminders locally, extracting receipt
details with Gemini, scheduling renewal/event notifications, and exporting the
receipt vault as CSV.

## Current features

- Receipt records stored locally with Room
- Gemini-assisted receipt extraction from an image
- Voice/text smart-reminder parsing with Gemini
- Receipt expiry and AI reminder notifications
- Future alarms restored after device restart
- CSV export through Android's share sheet
- Search across saved receipts

## Important production limitations

This repository is not yet a production-ready paid app.

- **Gemini credential:** Release builds must use `GEMINI_PROXY_URL`, an HTTPS
  backend endpoint that owns the Gemini credential and returns the Gemini
  `generateContent` response. Direct `GEMINI_API_KEY` use is debug-only because
  any key embedded in an APK can be extracted.
- **Premium/ads:** The premium and rewarded-ad flows are debug simulations.
  Release builds cannot freely unlock them. Google Play Billing and a real
  rewarded-ad SDK still need to be implemented and verified before charging
  users or granting production access.
- **Data model:** Receipt amount/date fields are still strings, receipt images
  are still stored as Base64 in Room, and AI reminders are still stored as JSON
  in SharedPreferences. These should be migrated before a large public launch.
- **Identity:** The code package is still `com.example`, while the application
  ID and display name use the SnapVault/VocaMind naming. Choose one final brand
  and package identity before Play Store release.

AI failures are treated as errors. The app must not save mock/demo receipt or
reminder data when Gemini is unavailable or returns invalid output.

## Local setup

Prerequisites:

- Android Studio with JDK 17
- Android SDK matching the project's compile SDK

Create `.env` in the project root. Do not commit it.

For debug-only direct Gemini access:

```properties
GEMINI_API_KEY=your_debug_key
GEMINI_PROXY_URL=
```

For a release/production build, point the app at your backend instead:

```properties
GEMINI_API_KEY=
GEMINI_PROXY_URL=https://your-backend.example/gemini
```

The backend should authenticate/rate-limit clients as appropriate, keep the
Gemini credential server-side, forward the request body to Gemini, and return
the Gemini response JSON. Do not log receipt images, transcripts, API keys, or
full model responses.

Then open the project in Android Studio and run the `app` configuration, or use
Gradle from a machine with the Android SDK installed:

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Release signing uses `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD`
environment variables. Never commit a keystore, APK/AAB, or `.env` file.

## Architecture

- Kotlin + Jetpack Compose
- Room for receipt persistence
- SharedPreferences for prototype premium state and AI reminders
- OkHttp for Gemini/proxy requests
- AlarmManager + BroadcastReceivers for notifications and boot restoration

## Follow-up work before public release

1. Implement and verify the backend Gemini proxy.
2. Implement Google Play Billing and a real rewarded-ad SDK.
3. Move receipt images to private file storage and store only paths in Room.
4. Migrate amount/date fields to typed values with explicit Room migrations.
5. Move AI reminders into Room.
6. Rename the code package and finalize SnapVault vs. VocaMind branding.
7. Split the large `MainActivity.kt` into screens/components.
8. Add broader UI, database, alarm, and network-error tests.
