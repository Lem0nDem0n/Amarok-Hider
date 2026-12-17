![banner](https://github.com/user-attachments/assets/63a8fc76-30a0-4460-85be-4264b1f69334)

# Amarok-Hider

[![](https://img.shields.io/github/v/release/deltazefiro/Amarok-Hider?label=GithubRelease)](https://github.com/deltazefiro/Amarok-Hider/releases)
[![](https://img.shields.io/f-droid/v/deltazero.amarok.foss?color=blue)](https://f-droid.org/zh_Hans/packages/deltazero.amarok.foss/)
[![](https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/deltazero.amarok.foss&color=orange)](https://apt.izzysoft.de/fdroid/index/apk/deltazero.amarok.foss)

🌐 **ENGLISH** | [简体中文](https://github.com/deltazefiro/Amarok-Hider/blob/main/README.zh.md)

> [!WARNING]
> **AI-generated code.** All the changes listed below were written by the **deepseek-1214** model and verified on a single device (Xiaomi 15, HyperOS 3, Android 16). They are provided as-is: please review carefully before relying on them for anything important.

## Personal fork: what changed and why

This repository is a personal fork of [deltazefiro/Amarok-Hider](https://github.com/deltazefiro/Amarok-Hider) maintained on the `feat/clone-profiles` branch. The upstream project is unchanged otherwise; builds use the normal `:app:assembleFossDebug` task. Every item below was tested on a Xiaomi 15 running HyperOS 3 (Android 16, Root mode).

1. **Hide apps from clone profiles (MIUI "Dual Apps" / work-profile clones)**
   - *Why:* the original app key was a bare package name, so Amarok could only see and toggle the primary-user copy of an app. Clone apps live under another Android user (e.g. user 999 / `XSpace`) and were invisible to the picker.
   - *What:* app keys are now `"<userId>:<packageName>"` (legacy keys map to user 0). Clone launcher apps are enumerated through a privileged shell channel (Shizuku shell identity when granted, root shell otherwise). Root/Shizuku hiders act per user, and clone apps can be launched from the Apps screen. Dhizuku cannot control another user, so clone entries are skipped in that mode.

2. **App profiles (named sets of managed apps)**
   - *Why:* switching which apps are hidden for different situations (home, work, etc.) previously meant re-picking apps every time.
   - *What:* named profiles stored in `hider_state`. A fresh install gets one empty "Default" profile, and deleting the last profile recreates it. Switching a profile while hidden reveals apps only in the old profile and hides apps only in the new one, with rollback if a step fails. Profiles can be switched from the dashboard hero card (infinite looping wheel with perspective, snap and haptics) and from the Apps screen (chips, edit pencil, kebab menu for rename/clone/delete). Automation: `deltazero.amarok.SWITCH_PROFILE` broadcast (extra `profile` = name or id) and a new `PROFILE_SWITCHED` shell-command trigger.

3. **"Hide on lock" (merged auto hide)**
   - *Why:* there were two overlapping auto-hide options ("Hide automatically" and a new "Hide on lock") and the original one was locked behind the Quick Hide service.
   - *What:* one switch — when the device is locked (screen off), hide immediately (delay 0) or after the configured delay; unlocking cancels an unexecuted delayed hide, and items already hidden stay hidden until revealed manually. No toast is shown for lock-triggered hiding (`silent = true`); manual actions keep their status messages.

4. **Quick Hide service no longer requires notifications**
   - *Why:* the floating button service was a foreground service and refused to start without notification permission and a persistent notification.
   - *What:* `QuickHideService` is now a plain (non-foreground) service. The notification-permission gate was removed from `QuickHideController` and the settings screen, and `FOREGROUND_SERVICE*` manifest entries were dropped. Only the overlay permission is needed for the floating button.

5. **HyperOS-safe app hide order in Root mode**
   - *Why:* with the original `pm disable; pm hide`, HyperOS 3's launcher processed the hide before the disable and deleted the app's launcher database entry (folder placement included), so unhiding put the icon back in an empty cell as a new shortcut.
   - *What:* for primary-user packages the hider now runs `pm disable` for the whole batch, waits 1.5 s once (`LAUNCHER_SETTLE_DELAY_MS`) for the launcher to settle, then runs `pm hide`; unhiding does `pm unhide`, waits, then `pm enable`. This keeps folder placement while still hiding the package from system settings. In a drawer-style launcher, an app that was only in the app drawer is still re-added to the home screen by the launcher itself after unhide; this is a launcher behavior and was left as is.

6. **Hide-own-icon works again on HyperOS**
   - *Why:* upstream requires a dial-code test (`*#*#262765#*#*` -> reopen Amarok) before hiding its own icon, and HyperOS drops that background `SECRET_CODE` broadcast ("Greezer Denial"), so the switch could never complete.
   - *What:* the dial-code verification gate was removed (matching Amarok 0.10.1: countdown confirmation, then hide). Hiding the icon also turns off the calendar disguise. A dynamic in-activity receiver for the dial code was added so the code can still reopen Amarok while the app is in the foreground.

7. **UI and tests**
   - Compact single-row top app bars on every tab, a fixed Apps grid layout, and new profile strings (en / zh-CN / zh-TW).
   - New unit tests: `AppKeyTest`, `AppProfileTest`, `HiderStateRepositoryProfileTest`, `ProfileWheelTest`.
   - Development notes (Chinese) live in `docs/dev-notes.zh-CN.md`.

## What is Amarok?

Amarok is a lightweight Android privacy tool that shields your files and apps from prying eyes without the overhead of encryption.

By default, file obfuscation changes names without touching file contents. You can also opt to scramble file headers or text. Amarok can hide apps from the launcher using Shizuku, Dhizuku, or root access.

> [!WARNING]
> **Amarok is NOT an encryption tool.**\
> Amarok hides data but does not cryptographically secure it. Do not use this tool for high-value secrets.

## Features

- **One-Click Privacy**: Instantly hide or unhide your selected files and apps.
- **Large files**: Hide files without rewriting their contents in filename-only mode.
- **Versatile App Hiding**:
  - **Root-Free Support**: Hides apps from the launcher using Shizuku or Dhizuku.
  - **Root Support**: Leverages Xposed to _thoroughly_ scrub apps from system menus and 3rd-party detection.
- **Panic Button**: A discreet floating button to instantly hide everything.
- **Quick Settings Tile**: Toggle visibility directly from your control center without opening the main app.
- **Secure Access**: Protect Amarok itself with a Password or Fingerprint lock.
- **Camouflage Mode**: Disguise Amarok as a Calendar app.

## Screenshots

<table>
  <tr>
    <td><img src="https://github.com/deltazefiro/Amarok-Hider/assets/41465688/b3fe6b18-cb3e-488b-81cb-ff5ed005664b" alt="Image 1"></td>
    <td><img src="https://github.com/deltazefiro/Amarok-Hider/assets/41465688/1a6f147c-286a-428c-9470-a469b4dd9f4e" alt="Image 2"></td>
    <td><img src="https://github.com/deltazefiro/Amarok-Hider/assets/41465688/9b61b94f-26f2-4457-b189-93c75a09e7d5" alt="Image 3"></td>
  </tr>
  <tr>
    <td><img src="https://github.com/deltazefiro/Amarok-Hider/assets/41465688/9ef70932-c242-4cc6-a84d-5b14ddf8a814" alt="Image 4"></td>
    <td><img src="https://github.com/deltazefiro/Amarok-Hider/assets/41465688/3702143d-dac5-435d-9615-323ada02c63e" alt="Image 5"></td>
    <td><img src="https://github.com/deltazefiro/Amarok-Hider/assets/41465688/a2016488-0c13-4144-93ed-5ca35179df79" alt="Image 6"></td>
  </tr>
</table>

## Download

[![](https://img.shields.io/github/v/release/deltazefiro/Amarok-Hider?label=GithubRelease)](https://github.com/deltazefiro/Amarok-Hider/releases)\
[![](https://img.shields.io/f-droid/v/deltazero.amarok.foss?color=blue)](https://f-droid.org/zh_Hans/packages/deltazero.amarok.foss/) (FOSS)\
[![](https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/deltazero.amarok.foss&color=orange)](https://apt.izzysoft.de/fdroid/index/apk/deltazero.amarok.foss) (FOSS) (Pre-release channel)

## Documentation & Usage

[Get started](docs/user/intro.md) with a [folder](docs/user/hidefile.md) or an [app](docs/user/hideapp.md). If you can’t reveal an item, check the [recovery steps](docs/user/faq.md#how-can-i-recover-hidden-items) before reinstalling.

[![](https://img.shields.io/badge/AmarokDocs-ClickToView-brightgreen)](https://deltazefiro.github.io/Amarok-Hider/)

## Contributing

Thank you for dedicating your time to contribute to this project!
Contributions in all forms are welcomed, including reporting bugs, proposing new features, performing language translations, and submitting code development PRs.

We use [weblate](https://hosted.weblate.org/engage/amarok-hider/) for translations.

<a href="https://hosted.weblate.org/engage/amarok-hider/">
  <img src="https://hosted.weblate.org/widgets/amarok-hider/-/multi-auto.svg" alt="Translation status" />
</a>

## Credits

A massive thank you to the open-source community:

- **[aistra0528/Hail](https://github.com/aistra0528/Hail):** Core reference for the app hiding logic.
- **[RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku) & [iamr0s/Dhizuku](https://github.com/iamr0s/Dhizuku):** For enabling root-less permissions.
- **[Icongeek26](https://www.flaticon.com/authors/icongeek26) & [Freepik](https://www.freepik.com):** For the beautiful iconography.
- **[Jetbrains](https://www.jetbrains.com/community/opensource/#support):** For providing IDE support.

... and all the dedicated [contributors](https://github.com/deltazefiro/Amarok-Hider/graphs/contributors)!

## Disclaimers

**Amarok is provided "as is" without any warranties or conditions.**
The user is fully responsible for any harm, data loss, or consequences that may arise from using Amarok. Please backup important data before using hiding tools.
