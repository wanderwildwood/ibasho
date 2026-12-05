# Server changes the app is waiting for (overnight 2026-12-05)

Design notes only: no server code was changed tonight. Each item names the app-side seam that
is already in place, so the server change can land on its own.

## "Where are you now?" asks the others for a fresh place

App side today (slice "home"): the button on the main screen looks again at what the server
already holds (`FamilyRepository.look()`), the same as a pull. It does not reach anyone's phone.
The seam: `again()` in `ui/MainActivity.kt` `People()`; a real ask would call one new
`FamilyRepository.ask()` first, then look again after a short wait.

What the server needs:
- `POST /api/v1/family/ask` from a signed-in account: "send me a fresh place". The server
  records (asker, time) and, for every account that shares with the asker, wakes that phone
  with a push (the same UnifiedPush/embedded-push channel commands already use).
- Rate limit per asker (say once a minute) and per target, so a button held down or a
  stuck app cannot keep phones awake.
- The woken phone takes one fix (the existing Locate path, with its usual timeout), uploads,
  and the existing sharing step seals it for its audience. No new data kinds: the answer is
  just a newer sealed copy.
- Opt-in on the asked side: a phone answers an ask only if its owner shares with the asker
  (already implied: no copy is sealed to anyone else) and has not turned asks off. The pause
  switch also stops asks.
- iPhone/Overland accounts: the bridge cannot wake the iPhone. The ask returns which people
  can be woken, so the app can say plainly "Nina's iPhone sends its own place every few
  minutes" instead of waiting for an answer that will not come.
- Privacy: the server learns that an ask happened (who asked, when), nothing more; it still
  sees no coordinates.

## Named places shared across the family (slice "places")

App side today: places live on each phone only (`Settings.SET_PLACES`, JSON, in the backup
export like any other setting), and "At Home since 8:05 AM" is each phone's own bookkeeping
(`family/PlacesLogic.kt`, `family/PlacesRepository.kt`). So each parent names Home and School on
their own phone, and "since" is only as good as how often that phone looked: two looks more than
90 minutes apart leave "since" unknown ("At Home") rather than guess.

The seam: `PlacesRepository.places` / `save()` / `delete()`. A shared list would be read and
written there; nothing else in the app knows where places come from.

What the server needs:
- A family-wide places list: `GET/PUT /api/v1/family/places`, one blob for the whole server
  (everyone signed in is family). Sealed like a place copy, so the server never sees where Home
  is: each writer seals the list to every member's pinned key (the same `FamilyCrypto.seal` the
  location copies use), with a version number so two parents editing at once do not silently
  overwrite each other (409 on a stale version; the app re-reads and asks).
- Exact "since" and arrive/leave notes come from the person's own phone, not the viewer's:
  once the list is shared, the sharing phone can judge its own fixes against it at upload time
  and put `place` + `since` inside the sealed copy it already sends. Viewers then show that
  instead of their own guess. No new server storage beyond the list; the server still sees no
  coordinates and no place names.
