# CloudNest Android

CloudNest is a standalone Android app project. It does not open or depend on the user's website, a browser shortcut, a CloudNest email account, or a computer-hosted server. The intended storage account is the Telegram account the user signs into from this app.

## Current state

- The former website WebView has been removed from the Android app.
- Native Android phone-number, Telegram-selected verification-code, and 2-Step Verification screens are wired to Telegram's official TDLib client library.
- The native storage UI has Photos, Files, Backup, and Settings screens, with a timeline grid, Telegram-backed folders, upload/download, rename, and move actions.
- Automatic backup scans only folders selected through Android's system folder picker. It uses WorkManager, a visible progress notification, persisted read access, duplicate checks, Original Quality or Storage Saver, and Wi-Fi-only backup by default. Users can separately allow mobile data; the option is off by default.
- The Photos gallery retains known Telegram media across partial history callbacks, resumes pagination after Android pauses the screen, and preserves a cached preview when full-resolution image loading needs a retry.
- The Photos gallery still has user-reported loading/display issues; these remain a follow-up task and are not claimed as fixed in the current release.
- Settings contains full-screen Language, Themes, and Profile sections. Profile reads the signed-in Telegram name, username, phone number and small profile photo through TDLib, and shows the app version at the bottom.
- The UI and background-work code are implemented locally; live account, Wi-Fi transition, large-file, and device-vendor background behavior still need hands-on verification before public release.
- App-level Telegram API credentials are developer build configuration. End users should not be asked to supply them.
- The app must not say a code was sent unless TDLib reports Telegram's actual authorization state.
- The Files home shows folders only. Each newly created folder creates a private Telegram supergroup titled with the `[TGDrive]` marker plus the folder name; uploads and automatic backups for that folder go into that group's message history. Its invite link is exposed only from inside that folder and uses Telegram join requests. Existing `[TGDrive]` broadcast channels remain readable for compatibility and are not migrated automatically.
- There is no unlimited-storage promise. Telegram controls account, file-size, and service limits.

## Configure the app-level Telegram credentials

1. Create your own Telegram application at [my.telegram.org](https://my.telegram.org).
2. Copy `android/telegram.properties.example` to `android/telegram.properties`.
3. Put your own numeric `apiId` and hexadecimal `apiHash` in that local file. Do not send them in chat or commit `telegram.properties`.
4. These are app-wide Telegram API credentials, not each user's phone number, OTP, or 2-Step Verification password.

Without the local credentials the project deliberately builds into a clear developer-setup screen and sends no login request. No credentials are invented or bundled here.

## Build with Android Studio

Open the `android/` directory as the Android Studio project. The official TDLib native libraries for `arm64-v8a` and `x86_64` and its JSON Java wrapper are already in the Android project. Sync Gradle and choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

The Gradle command-line build is:

```powershell
cd android
./gradlew.bat assembleDebug
```

The debug APK is created under `android/app/build/outputs/apk/debug/`. A successful APK build alone does not prove Telegram login or file operations work; code delivery requires local app ID/hash configuration and testing on an Android device with the user's own Telegram account.

## Download the app

The latest testing release is **0.3.41** (versionCode 44). Download the **[universal APK](https://github.com/shihab-ceo/CloudNest-Android/releases/download/v0.3.41/CloudNest-0.3.41-universal-debug.apk)** for phones and Android Studio emulators; it includes both ARM64 and x86_64 TDLib libraries. Separate [ARM64 phone](https://github.com/shihab-ceo/CloudNest-Android/releases/download/v0.3.41/CloudNest-0.3.41-arm64-debug.apk) and [x86_64 emulator](https://github.com/shihab-ceo/CloudNest-Android/releases/download/v0.3.41/CloudNest-0.3.41-x86_64-debug.apk) APKs are also available. See the [v0.3.41 GitHub Release](https://github.com/shihab-ceo/CloudNest-Android/releases/tag/v0.3.41) for downloads and known limitations.

This is a testing build; install and verify it with your own Telegram account before relying on background backup. Background timing depends on Android, the network, and the selected document provider.

The next-session handoff note is in `CLOUDNEST-NEXT-SESSION.md`.

## Security notes

- Never log or send phone verification codes or 2-Step Verification passwords to a CloudNest backend.
- TDLib keeps its Telegram database in Android app-private storage with a key wrapped by Android Keystore.
- Keep each Android device's Telegram session local and let the user terminate it from the app/Telegram settings.
- Keep HTTPS as the only network transport. There is no localhost backend dependency.
- Obtain user approval before account login, paid services, destructive file actions, or policy-sensitive Telegram changes.
- Backup may be delayed by Android. Mobile data is optional and disabled by default. If a file upload is already active when the network preference changes, that upload may finish before the new setting applies to later files.

## Current implementation notes

- The Files home lists recognized Telegram storage groups/channels; opening a folder reads that chat's Telegram message history and shows its files. Photos and legacy Saved Messages items continue to use the Telegram history index.
- Photos incrementally walks the Telegram media history while the screen is active and uses a bounded private on-device thumbnail cache.
- Storage Saver currently reduces JPEG photographs to a maximum 2048-pixel edge at JPEG quality 82 when the result is smaller. Other formats and video remain unchanged.
- Android may delay background work. WorkManager periodic scans have a 15-minute minimum interval, and force-stop, battery restrictions, offline periods, and some document providers can delay change detection.
- The bottom navigation contains Photos, Files, Backup, and Settings; file selection includes download, forward, and delete actions. The app does not claim unlimited Telegram storage or change Telegram account content outside CloudNest operations.

## Telegram policy and licensing

TDLib is Telegram's client library, but a third-party client still has to follow Telegram's current API Terms, app registration, and disclosure requirements. Review the official terms before public distribution. A functioning prototype is not evidence of Telegram approval. See [Telegram integration notes](docs/telegram-feasibility.md).

## Windows desktop application

CloudNest Desktop is included alongside the Android app in the `desktop/` folder. Its source archive, release instructions, and modification/attribution note are available there. Windows releases are published separately with tags prefixed `desktop-`, so Android releases remain distinct. Download the latest [Windows Setup](https://github.com/shihab-ceo/CloudNest-Android/releases/download/desktop-v0.11.6/CloudNest-Public-Setup.exe). See the [CloudNest Desktop guide](desktop/README.md) for installation and build details.
