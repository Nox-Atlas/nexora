# Nexora

[Français](README.fr.md)

A light, sober home screen for Android TV: your apps, your videos to resume, your HDMI inputs. No ads, no account, no analytics, no background service. The APK is about 100 KB.

## Features

- **Side menu**: Home, Channels (opens [Séance](https://github.com/nox-atlas/seance) live TV), Apps, Search, Settings, then your TV and HDMI inputs. Long-press an input to rename it.
- **Resume**: a large picture with a summary, and rows of unfinished videos by category: YouTube and, if Séance is installed, movies, shows, live and streaming. Long-press to hide one.
- **Apps**: one row. Long-press OK to move, hide, uninstall an app or give it a number key (1 to 9).
- **Also**: favorite channels and recommendations, Wi-Fi and Android settings next to the clock, accent colour taken from the picture, depth effect and screensaver. Animations can be turned off.
- English, French and Arabic, with a right-to-left layout for Arabic.

## Install

Android TV 8 or later.

- **With F-Droid** (offers updates automatically): add this repository, shared with Séance:
  `https://nox-atlas.github.io/seance/fdroid/repo?fingerprint=9A15E0437E1156695D478CC96E68B553828CAB6632FB873A2C129A531F002107`
- **Manually**: download the APK from the [latest release](https://github.com/nox-atlas/nexora/releases/latest).

Then open Nexora, choose "Settings" in the side menu, then "Choose the TV home screen". Keep your previous home app installed until you are happy with the result.

SHA-256 fingerprint of the app certificate:

```
365b0f9e8a1b9f9d94faa276362a523d1deb2a0836c587e73ff863d6f4b052a4
```

## Permissions and privacy

| Permission | Why |
|---|---|
| Read TV listings (asked once, can be refused) | YouTube videos to resume, featured pictures |
| Network state | Wi-Fi or Ethernet icon |
| Internet | YouTube thumbnails and featured pictures, over HTTPS only |
| Request app removal | "Uninstall" in the menu; Android asks you to confirm |

Pictures are downloaded from the servers chosen by YouTube and by your installed apps, which therefore see your IP address. Nexora sends nothing else.

Séance only shares its list with apps signed with the same key, so a version you build yourself shows YouTube videos only.

## Known limits

- Tested on one TV only (Android 14). Inputs may behave differently on other brands.
- YouTube does not provide featured pictures: Nexora shows your latest unfinished videos instead.

## Build

You need JDK 17 and Android SDK 35.

```
./gradlew testDebugUnitTest assembleDebug
```

## License

[GPL-3.0-or-later](LICENSE). Nexora is not affiliated with Google, YouTube or any app it displays.
