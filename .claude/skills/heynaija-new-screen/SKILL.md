---
name: heynaija-new-screen
description: Use when adding or changing a screen, list, form, bottom-pinned control or copy in the HeyNaija mobile repo (heynaija-mobile, Kotlin Multiplatform + Compose), or when content is hidden behind the iOS glass tab bar.
---

# Add or change a HeyNaija screen

## Where code goes

- Screens live in `shared/src/commonMain`. Use `androidMain`/`iosMain` only for a platform API, behind an interface the shared code defines (like `NativeTabBar`).
- Colours, type and radii come from `theme/` (`HeyNaija.colors`, `Radii`). Never hard-code a colour. Theme values follow the web's tokens, so a new token starts on the web.
- New fields in `api/Models.kt` get a default, so an older server's JSON still decodes.

## Keep content clear of the tab bar

On iOS, every screen draws under the floating glass tab bar (and the Gist bar above it). `LocalTabBarClearance` is how far they cover the bottom of the screen. It's 0 on Android.

Add it to the bottom padding of anything that scrolls or is pinned to the bottom:

```kotlin
LazyColumn(contentPadding = PaddingValues(bottom = 32.dp + LocalTabBarClearance.current)) { ... }
Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = LocalTabBarClearance.current)) { ... }
```

Skip it if the screen is full screen (the tab bar hides there): a route whose `fullScreen` is true, or a sheet.

## Bars floating over the tab bar

Something pinned above the tab bar uses `overTabBarShape()` and `Modifier.overTabBar(shape)` from `gists/GistBar.kt`. That gives a capsule on iOS and a card on Android. Don't restyle it per screen.

## Wording

Follow the web app's copy: plain, short sentences in British English ("colour", "organise").

## Before you finish

Run the checks in the verify-heynaija skill. If the layout changed, take a screenshot on both platforms and scroll to the bottom of the list to check the last item clears the bar.
