# Gists sheet

## Sub-features
The list of live Gists, and "Start a Gist".

## How to get to it (user POV)
On Home, tap "Gists" at the top right.

## Driving it with Maestro
`tapOn: "Gists"`, then `assertVisible: "Live audio rooms. Not recorded."`. Close it with `tapOn: "Close sheet"`.

## Gotchas
Never tap "Start a Gist": it goes live on whichever server Settings points to. With nothing live, the sheet shows "No Gists are live right now."
