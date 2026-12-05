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

