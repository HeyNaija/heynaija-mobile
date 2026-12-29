---
name: bug-fix
description: Use when someone reports a bug, crash, regression or wrong behaviour in HeyNaija mobile (heynaija-mobile), or asks to fix one, before changing any code. Runs the whole job, from questions to an open pull request.
---

# Fix a HeyNaija bug

Fix the cause, not the symptom. Work through the stages in order, and tell the contributor which stage you're on.

## 1. Ask

Get what the report doesn't already say, one question at a time:

- What did you do, step by step?
- What did you expect, and what happened instead? Is there a screenshot or recording?
- Android or iOS? Which phone or simulator, and which OS and app version?
- Signed in or out? On which server?
- Every time, or only sometimes? Did it work before?

Don't ask what the code or git history can tell you.

## 2. Reproduce it

Launch the app with the verify-heynaija skill, keep to its "Never" list, and follow the steps. If the bug is in shared logic, a failing test in `shared/src/commonTest` is quicker.

The app has no crash reporting, so the evidence comes from the device. Use a debug build, because some log lines only print there.

| Platform | Logs |
|---|---|
| Android | `adb logcat -d -s System.out AndroidRuntime` |
| iOS simulator | `xcrun simctl launch --console-pty --terminate-running-process <udid> ng.heynaija.app` |
| iOS simulator crash | The newest HeyNaija report in `~/Library/Logs/DiagnosticReports/` |

Keep tokens, email addresses and private messages out of anything you share.

**Done when** you can make it happen on demand. If you can't, say what you tried and ask for more detail. Don't guess at a fix.

## 3. Find the root cause

Use the Superpowers `systematic-debugging` skill. If it isn't installed, ask once, in a message with no other question: "This step works best with the Superpowers plugin. Want to install it?"

- **Yes:** in Claude Code, give them `/plugin install superpowers@claude-plugins-official` to type, and carry on once the skill is available. Never install it without a yes.
- **No, or their agent can't use it:**
  1. Follow the wrong value or state back to where it first goes wrong.
  2. Check what changed there (`git log -p -- <file>`), and compare with similar code that works.
  3. Write down one theory: "X causes this, because Y".
  4. Test it with the smallest change or log line that could prove it wrong. If it's wrong, undo that and form a new theory.
  5. After three wrong theories, stop and talk it through with the contributor.

**Done when** you can explain the whole chain from cause to symptom, with evidence. Tell the contributor before you fix it.

## 4. Fix it

- Work on a branch, never on `main`.
- Write a test that fails because of the bug, and watch it fail. If a test can't reach it, record the steps and a "before" screenshot.
- Fix it where it first goes wrong. Search for other callers with the same problem.
- Make it the smallest fix that removes the cause, following the code rules in stage 2 of `.claude/skills/build-feature/SKILL.md`, including KISS, DRY and SOLID.
- Keep other clean-up out of the PR, and remove any logging you added.

**Done when** that test passes, along with the build and test commands in the verify-heynaija skill.

## 5. Review

Read the whole diff (`git diff main`, plus new files) as a reviewer would, including for slow code, broken KISS, DRY or SOLID rules, and anything that could be deleted or made shorter. Then run the blast-radius skill on it. Fix what you find and run the tests again.

## 6. Alpha test

Use a local build and the verify-heynaija skill.

1. **Smoke test.** Run every flow, on each platform you can. A failure is a regression, unless the flow was checking the buggy behaviour. In that case, update the flow and its page in `features/`, and say so in the PR. Never loosen a flow just to make it pass.
2. **The bug.** Repeat the steps from stage 2 and check it's gone.
3. **Contributor's turn.** Ask them to try it. Leave anything that posts, likes, follows or goes live to them.

A platform you couldn't test goes under "Not checked" in the PR.

## 7. Pull request

Follow the heynaija-proof-pr skill, and put the root cause under "Why". Get the contributor's go-ahead before you commit, push or open anything.

## 8. Reflect

Run the reflect skill. Any skill edits it suggests go in a separate PR.
