---
name: verify-heynaija
description: Use when checking a HeyNaija mobile (heynaija-mobile) change before calling it done, building or running the iOS app on the simulator, when the app signs you out after a rebuild (Keychain error -34018), tapping through screens, checking that content clears the tab bar, or taking evidence screenshots with Maestro.
---

# Verify a HeyNaija mobile change

## Build and test first

| What | Command |
|---|---|
| Shared tests and Android build | `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug` |
| iOS shared tests | `./gradlew :shared:iosSimulatorArm64Test` |

Then drive the running app if the change can be seen or tapped.

## Drive the app with Maestro

The flows in `flows/` drive the real app on both platforms with the same YAML. They use visible text and accessibility labels, because the app has no test tags. The app id is `ng.heynaija.app` on both platforms.

Needs [Maestro](https://maestro.mobile.dev) (written with 2.14.0) and a signed-in app. Use a test account if you have one.

## Launch

Run from the repo root.

**Android:**
```bash
emulator -avd <a phone from: emulator -list-avds> -no-snapshot-save -no-boot-anim &   # note its PID
adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 5; done
./gradlew :androidApp:installDebug
```

**iOS:**
```bash
S=<udid of an iPhone from: xcrun simctl list devices available>
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination "id=$S" -derivedDataPath build/dd \
  CODE_SIGN_STYLE=Manual CODE_SIGN_IDENTITY=- DEVELOPMENT_TEAM= PROVISIONING_PROFILE_SPECIFIER= build
xcrun simctl boot $S; xcrun simctl bootstatus $S -b
xcrun simctl install $S build/dd/Build/Products/Debug-iphonesimulator/HeyNaija.app
```

Sign the build locally, as above, not with `CODE_SIGNING_ALLOWED=NO`. An unsigned app can't use the Keychain (error -34018), so it signs the user out on every launch. The first build can take 5–15 minutes.

Installing replaces the build already on that simulator or emulator.

**Ready** means `maestro --device <id> hierarchy` lists the tab labels (Home, Search, Communities, Notifications, Profile).

## Doctor

Run this first, and again whenever something looks off:

```bash
maestro --device <id> hierarchy | grep -c '"Profile"'   # 0 = app not up, or signed out
```

| Symptom | Cause |
|---|---|
| `simctl install` hangs for minutes | The simulator's services are stuck. `xcrun simctl shutdown $S`, then boot again. |
| "Discover" missing on Home | Signed out. Ask the user to sign in. Never type their password. |
| macOS has no `timeout` command | Expected. Don't wrap commands in it. |

Drive one run per device at a time. Driving a device changes what the user sees. Tell the user before you start a run.

## Drive

```bash
OUT=$PWD/build/verify/<android|ios>-$(date +%H%M%S); mkdir -p $OUT
maestro --device <emulator-5554|udid> test --test-output-dir $OUT .claude/skills/verify-heynaija/flows/
```

Run one flow by passing its file instead of the folder. Writing a new flow:

- Start with `launchApp`. Never use `clearState`, because it signs the user out.
- iOS has no system back. Tap "Back" or "Close sheet" instead of using `back`.
- Text fields don't expose their placeholder. Find the field by its label (e.g. the search field is `text: "Search", index: 0`, and the tab is index 1).
- `takeScreenshot: <name>` takes a bare name. Files land under `$OUT/<timestamp>/<flow name>/takeScreenshot/`.
- Find labels with `maestro --device <id> hierarchy`.

## Evidence

A run proves something when **all flows pass** and the screenshots show the expected state. Read the screenshots for anything about layout. Maestro counts an element as visible even when the iOS glass tab bar covers it, so check clearance by eye, not by `assertVisible`.

Evidence stays in `build/verify/` (gitignored). Name the folder in your report.

## Cleanup

- Android: `kill <emulator PID you noted>`. Never kill by process name.
- iOS: `xcrun simctl shutdown $S`, but only if you booted it.
- Keep `build/verify/`.

## Never

Tap "Sign out", "Delete your account", the server choices in Settings, "Start a Gist", or anything that posts, likes or follows. The app may be signed in to a real account on the live server.

## Feature map

`features/README.md` lists what the flows cover and what's still missing.
