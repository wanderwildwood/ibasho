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
