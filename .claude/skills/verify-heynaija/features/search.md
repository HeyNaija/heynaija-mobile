# Search

## Sub-features
Typing a query and seeing results for people, communities and posts.

## How to get to it (user POV)
The Search tab.

## Driving it with Maestro
`tapOn: {text: "Search", index: 0}`, then `inputText` and `hideKeyboard`. The help text "Find people by name or handle…" disappears once results show.

## Gotchas
Results come from the live server and change. Assert that the help text has gone, not on any particular result.
