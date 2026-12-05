# ADR 0003: package the existing TGDrive website in Android

- **Status:** accepted for the current Android prototype.
- **Date:** 2026-12-03.
- **Decision:** use an Android WebView to load the user's existing `https://tgdrive.ihrltd.com/` website. The website remains responsible for Telegram authorization and file operations.
- **Reason:** the user already has a working direct-MTProto website and wants to use the same storage from an Android app on any phone. This removes the unrelated email/password demo and local `127.0.0.1` server from the mobile flow.
- **Trade-off:** this is an Android app wrapper, not a native TDLib client. It depends on the website being online and currently inherits the website's `api_id`/`api_hash` setup step.
- **Security:** WebView accepts HTTPS on the TGDrive host only, opens external HTTPS links outside the app, rejects cleartext and mixed content, and uses Android's file picker/Download Manager. It does not inject JavaScript bridges or transmit stored Telegram credentials to the local fake API.
- **Follow-up:** test WebView login, upload/download, IndexedDB persistence, and back navigation on the user's phone. If a native TDLib version is needed, build it separately after the required Android NDK/CMake toolchain and app credentials are available.
- **Release note:** review Telegram API terms and applicable source/licensing requirements before distributing to other users.
