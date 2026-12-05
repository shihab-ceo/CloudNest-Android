# CloudNest — native Android direction

## Product boundary

CloudNest is its own Android application. It must not load `tgdrive.ihrltd.com`, wrap the user's website in a WebView, or depend on a browser, desktop computer, or localhost server. The user signs into Telegram from the app; Telegram is the remote account and cloud service.

## Current native login slice

```text
CloudNest Android screens
  └─ TDLib Java JSON client
       ├─ official TDLib native library (.so per Android ABI)
       ├─ Telegram MTProto network connection
       └─ TDLib account/session database in Android app-private storage
```

The app should only ask the user for the Telegram phone number, then whatever code/2-Step Verification step Telegram actually requests. App-wide `api_id` and `api_hash` belong to the developer's local build configuration; they must not be requested from every user. OTPs and 2FA passwords must never be logged, saved by CloudNest, or sent to an app backend.

The app provides native sign-in screens, encrypted local TDLib database setup, and a Saved Messages file manager. It reads up to 10,000 recent messages and displays only CloudNest-tagged documents and folder markers. The native UI has Photos and Drive screens, a timeline gallery (up to 90 recent image/video items), basic file actions, backup controls, and activity status. UI and worker code have been implemented; live verification on a device is still required.

## Planned storage model

Use each user's Telegram account as the remote storage identity. The first storage milestone should use the account's own Telegram cloud chat(s) through TDLib and document exactly which chat is used. A Telegram message can carry an uploaded file; CloudNest must keep a local metadata index for file name, folder, quality choice, Telegram chat/message identifiers, and timestamps. Metadata must be rebuildable from Telegram where feasible.

Folder markers and file captions are stored as CloudNest metadata in Saved Messages, so the app builds a one-level logical folder view without changing Telegram's native chat structure. Auto backup scans only persistently user-selected Storage Access Framework trees, deduplicates using local file fingerprints plus a marker in Telegram, and uploads through Wi-Fi-constrained WorkManager work. Android may delay work; the UI must not promise instant or always-on uploads. See [background notes](android-background.md).

Original Quality preserves the selected file bytes. Storage Saver is an explicit user option that may compress/transcode supported media before upload and must show that quality is changed. Non-media files should not be silently recompressed. Optional Private Vault encrypts file contents on-device before they are sent; it also means CloudNest cannot create server-side previews or recover a lost key.

## Multi-user and server scope

The current product direction does not require a CloudNest account server: each person authenticates their own Telegram account on their own Android installation, and TDLib keeps that device's session locally. A user's session is not silently copied to other devices. To use CloudNest on a second phone, the person signs in on that phone as well.

If a later feature needs a shared CloudNest backend, use a separately approved service with a modular storage adapter (Telegram first, future S3/R2/local alternatives), per-user authorization, encrypted session handling, and explicit costs/retention. Do not introduce a backend merely to make a phone connect to the developer's computer.

## Android components

- `MainActivity`: native onboarding and auth screens.
- `TdlibClient`: TDLib JSON requests and auth-state handling; must not log raw request/update JSON.
- `TelegramSession`: shares one TDLib client between the activity and WorkManager.
- `BackupStore` and `BackupSettings`: store selected SAF sources, local upload fingerprints, preferences, and status.
- `AutoBackupScheduler` and `AutoBackupWorker`: schedule Wi-Fi-only scanning/upload, surface status, and preserve local staging until TDLib completes.
- Future local database: rebuildable file index; encrypt sensitive fields and store keys through Android Keystore.

## Release gate

Before distribution, finish core user-facing client features, review current Telegram API Terms and branding/disclosure requirements, provide an account disconnect/session deletion flow, validate backup and restore, test native builds for supported ABIs, and document privacy, retention, and file-size limits. Telegram may impose limits; never advertise storage as unlimited.
