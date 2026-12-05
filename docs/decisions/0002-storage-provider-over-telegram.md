# ADR 0002: keep Telegram login out of the storage-only app

- **Status:** superseded by [ADR 0003](0003-android-tgdrive-webview.md) after the user clarified that their existing TGDrive website already uses Telegram storage and must be available as a phone app.
- **Date:** 2026-12-02.
- **Decision:** CloudNest will not request Telegram user authorization while it is a file-storage app. Android uses CloudNest's local development account endpoint for the prototype. Future file storage must use a separately selected `StorageProvider` adapter.
- **Reason:** Telegram's official API Terms section 1.3 requires third-party client apps to make the main Telegram apps' basic features function correctly. A storage-only app does not currently implement those client features. Treating Telegram authorization as a storage credential appears inconsistent with that requirement. This is a product/terms interpretation, not Telegram's approval or legal advice.
- **Trade-off:** this departs from the initial Telegram-as-storage decision. CloudNest needs a separately selected provider before it can offer actual cloud storage. Telegram sharing/import through Android's share sheet may be evaluated separately.
- **Future reconsideration:** revisit only after a Telegram policy review and a product decision to build the necessary Telegram client functionality, or if Telegram provides written guidance permitting the storage-only use.
- **Constraints:** do not send verification codes, store Telegram sessions, claim Telegram storage, or describe the current local fake API as production storage. Do not connect paid or external providers until credentials, cost, and data location are approved.
