---
name: heynaija-proof-pr
description: Use when opening, updating or writing the description of a pull request to HeyNaija mobile (heynaija-mobile), or when a reviewer asks how a change was tested or what it looks like.
---

# Open a PR that proves its work

A reviewer should be able to judge the change from the description, without building the app. Every claim in it comes with something they can see: a screenshot, a test name, or a command and its result.

## 1. Keep it to one change

Compare the branch with `main` (`git diff main...HEAD --stat`). Anything the title doesn't cover goes in another PR.

## 2. Gather the proof

Run the checks on the commit you're about to push. Older results don't count.

| The change | The proof |
|---|---|
| Anything | `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug` |
| Shared or iOS code | `./gradlew :shared:iosSimulatorArm64Test`, or an Xcode build |
| Bug fix | A test that fails without the fix and passes with it, or steps to reproduce with before and after |
| Something you can see | Before and after screenshots, on Android and iOS |
| Movement or gestures | A short screen recording |
| A flow through the app | The verify-heynaija flows, with the pass count for each platform |

Screenshots: `adb exec-out screencap -p > android.png` and `xcrun simctl io booted screenshot ios.png`. Look at each one before using it. Use public screens, with no private messages, email addresses or tokens showing.

## 3. Write the description

Use these sections, in this order:

```markdown
## What
Two or three lines on what changes for the person using the app.

## Why
The problem, with a link to the issue if there is one.

## Proof
| Claim | Evidence |
|---|---|
| The last setting clears the tab bar | Screenshot below; `settings-bottom` flow passes on both |
| Shared tests pass | `./gradlew :shared:testAndroidHostTest`: passed |

### Screenshots
| | Before | After |
|---|---|---|
| **Android** | | |
| **iOS** | | |

## Not checked
What you didn't test, and why. For example: no iPhone to hand, so simulator only.

## Where to look
The one or two files that matter most, and any decision you'd like a second opinion on.
```

- A claim with no evidence moves to **Not checked**.
- Mark any screenshot that uses placeholder data.
- A change nobody can see (a refactor, the build) replaces the screenshots table with "No visible change".

## 4. Open it

Get the author's go-ahead before you push or open the PR.

**Add the images with `gh` 2.99 or later** (`gh --version`). Put each one in its cell as `![alt text](./shot.png)`, with the path relative to the body file, then attach the same file:

```bash
gh pr edit <number> --body-file body.md --attach './shot.png#alt text'
```

`gh` uploads the file and swaps the reference for the uploaded link. Repeat `--attach` for each image. An attached file the body doesn't mention goes at the end of the description.

This repo is public, so anyone can see an upload. Look at every image again before you attach it.

With an older `gh`, or without write access, the author drags the images into the description on GitHub instead. Tell them which file goes in which cell.

Afterwards, read the saved description and check that every image shows and no cell is empty.
