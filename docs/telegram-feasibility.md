# Telegram integration status and release checks

## Current product direction

CloudNest is a standalone native Android client. It must not wrap or depend on the user's TGDrive website. Each user signs into their own Telegram account inside CloudNest and uses that account as the remote storage service. The Android app does not need a CloudNest email/password account or a developer's PC-hosted server.

The app uses Telegram's official TDLib client library for MTProto and login-state handling. The sign-in UI follows TDLib's authorization updates; Telegram may deliver a code through an in-app message, SMS, call, email, or another method Telegram chooses. The app should describe only the actual method returned by TDLib and must not promise that every login gets an SMS.

## App credentials and user credentials

- `api_id` and `api_hash` identify the registered CloudNest Telegram application. The developer configures them locally for the app build; ordinary users must not be asked to enter them.
- Each user's phone number, Telegram verification code, and optional 2-Step Verification password are entered only in the Android app and sent to Telegram through TDLib.
- Never invent API credentials, ask a user to paste them into chat, log raw TDLib updates/requests, or store OTP/2FA values.
- App credentials are supplied through a local `telegram.properties` build file and must remain private. If the local file is missing or invalid, the app shows a setup message and sends no login attempt.

## Build and validation

TDLib's official native Android libraries for `arm64-v8a` and `x86_64` are packaged with its Java JSON wrapper. The Files home lists CloudNest folders, with each newly created folder mapped to a private Telegram supergroup; the chat history is the folder's file store. Existing `[TGDrive]` broadcast channels remain readable. Per-folder invite links use Telegram join-request approval and are generated only when requested inside the folder. Photos and legacy Saved Messages items remain in the history index. A real-device verification still needs the user's own Telegram account and actual group, upload/download, and Wi-Fi/background tests. Do not claim a test passed unless it has been performed.

The first storage release must explicitly identify its Telegram chat/message storage model and validate uploads, listing, download, deletion, migration, account switching, and restore. Telegram limits apply, so never claim “unlimited” storage. Original Quality preserves the source bytes; Storage Saver may alter media and must communicate that. Optional Private Vault encryption occurs on-device before upload and requires a recovery plan for the user's key.

Automatic backups use Android-supported background work, Wi-Fi checks, progress, and retry. Android may delay work. TDLib does not expose a supported cancellation operation for an already-started `sendMessage` file upload, so turning backup off prevents the next file from starting but an in-flight file may finish or fail; it stays pinned to Wi-Fi to prevent cellular fallback.

## Telegram terms and release policy

TDLib being open source permits its use under its license, but it does not automatically approve every third-party client or storage use case. The current CloudNest app is intentionally storage-focused and does not yet implement the basic messaging features described in Telegram API Terms section 1.3. Review the current official [Telegram API Terms](https://core.telegram.org/api/terms), [API registration](https://my.telegram.org), and [TDLib integration docs](https://core.telegram.org/tdlib/getting-started) before public distribution. Use a CloudNest-specific registered `api_id`; disclose the Telegram connection accurately; honor Telegram branding requirements; and do not assume the storage-only app is approved for public distribution.

## Sources

- [TDLib getting started](https://core.telegram.org/tdlib/getting-started)
- [TDLib Android build instructions](https://github.com/tdlib/td/blob/master/example/android/README.md)
- [Telegram API Terms](https://core.telegram.org/api/terms)
- [Official Telegram Android source](https://github.com/DrKLO/Telegram) (the app source has its own license; CloudNest must not copy it without complying)
