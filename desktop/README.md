# CloudNest Desktop for Windows

<p align="center"><img src="cloudnest-logo.jpg" width="240" alt="CloudNest — Telegram Backup Storage"></p>

CloudNest Desktop is the Windows desktop edition in this repository, alongside the existing Android app. The source snapshot is [`CloudNest-Desktop-0.11.6-source.zip`](CloudNest-Desktop-0.11.6-source.zip). It includes the application source, build configuration, project notes, and the original license notices.

## Windows downloads

The Windows Release publishes two files:

- **CloudNest-Public-Setup.exe** — installable Windows app with Start Menu/Desktop shortcuts; requests administrator permission and installs WinFsp during setup. The in-app WinFsp button also requests administrator permission if setup could not install it. Starts with Windows by default after first launch; disable this in Options.
- **CloudNest-Public-Portable.exe** — portable app; run it without installing.

Download the latest [CloudNest-Public-Setup.exe](https://github.com/shihab-ceo/CloudNest-Android/releases/download/desktop-v0.11.6/CloudNest-Public-Setup.exe) or see the [CloudNest Desktop 0.11.6 release](https://github.com/shihab-ceo/CloudNest-Android/releases/tag/desktop-v0.11.6). Release tags are prefixed `desktop-` so they do not collide with Android release tags.

## First run

Both packages are built without a Telegram API key. Register an API app at [my.telegram.org](https://my.telegram.org) and enter its `api_id` and `api_hash` in CloudNest Options. Requires Windows 10 or 11 (64-bit), a Telegram account, and WinFsp for full-size drive support. The app is unsigned, so Windows may show an unknown publisher warning.

This is a beta build. Keep a separate copy of important files and test with nonessential files first.

## Source, attribution, and license

This is a modified and rebranded version of Tele2Drive 0.11.1 by dimzfrantic, which is an unofficial English fork of Xerife TeleDisco by Xerife Tech. The CloudNest rebrand and redistribution are made with permission from the Tele2Drive project maintainer, as represented by the CloudNest maintainer. Original attribution and license terms are preserved in the source archive. See [`MODIFICATIONS.md`](MODIFICATIONS.md).

## Build and release automation

A push that updates the desktop source or its release notes on `main` triggers the Windows workflow. It downloads pinned rclone and WinFsp binaries, verifies their SHA-256 checksums, builds the installer and portable app, then publishes the prerelease `desktop-v0.11.6` with both Windows downloads and the source archive.
