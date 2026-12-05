# Android background backup

## Current implementation

- The user selects each backup folder through `ACTION_OPEN_DOCUMENT_TREE`. CloudNest persists only the read permission returned by Android and scans within those selected trees.
- A WorkManager worker scans selected folders, stages one file at a time in app-private storage, and sends it to the user's Telegram Saved Messages through TDLib.
- One-time work is queued when the user enables backup or adds a folder. A content-URI watcher is re-armed after each scan, and a periodic scan is scheduled as a fallback. Periodic work is best effort and cannot run more frequently than Android's 15-minute minimum.
- On Android 9 (API 28) and newer, WorkManager is constrained to Wi-Fi. On older supported versions the worker checks the active network before each scan/upload; a mobile network never passes that check.
- Immediately before a Telegram upload, the app binds its process network to the verified Wi-Fi network. This prevents TDLib from silently falling back to cellular if the Wi-Fi network disappears. It returns to Android's default network after TDLib reports completion or failure.
- If a VPN is the active route, CloudNest does not bind directly to its underlying Wi-Fi; backup waits so it does not bypass the user's VPN.
- Work runs with a `dataSync` foreground notification. The app reports waiting, scanning, uploading, and failure states in Backup and Activity.

## Limits and user controls

Android may delay work because of Doze, battery restrictions, vendor-specific background limits, force-stop, offline periods, or a document provider that does not send change notifications. New files may therefore not upload immediately. A manual scan is available, and periodic work is the fallback.

TDLib does not provide CloudNest with a supported cancellation call for an already-started `sendMessage` file upload. If backup is switched off or WorkManager stops while one file is in flight, that file may finish or fail over the pinned Wi-Fi network. The worker will not start another file while backup is disabled. If Wi-Fi disappears, no mobile-data fallback is permitted.

The persisted document permission can be revoked by the user or provider. CloudNest reports the affected folder and lets the user select it again. Removing a folder releases its local permission and stops future scans; Telegram files already uploaded are left untouched.

Original Quality preserves input bytes. Storage Saver currently only recompresses JPEG photographs to a maximum 2048-pixel edge at JPEG quality 82 when the result is smaller; other formats and video are uploaded unchanged. Metadata can change in the recompressed JPEG.

## Official references

- [WorkManager work constraints](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)
- [WorkManager periodic work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work#schedule_periodic_work)
- [Android document and folder access](https://developer.android.com/training/data-storage/shared/documents-files)
- [Long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
