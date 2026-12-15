# CloudNest Desktop 0.11.6 (beta)

Windows desktop edition of CloudNest. The Windows app, installer, taskbar, tray, and in-app icon use the owner-provided CloudNest logo. The full logo is included in the source archive as `assets/cloudnest-logo.jpg`. This is a modified and rebranded version of Tele2Drive 0.11.1 by dimzfrantic, itself an unofficial English fork of Xerife TeleDisco by Xerife Tech. Original notices and license terms are included in the source.

## Downloads

- **CloudNest-Public-Setup.exe** — installable Windows app.
- **CloudNest-Public-Portable.exe** — portable Windows app; no installation required.
- **CloudNest-Desktop-0.11.6-source.zip** — desktop source code and documentation.

Both Windows builds require Windows 10 or 11 (64-bit), a Telegram account, and a Telegram API key from `my.telegram.org`. The app has no paid code-signing certificate, so Windows SmartScreen may show an unknown publisher warning.

## Beta notice

Test with files you can afford to lose. Keep another copy of anything important. This release has not been verified against a live Telegram account on a separate Windows computer.

## Installer behavior

The Setup installer requests administrator permission once and installs WinFsp during setup. If setup could not install it, the in-app WinFsp button explicitly requests administrator permission, passes correctly quoted MSI paths, and records a verbose MSI log at the actual Windows temp path. Setup writes `CloudNest-WinFsp-setup.log` to the Windows temp folder. On first launch, CloudNest enables Start with Windows (opens minimized to the tray); turn it off in Options if you prefer. The portable build cannot preinstall the system driver; use Setup for full drive support.

## Attribution

See `MODIFICATIONS.md`, `LICENSE`, and `LICENCA.txt` for provenance, credits, and license terms.
