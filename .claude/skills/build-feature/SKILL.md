---
name: build-feature
description: Use when someone asks to build, add or change a feature in HeyNaija mobile (heynaija-mobile), before writing any code. Runs the whole job, from agreeing the design to an open pull request.
---

# Build a HeyNaija feature

Work through the stages in order. Tell the contributor which stage you're on. If a later stage shows an earlier one was wrong, go back to it.

## 1. Brainstorm

Use the Superpowers `brainstorming` skill. If it isn't installed, ask once, before reading any code, in a message with no other question: "This step works best with the Superpowers plugin. Want to install it?"

- **Yes:** in Claude Code, give them `/plugin install superpowers@claude-plugins-official` to type, and carry on once the skill is available. Never install it without a yes.
- **No, or their agent can't use it:** read the code the feature touches, then ask one question at a time: what is it for, who uses it, what should it look like, and what's out of scope? Write a short design in the chat.

Two limits on the Superpowers skill: leave its design doc uncommitted, and once the design is approved come back to stage 2 here, not to its own planning skill.

The design says **which current behaviour changes on purpose**, or "none". Stage 4 depends on it.

**Done when** the contributor has approved the design.

## 2. Build

- Work on a branch, never on `main`.
- Follow `AGENTS.md`. For a screen, list, form or copy, follow the heynaija-new-screen skill.
- Build only what the design covers. Anything else goes in another PR.

**Work test-first (TDD).** Use the Superpowers `test-driven-development` skill if it's installed. For each piece of behaviour:

1. **Red:** write one small test in `shared/src/commonTest`. Run it and check it fails because the behaviour is missing, not because of a typo.
2. **Green:** write the least code that passes it.
3. **Tidy:** apply the rules below, with the tests still passing.

Test what the code does, not how it does it. If you wrote logic before its test, take the logic out and start from the test. Layout, wording and calls into a platform's own API don't need a unit test: stage 4 checks those in the running app. Move any logic out of them so it can be tested.

**Write the least code that does the job well.** Understand the code you're changing first, then stop at the first of these that works:

1. Leave it out, if the design doesn't need it.
2. Reuse what's already in this repo. Search before you write a helper.
3. Use Kotlin's standard library, Compose or the platform.
4. Use a library the app already has. Ask before adding a new one.
5. Write the shortest clear code that works.

**Follow KISS, DRY and SOLID strictly.** Here they mean:

- **KISS:** the simplest design that meets the need. If it takes a paragraph to explain, simplify it.
- **DRY:** each rule, value and piece of state lives in one place. Change the shared code instead of copying it. Code that only looks alike, but changes for different reasons, stays separate.
- **SOLID:**
  - Each class or function has one job.
  - Add a new case without editing unrelated ones.
  - Every implementation keeps its interface's promises.
  - Interfaces stay small.
  - Shared code depends on interfaces for platform APIs, never on the platform itself.

SOLID is not a reason to add layers. Add an interface when there's a second implementation, a platform API or a test that needs one.

- No boilerplate: no interface without one of those reasons, no wrapper that only passes a call on, no setting nobody changes, nothing "for later".
- Make it fast by default: give lazy list items stable keys, keep heavy work out of composables and off the main thread, and don't fetch or loop over the same data twice.
- Add a cache or a cleverer algorithm only when a measurement shows it's needed. Between two equally short options, pick the faster.
- Never cut input checks, error handling, security, accessibility or tests to save lines.

**Done when** every new piece of logic has a test you saw fail first, and the build and test commands in the verify-heynaija skill pass.

## 3. Review

Read the whole diff (`git diff main`, plus new files) as a reviewer would: bugs, missed cases, broken `AGENTS.md` rules, slow code, and anything that could be deleted, reused or made shorter under the rules in stage 2, including KISS, DRY and SOLID. Then run the blast-radius skill on it. Fix what you find and run the tests again.

**Done when** no confirmed problem is left, or the contributor has accepted it.

## 4. Alpha test

Use a local build. Release builds only come from `main`, so TestFlight and Play testing happen after the merge. Use the verify-heynaija skill for all of it, including its "Never" list.

1. **Smoke test.** Run every flow, on each platform you can, to check that what worked before still works.
2. **New behaviour.** Drive the feature itself and take screenshots.
3. **Contributor's turn.** Ask them to try it, and say what to look at. Leave anything that posts, likes, follows or goes live to them.

When a smoke test flow fails:

| Cause | What to do |
|---|---|
| The design changes that behaviour on purpose | Update the flow and its page in `features/`, in this PR, and say so in the description |
| The design doesn't mention it | It's a regression. Go back to stage 2 |
| The device or sign-in | Fix the setup with the skill's Doctor section, then run it again |

Never loosen a flow just to make it pass.

**Done when** the flows pass and the contributor is happy. A platform you couldn't test goes under "Not checked" in the PR.

## 5. Pull request

Follow the heynaija-proof-pr skill. Get the contributor's go-ahead before you commit, push or open anything.

## 6. Reflect

Run the reflect skill. Any skill edits it suggests go in a separate PR.