- iPhone/Overland: the bridge seals for the iPhone person, so it would need the list too
  (it holds that account's keys already) to fill `place` + `since`. Without it, viewers keep
  judging the iPhone person's places themselves, as today; nothing breaks.
- The web page could show the place names the same way once it can open the sealed list.

## Arrive and leave notes from the server (slice "notes")

Today the watching phone looks every ~15 min (WorkManager) and judges places itself, so a note
can come up to 15 min late, and only on a phone that runs in the background (DuraSpeed on a
Kompakt). A server path would be quicker and cheaper:

- When a sealed copy for viewer V arrives (`POST /family/locations`, or the Overland bridge
  sealing for the iPhone path), the server sends V a UnifiedPush message with no content (just
  "family copy changed"). The server can't read places or positions, so it can't judge
  arrivals itself, and shouldn't.
- On that push the app runs the same `FamilyNotes.lookAndTell` it runs today (one look, places
  judged on the phone, notes posted). The periodic look becomes a fallback (e.g. every 60 min).
- Rate limit on the server: at most one such push per viewer per owner per 5 min.
- Nothing changes for the Overland/iPhone person, who only uploads. The bridge already seals for
  each viewer, and the push is sent where the sealed copy is stored.
- App seam: `FamilyNotes.lookAndTell(context)` is the one call the push handler needs. A new
  push message kind ("family") would route to it next to the command path.


## Joining from an invite (slice "join")

App side today: "Invite someone" (main screen and Settings) shares one message whose link is
`<server>/whereabouts/join#v=1&s=<server>&t=<registration token>&f=<inviter>` (all of it after
`#`, so a browser never sends the token to the server or its log). The app claims that path on
any https host, and `ibasho://join#…` too (`JoinActivity`, `family/InviteLink.kt`). A pasted
message also works: "Join with an invite" on the welcome screen finds the link in the text.

Why the server is needed: on Android 12 an https link to an unverified host opens in the browser,
not the app (checked on the emulator: `query-activities` lists JoinActivity, `am start` without a
package goes to Chrome). Each household's server has its own address, so the app cannot carry
an assetlinks verification for it. So the browser lands on `/whereabouts/join` on the server.

What the server needs (static, no new API):
- `GET /whereabouts/join` serves a small page (no token in the request: it is in the fragment).
  Its script reads `location.hash`, and offers:
  - Android: one big button "Open in Whereabouts" whose href is `ibasho://join#<same fragment>`,
    plus a line on getting the app (release page / Obtainium) if it is not installed yet, and a
    "Copy this invite" button as the fallback.
  - iPhone (user agent says iPhone/iPad): the Overland part below.
  - Never put the fragment into a request, a log line or a referrer (`Referrer-Policy:
    no-referrer`, no external assets).
- Optional, better: `/.well-known/assetlinks.json` cannot help (the app cannot list every
  household's host), so the page is the way.
- Short-lived invite codes (Life360's last 72 h): today the link carries the server's one
  registration token, which never expires. A server-side `POST /api/v1/invites` (signed in)
  returning a one-use token valid for 3 days, accepted by `createDevice` in place of the
  registration token, would let an invite be withdrawn and stop a forwarded old message working.
  App seam: `InviteActivity` reads the token from `RegistrationTokenRepository`; it would ask
  the server for a fresh code there instead.

## The iPhone person from an invite (Overland)

Overland has a real setup link (checked in its source, SceneDelegate.m):
`overland://setup?url=<endpoint>&token=<bearer>&device_id=<name>` (also `unique_id=yes` and
`header_<Name>=<value>`). The bridge already prints exactly this link from
`fmd-overland register` (seen in the release binary's strings). What is missing is a way for the
person to get it without whoever runs the server at a terminal:

- On the `/whereabouts/join` page, an iPhone sees "Your name" and "Join": the page posts the
  name and the fragment's registration token to a new bridge endpoint
  (`POST /overland/join`, behind the same Caddy as the server). The bridge does what
  `register` does (account with a password it makes and keeps in its config, `share_with: ["*"]`
  as the household default, a new bearer token) and answers with the `overland://setup?...` link,
  which the page shows as a button. One tap in Safari sets Overland up.
- The bridge must reload its config after adding a device (today it is read at start).
- Same name rule as the app: `^[-_a-zA-Z0-9]{1,64}$`; the page turns spaces into "-".
- Until then the invite message says "On an iPhone: install Overland, then ask <inviter> for its
  setup link", and whoever runs the server runs `fmd-overland register` and sends the link it
  prints.

## Pins when an account is made again

Found while testing: deleting an account and joining again under the same name gives it a new
key, and the bridge (like the phones) then says "key changed; not shown" and stops sealing to
it, as designed. Phones have the armed "Trust their new key" button; the bridge has only
"remove their pin" by hand (stop the bridge, edit `<config>.family.json`, start it). A
`fmd-overland trust -config <path> -device <who> -person <name>` command would do it safely.

## The bridge's `["*"]` and accounts made later (join review, 2026-12-05)

The phones no longer seal to an account nobody on them chose: "Everyone here now" ticks the
people present, and a newcomer is asked about first ("Nina is new here. Share your place with
Nina?"). The bridge's `share_with: ["*"]` still means "everyone on the server, accounts made
later included", so an account made by the server operator, a compromised server, or anyone
with the registration token gets the iPhone people's places with no one asked. Suggested:
- `fmd-overland register` writes the names present at that moment instead of `["*"]`, and a new
  `fmd-overland share -config <path> -device <who> -add <name>` adds one later;
- or keep `["*"]` but have the bridge pin-and-wait: a new account is listed in `family` as
  "new: not shared until trusted" until `fmd-overland trust` (already proposed above) is run.
- A `GET /api/v1/registration-token/check` (no account made, rate-limited) would let the Invite
  screen check a typed token before it goes into a message.
