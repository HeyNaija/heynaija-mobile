# Settings, bottom clearance

## Sub-features
The settings list. Its last line ("HeyNaija for testing. Free software under the AGPL.") is the check that scrolling content clears the tab bar.

## How to get to it (user POV)
On Home, tap "Settings" (the gear, top right).

## Driving it with Maestro
`scrollUntilVisible` on `.*Free software under the AGPL.*`, take a screenshot, then `tapOn: "Back"`.

## Gotchas
The last line has to sit above the iOS glass bar in the screenshot: Maestro's visibility check can't tell. Never tap Sign out, Delete your account, or a server choice.
