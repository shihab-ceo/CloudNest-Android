# ADR 0001: begin with a local fake API and Android shell

- **Status:** accepted for the first development slice.
- **Decision:** use Node.js built-in modules for the local fake API so it runs without dependency downloads; use a native Android Java Activity for the first UI shell.
- **Reason:** the workspace had no source code and the user wants implementation to begin. This provides a testable multi-user API base and a visible Android starting point without account credentials or external services.
- **Trade-off:** in-memory data disappears on restart; Android preview uses sample content and is not yet API-connected. This is not deployable software.
- **Next gate:** superseded by the TGDrive Android wrapper decision in [ADR 0003](0003-android-tgdrive-webview.md).
