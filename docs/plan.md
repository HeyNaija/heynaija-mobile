# Mobile plan

What the apps do now, what comes next, and what the backend
([HeyNaija/heynaija](https://github.com/HeyNaija/heynaija)) has to add first.

## Now

- Android and iOS apps from one Kotlin Multiplatform project ([ADR 0001](adr/0001-kotlin-multiplatform.md)).
- HeyNaija's look: the web app's colour tokens in light and dark, Plus Jakarta
  Sans, the wordmark, and the HN mark as the app icon. Text follows the phone's
  own size setting, one step smaller on small screens.
- **Signing in and joining** with an emailed code, through Kratos's native
  flows (ADR 0022 in the web repository), with Apple on iOS (below), or with
  Google. On iOS, Google's page opens in iOS's sign-in sheet as the app's own
  iOS OAuth client (PKCE and a nonce, no Google SDK), whose ID tokens Kratos
  takes as an extra audience. On Android:
  Credential Manager's "Sign in with Google" gives an ID token for Kratos's
  Google client, sent with its nonce to the native flow. A Google address that
  already has an account confirms an emailed code once and Google is connected
  (the web repository's Kratos policy); one nobody has joined with is told to
  choose Join HeyNaija, and joining with Google takes the handle from the
  form and the email from Google. Google needs an Android OAuth client in the
  same Google Cloud project as the web client, for the package `ng.heynaija.app`
  and each signing certificate's SHA-1 (see "Google sign-in" below). Joining asks for the age and
  the handle, as the web does. It asks for an invite only while the server says
  `needsInvite` (`GET /v1/signup/age`, its `inviteOnly` flag). Otherwise joining
  opens on the age, and an invite link's code goes along unseen, so the server can
  record where someone came from. The session token is kept in the
  Android Keystore or the iOS Keychain. Members who joined before the age
  question answer it first, and newcomers get the welcome steps.
- **Feeds:** Discover, Latest and Following, as on the web; profiles (posts,
  replies, media, pinned post), communities (join, leave, rules, pinned post),
  hashtags and bookmarks.
- **Followers and following** (ADR 0046 in the web repository): the counts on a
  profile open the lists, with X's tabs (Followers you know, Followers,
  Following), a Follow button on each row, and more people as you scroll. For
  members only: a visitor signs in first.
- **The bell on profiles** (ADR 0047 in the web repository): beside **Following**
  on the profile of someone the member follows. While it is on, each of their new
  posts and quotes is a notification and a push, "@ada posted". Settings →
  Notifications can turn these off.
- **Automated accounts** (The Arbiter for HeyNaija Games, ADR 0028 in the web
  repository, and Keke): the official tick, a green shield (not the identity
  tick), beside the name on their posts and replies and on their profile, which
  also says "Automated account", as on the web, from the API's
  `authorAutomated` and `automatedBadge`. Tapped, the tick opens a small card:
  "Official HeyNaija account", automated with nobody signed in to it, and
  "About this account" (Keke's page on the site, or the account's profile).
  Communities where only such an account starts posts (Chess
  Arena, Game Night, and Keke's Naija Today; the slugs are kept in
  `communities/BotOnlyCommunities.kt`) are left out of the composer's
  communities, and their page says who starts the posts in place of the Post
  button. Members reply in them as anywhere else.
- **Posts:** threads with the conversation above and replies below; posting
  (Post sits at the right of the rail on top of the keyboard, with what can be
  attached on its left) with up to four pictures, a video (sent in parts, then waited on until the
  worker has it ready), a poll, a community and who can reply; @mention
  suggestions while writing; replies,
  likes, reposts, quotes, bookmarks, sharing a link, pinning to your profile,
  deleting; mentions, hashtags and links in the text; link cards; pictures full
  screen with zoom; videos in the platform's own player.
- **Safety:** reporting posts and members, muting and blocking.
- **Gists**, the live audio rooms (ADR 0017 in the web repository), for members
  the `gists` flag lets in: Live now on Home, starting one from the bar, and the
  room as on the web: host, stage and listeners, joining to listen, asking to
  speak, the microphone (asked for only then), and the host's and co-hosts'
  controls (let speak, mute, make co-host, back to the listeners, remove, lock,
  requests on or off, end), reporting the Gist, and sharing its link (the web's
  `/gists/:id` page, which opens the app). A member who may only listen (under
  18, or no age on record: `gistStage` in `/v1/me`) is not offered to start a
  Gist, to ask to speak, or a microphone, as on the web. The room follows the web's join, reconnect and leave
  rules (`gist-session.ts`) and polls as it does. A tap on the microphone waits
  for the room to allow it: every connection starts as a listener's, and the
  server lets a speaker publish a moment later. Sound goes through LiveKit:
  its Android SDK, and on iOS its Swift SDK behind a small Swift wrapper in
  `iosApp` (`GistAudio.swift`) that implements the shared `GistAudio` interface.
  Once joined, a Gist plays until the member taps Leave or it ends: going back
  from the room, to any other screen, keeps them in it, with a bar above the
  tabs that names the Gist, says what their microphone is doing (and switches
  it), leads back to the room and can leave. It plays on with the app off
  screen or the phone locked too: Android runs a foreground service with a
  notification that can leave the Gist (media playback, and microphone while
  theirs is on); iOS has the audio background mode. One Gist at a time: joining
  another leaves the first. The room is followed while the app is on screen and
  its replies while the room is; the screen stays awake only on the room itself.
  On Android the app's state now belongs to the process, not the activity, so
  turning the phone no longer starts the app, or a Gist, again.
  Replies to a Gist use the post card and composer (text only, liked through the
  Gist, hidden by its host), and a reply's notification opens it in its Gist.
  Scheduled Gists (scheduling one, and changing its time, are done on the
  website): the Gist's screen shows when it starts, never LIVE, with Remind me
  for members, and for its host how many asked for a reminder, Start now from
  15 minutes before the time, and Cancel Gist. Its replies are open before it
  starts, as on the website. It is looked at every 30 seconds
  while shown, and turns into the room once it is live. Coming up on Home, under
  Live now, lists the next 7 days' with Remind me, and a reminder's notification
  (started, moved, cancelled, did not take place) opens the Gist.
- **Notifications** in the app, with the count on the tab, and which kinds you
  get (and email) in Settings.
- **Sign in with Apple on iOS** (ADR 0026 in the web repository): Apple's own
  button and sheet give an ID token for the app, sent with its nonce to Kratos's
  native flow as Google's is on Android, under the same account policy (an
  address that already has an account confirms an emailed code first; one
  nobody has joined with is sent to Join HeyNaija). Apple's one-time code then
  goes to `POST /v1/apple/token`, so the server can revoke Apple's token when
  the account is erased, as Apple requires. The web offers no Apple button;
  Settings there can disconnect it.
- **Push notifications on iOS** (ADR 0026 in the web repository), through Apple's
  push service directly, with no Firebase. Offered and asked for as on Android.
  The server seals each message as for Android; Apple carries only "You have a
  new notification" and `sealed`, and the notification service extension
  (`iosApp/NotificationService`) opens it with the key the app keeps in the
  Keychain of the app group `group.ng.heynaija.app`, and shows its words, or
  keeps the stand-in when it is another member's (the member signed in is in the
  group's defaults). Tapping it opens its link in the app. A build run from Xcode
  registers as `apns_sandbox`, an App Store or TestFlight build as `apns`.
- **Push notifications on Android** (ADR 0023 in the web repository), through
  Firebase Cloud Messaging. Offered once at the top of Notifications and in
  Settings, never asked for at start; the system's permission is asked for only
  then (Android 13 and later). The server seals each message with a key the app
  made, so Firebase carries it without reading it; the app opens it, drops one
  that is not for the member signed in, shows it (a newer one about the same post
  replaces it) and opens its link in the app when tapped. Signing out takes the
  phone off the server and gives up the token. The build reads
  `androidApp/google-services.json`, which is not in git: CI writes it from the
  `GOOGLE_SERVICES_JSON` secret, and a build without it has no push.
- **Posts marked sensitive** (ADR 0020 in the web repository, the 18+ label),
  the way the web shows them: a picture or video in a marked post waits behind
  "Sensitive content" and a Show button, unless the member chose otherwise in
  Settings; the text is never covered. The composer offers "Mark as sensitive"
  once pictures or a video are attached, the post menu adds or takes off the
  author's own mark, Settings can mark everything a member posts, and a post can
  be reported as not marked. Only adults are sent marked posts; all of it is
  behind the API's `adultLabels` flag. Not drawn blurred: Android before 12
  cannot blur, so nothing of the media shows until Show.
- **Stories** (ADR 0024 in the web repository): a post plus the updates its
  author adds to it. Feeds show a story once, as its newest update with the
  first post on one line above it; the first post's screen has Follow story and
  the updates oldest first, joined by a curved line, the later ones folded after the first three (since 18 December 2026; the author sees them all);
  an update's own screen names its place. The author writes the next update
  from the box at the end of the story ("Add update 3…") or the post's menu,
  in the sheet replies use, over the story. Needs the web's `feat/stories` API.
- **Age checks with the app store** where a law requires them (Texas's so far):
  before signing in or joining, Apple's Declared Age Range on iOS 26.2 and later,
  through a Swift wrapper (`AgeRange.swift`, as the API is Swift-only), and Google
  Play's Age Signals on Android. Under 18, or not confirmed where a law asks:
  they cannot go on. Elsewhere the app's own "I am 18 or older" stands
  ([release.md](release.md#age-checks)).
- **Search** for people, communities and posts, with trending topics.
- **Games** (ADR 0028 in the web repository), for members the `games` flag is on
  for: a Games button on Home's bar; the Game Score (this season's XP and rank,
  and all time); the games, with their status; leaderboards (Game Score or chess,
  this season, earlier ones or all time, everyone, people you follow or a
  community you joined); "How games scoring works", with the numbers from the API.
  **Chess**: connecting Lichess (iOS's sign-in sheet or the phone's browser, back
  to the app through `ng.heynaija.app://lichess`, which needs the server's
  `/lichess/return`), ratings, Refresh and Disconnect; games being played;
  challenges to you (Accept, Decline), waiting ones (Cancel) and recent ones;
  challenging a member (search, clock, rated or casual, colour, a thread in Chess
  Arena); a game's page with the board: the player's moves by tap or drag (only
  legal ones offered, a chooser for promotion; a move Lichess refuses goes back),
  draw offers, resign or abort, the clocks, the move list and stepping back
  through it, and turning the board for spectators. The rules are in shared
  Kotlin (`games/chess/Rules.kt`, checked against the standard move counts);
  Lichess still decides every move. Chess has the web's four tabs: Play,
  Leaderboard, Competitions and Posts (Chess Arena's threads and The Arbiter's
  tournament results). Competitions: the list, and a competition's page with
  its rules, standings and, for a Lichess tournament, Join on Lichess and Join
  the team; entering and withdrawing where a competition is scored here. A
  community with a Lichess team says so on its page, with its tournaments on a
  page of their own. Making, changing or cancelling competitions and linking a
  team stay on the website, as moderators' tools; the member's Lichess line on profiles (Challenge, Playing now). Chess
  notifications have their own rows and one Settings switch, and links in posts
  to a Games page open its screen. **Keno is left out** of both apps until
  Apple's developer account is an organisation's (Apple takes simulated gambling
  only from one), Keno competitions included, by a build setting (`Platform.keno`), never the server flag.
  **Trivia** (phase 7, also behind the server's `trivia` flag): the rounds live,
  coming up and recently over; a round's screen, which asks the server for each
  change (a question appearing or closing, the host moving on), counts down on
  the server's clock, takes one answer a question (tap a choice, or type), then
  shows the answer, how many got it, the first three with their times, and the
  standings or results. Trivia's four tabs as every game's, with its board and
  Game Night's posts. Hosting (writing rounds, opening questions, accepting
  spellings) stays on the website. The Arbiter's links to a round open it. A
  question's picture, when it has one, shows with the question (the 640 version,
  never sent before the question opens) and again with its answer. Before the
  first question, the round's waiting room: how many are waiting, and up to 12
  faces with names. Going back from the screen leaves it at once.
- **Find your set** (ADRs 0050 to 0055 in the web repository), for members 18
  and over the `findYourSet` flag is on for: a card on the Communities tab,
  **Find your set** in Settings, and a Schools section there with each school,
  its years and who can find you. Finding a school by its name and state, or
  its town, LGA, year or another country, which are folded; adding one, with
  "Is it one of these?" when it may be there already; opening one of those fills
  its form in with what was typed. The forms start on
  **Anyone from this school**. Adding a school opens its page on the set you are
  in and the way into its circle. A school's page: its names and place, a line
  with your years and who can find you, whose **Change** opens **Your years
  here** (saving goes back to the school's page; Remove is there too), Who's
  here (your set, and around your years, each person with Follow and "I don't
  know this person", which Undo takes back), the whole lists as you scroll, and
  About this school. A follow from someone in your set says so under "followed
  you". Correcting the list, as on the website: History, where members answer
  Yes or No, Withdraw and Undo; Suggest a change; Same school as another?; This
  isn't my school after a merge; and Report this school. Site moderators also get
  Lock, Unlock and Undo now. Country names come from the phone, in English as on
  the website, and links to `/schools` pages open their screens. Who is who (ADR
  0051): on **Your years here**, "How people there knew you" takes the name you
  went by and your class or house (or course); both show as "At school: …" in that
  school's lists and in Settings. Circles (ADR 0053): a private place for each
  school's set and one for all its years. **Your circles** in Settings and Find
  your set; a circle's screen with its privacy line, People, a menu with **Show in
  my Following feed** and Leave, Join again after leaving, its posts and a Post
  button. A post in a
  circle carries a lock and the circle's name, has no repost, quote, share or
  pin, and its replies and updates stay in the circle; notifications name the
  circle. Links to `/circles` pages open their screens.
- **Tabs:** each tab keeps its own screens, so the same screen (a circle, a
  school, a profile) can be open in more than one. The tab it was opened from
  stays lit, and Back returns the way you came. The post button stands higher
  when Notifications or Profile is the open tab, clear of the tab bar's curve.
- **Settings:** profile name, bio and photo; deleting the account (with the
  sign-in again the API asks for) or calling it off; links to the rules and
  privacy notice. Changing the email or handle is on the web for now. Under
  Notifications, "Send me weekly highlights" (ADR 0027 in the web repository),
  shown only where the server offers them: its preferences then carry
  `highlights`. Their push arrives like any other and opens its conversation.

## What the backend still needs

1. **Session tokens on staging.** Done in HeyNaija/heynaija#107 (API reads
   `Authorization: Bearer`, signup reads `transient_payload`), waiting to merge.
2. **Links that open the app.** HeyNaija/heynaija#140: the site serves
   `/.well-known/apple-app-site-association` (iOS Universal Links) and
   `/.well-known/assetlinks.json` (Android App Links) for the pages the app has
   a screen for (`apps/web/lib/app-links.ts` there), with Play's signing
   certificate for Android.

## Next in the app

1. More of the Gist room: the web's Connection sheet (route, loss and jitter)
   and microphone settings are not in it yet, and iOS's Now Playing can pause
   a Gist but not leave it (the app has to be opened for that). On a real iPhone, check
   a long silence in the background (release.md, "Gists in the background"):
   if iOS pauses the app while nobody on stage has a microphone on, keep the
   stage's microphones published and muted, or keep the audio engine running
   between speakers.
2. Games: Keno waits for the Apple account. Trivia hosting stays on the website.
3. The ideas board, and continuing a video upload after the app was closed.
4. The stores: [release.md](release.md) has every step, what is in the
   repository (release signing, the Release workflow, privacy manifests) and what
   only the account holders can do. LiveKit's WebRTC library makes the Android
   debug APK about 75 MB with every processor type in it; the Play Store's app
   bundles ship only the one a phone needs (the release bundle is about 44 MB).
   LiveKit's camera and screen-sharing permissions are taken out of the manifest,
   as Gists use neither.

## Decisions still open

- **App IDs.** Android `applicationId` and iOS bundle ID are both
  `ng.heynaija.app`. Once a store listing exists they cannot change.
- **Licence on the App Store.** This repo is AGPL-3.0-or-later, like the main
  one. Apple's terms add restrictions the GPL family forbids, so only the
  copyright holders can ship it there (Signal ships its AGPL iOS app the same
  way). Outside contributions then need a contributor agreement, or a licence
  exception that lets HeyNaija distribute through the App Store. Get advice on
  this before taking outside pull requests.

## Google sign-in

The app asks Google for an ID token whose audience is the web OAuth client
Kratos uses (`567185521629-rk76…`, the same for staging, production and the dev
stack; `Server.kt`). Google issues it only to an app it knows: in the Google
Cloud project that owns that client, **Clients → Create client → Android**, with
package `ng.heynaija.app` and the SHA-1 of the certificate the app is signed
with. One client per certificate:

- each computer's debug certificate (`keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | grep SHA1`);
- the release certificate, and once the app is on Play, Play App Signing's
  certificate (Play Console → Test and release → App integrity).

Without one, Google's sheet opens and then answers with an error, and the app
says Google sign-in did not work. No secret is involved; the Android client has
none.

iOS signs in as its own client, type iOS, bundle ID `ng.heynaija.app`
(`567185521629-68a94t7k…`, `Server.kt`): Google's page in iOS's sign-in sheet,
coming back to the client's reversed ID. Its tokens are for that client, so
Kratos lists it in the Google provider's `additional_id_token_audiences` (the
web repository's compose files). One client serves every build.
