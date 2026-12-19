# Instalock

Android accessibility blocker for Instagram's infinite-scroll surfaces. Blocks Reels, the home feed, Explore, and `instagram.com` feeds in mobile browsers while leaving Messages, Search, Stories, Profiles, posting, and single DM reels usable.

No root, no network permission, no AndroidX runtime dependencies (~58 KB release APK). Everything runs locally on the device.

## Behavior

| Surface | Behavior |
| --- | --- |
| Reels tab | Hidden from the bottom bar across all main tabs; bounced back to Home if opened directly |
| Home feed | Posts covered opaquely; stories rail left visible |
| Explore / Search | Explore grid and chips covered; top search bar and Search screen stay usable |
| Direct (inbox & threads) | Usable; inbox shows the 4-tab bar without Reels, threads hide it for the message input |
| DM shared reels | Watch and react to the sent reel (optional comments toggle); vertical scrolling past it returns to the thread |
| Profiles | Usable; opening a profile's reels bounces if Instagram chains into another creator |
| Stories | Untouched |
| `instagram.com` in browsers | Home feed, `/reels`, `/reel`, and `/explore` covered; `/direct`, `/stories`, `/p/`, and profiles allowed |

### Audio
While a blocked surface is on screen, Instalock takes exclusive audio focus (`GAIN_TRANSIENT_EXCLUSIVE`) and mutes `STREAM_MUSIC`, then restores the previous mute state and releases focus as soon as you switch to an allowed surface or leave Instagram.

### Bottom bar
Instalock uses two separate `TYPE_ACCESSIBILITY_OVERLAY` windows: a fixed-position 4-tab bar (`Home`, `Messages`, `Search`, `Profile`) aligned over Instagram's bottom pill, and a separate content cover above it. Because the bottom bar window never resizes across tabs, switching between Home, Messages, Explore, and Profile has no movement animation and keeps Reels off the bar.

### Uninstall & tamper protection
Core blocking rules are permanently enabled once installed (only muting and shared-reel comments are toggleable). Instalock registers a `DeviceAdminReceiver` to prevent uninstalling via launcher/App Info/Package Installer, and `TamperGuard` bounces Settings screens that attempt to disable or remove the service.

## Build and install

Requires JDK 17, Android SDK (compileSdk 35), and Gradle.

```sh
./dev.sh release    # build ~58 KB R8-minified APK, install, activate Device Admin, restart service
./dev.sh build      # debug build + install
./dev.sh test       # run JVM unit tests
./test.sh           # run on-device end-to-end checks over adb
```

Other helpers:

```sh
./dev.sh state          # overlay, service, audio, foreground status
./dev.sh log            # tail logcat
./dev.sh learn on|off   # view-id logging for updating selectors (debug builds)
```

## Project layout

- `app/src/main/java/com/instalock/Ig.kt` - Instagram, browser URL bar, and Settings view IDs
- `app/src/main/java/com/instalock/Surface.kt` - classifies the active Instagram screen
- `app/src/main/java/com/instalock/Policy.kt` - cover/bounce/release decisions and shared-reel pin state machine
- `app/src/main/java/com/instalock/Overlay.kt` - two-window overlay (content cover + fixed 4-tab bar)
- `app/src/main/java/com/instalock/AudioGuard.kt` - audio focus + stream mute guard
- `app/src/main/java/com/instalock/WebGuard.kt` - browser `instagram.com` URL filter
- `app/src/main/java/com/instalock/TamperGuard.kt` - Settings / uninstall bounce guard
- `app/src/main/java/com/instalock/InstalockService.kt` - `AccessibilityService` entry point
- `app/src/main/java/com/instalock/InstalockAdminReceiver.kt` - `DeviceAdminReceiver` for uninstall protection
- `app/src/main/java/com/instalock/MainActivity.kt` - minimal settings UI

## Privacy & limitations

- Requests no `INTERNET` permission and sends nothing off the device.
- View IDs in `Ig.kt` may need updates when Instagram changes its layout.
- Any non-Device-Owner blocker can still be bypassed via Safe Mode or ADB.
