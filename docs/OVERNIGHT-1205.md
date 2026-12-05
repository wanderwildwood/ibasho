# Overnight 2026-12-05: Family as the main screen

## Choices for David

- Test rig: the debug build trusts a throwaway test CA (debug source set only, through
  `<debug-overrides>`); the alternative was a user-installed CA on the emulator, which needs
  taps in system settings each time the emulator is wiped.

- Main screen kept the launcher's component name `.ui.MainActivity` (now the Family screen) and
  the old command/channel screen became `.ui.ThisPhoneActivity`, so a launcher shortcut to the
  app survives the update; the alternative was a new activity name for the Family screen.
- Where someone is reads "About 1.2 mi from you" / "Close to you" (under 150 m), measured from
  this phone's own last place when that is under 6 hours old, else the rounded coordinates
  ("At 37.387, -122.085"); miles in US/GB/LR/MM, km elsewhere. No reverse geocoding (it would need
  a map service). Alternatives: coordinates always, or a street name from a geocoder.
- "Where are you now?" only looks again at what the server holds (like a pull), with the note
  "Shows the newest place each one has sent." The real ask needs the server
  (docs/SERVER-TODO-1205.md). Alternative: hide the button until the server can ask.
- Ticking "Share my place with Tomas" on a person's screen while sharing is off also turns
  sharing on (for everyone already chosen; a note says so when that list is not empty).
  Alternative: the box disabled until sharing is turned on in Settings.
- The main screen looks again on its own when it comes back after more than a minute (one
  request, no background work). Alternative: only on open, pull and the button.
- Order on the main screen: people whose place this phone can see first, then the rest, each part
  by name. Alternative: plain alphabetical.
- Texts-only phones (no server account, setup guide done) land on a short screen: "This phone
  answers texts ... join your family's server", with "Join a family server" and "Finding this
  phone". Alternative: open straight on Finding this phone, as before.
- Settings is its own screen behind the cog, with a new row "Finding this phone" (second group)
  and the old "Family" row renamed "Sharing my place" (its screen too). The old screen's title is
  "This phone" (the longer name was cut off next to its switch and icons).
- A "This phone needs attention" line closes the list when the old warning triangle would have
  shown, opening the same warnings screen.

- Places (slice places) are kept on this phone only; each phone names its own Home and School.
  Alternative: a family-wide list on the server (needs server work, docs/SERVER-TODO-1205.md).
- "Since" is the time of the first place this phone saw inside, and is left unknown ("At Home")
  on the first look and when two looks are more than 90 minutes apart. Alternatives: always show
  a since (sometimes hours late), or a range ("between 7:40 and 8:05").
- Place sizes are five choices, 100 / 150 (default) / 300 / 500 / 1000 m, shown as feet and
  miles in US English ("Within 490 ft"). Once inside, someone stays inside until the radius plus
  a quarter (at least 50 m) so a fix at the edge does not flip them in and out. Alternative: a
  slider, or no hysteresis.
- A place drawn or moved around someone does not count as them arriving: they are "At School"
  with since unknown and no arrive note. Alternative: count the edit as an arrival.
- Logging out forgets who was where, but keeps the named places. Alternative: forget both.
- On a person's screen the new button is "Name this place" (or "Change Home" when they are at
  Home), opening the editor with their place as the center. A "Places" row was added to Settings
  right under "Sharing my place". Alternative: a Places entry on the main screen too.
- The accuracy line on a person's screen now reads "Accurate to 10 m" (was "Within 10 m"), so it
  does not read like a place's size ("Within 490 ft").
- "Where I am now" waits up to 30 s for a fresh fix (GPS and network together, the first one
  within 50 m wins), then falls back to the newest fix under 30 min old, and says which it used.

- Notes (slice notes) are off until turned on, under Settings → "Arrive and leave notes". On,
  the phone looks at the family about every 15 min with a network (WorkManager's floor).
  Alternative: on by default once a place is named.
- Notes are per person (a tick for each, new people ticked), not per place. Alternative: per
  place, or both.
- Only the background look posts notes. When a screen looks first, the change shows there and
  no note follows. Alternative: notes from every look, even with the app open.
- Going straight from one place to another (Home to School between two looks) gives only
  "Tomas arrived at School", not also "left Home". Alternative: both notes.
- One note per person, replaced by the next ("left School" replaces "arrived at School"), plus
  one battery note per person. Alternative: a note for every change, stacked.
- Notes say "Seen at 8:05 AM", the time of the fix, because a note can come up to 15 min after
  the move. Alternative: no time.
- Low battery: one heads-up when it falls below 15 %. It is armed again only at 20 % or above,
  and never from a fix over 3 h old. It is on whenever notes are on (its own tick).
  Alternative: a different threshold, or warn again at 10 %.
- Notes use their own channel at default importance: they sound or buzz as the phone is set to,
  with no pop-up over the screen. Alternative: low importance, silent.
- Tapping a note opens that person's screen. Alternative: the main screen.
- Steady sharing: "How often" on Sharing my place (shown while sharing is on) offers every 15 /
  30 min / hour. It sets the same interval as the Server screen's upload, which is shared by
  both. Picking one while uploads are off turns them on with GPS + the phone's own fused
  provider, and sends a place at once. Any other interval set there shows as "Now every N min"
  and is left alone. Alternative: a separate family-only pace (two jobs, more battery).
- Move upload: "Also soon after this phone starts moving", only where the phone has a
  significant-motion sensor (or the box is already ticked). One upload per move, at most every
  15 min, none within 5 min of any other upload. Off by default. Alternative: on by default
  where the sensor exists.
- The debug build has a receiver to run the background look once from adb
  (`.family.DebugNotesReceiver`), because WorkManager won't run periodic work early. Debug
  source set only.

- Join (slice join): a new phone joining from an invite ends on "Share my place with everyone
  here", ticked. This reverses the old rule (sharing off, nobody ticked). Alternative: keep it
  unticked, or tick only the person who sent the invite.
- ~~"Everyone here" is a new sharing mode (setting 138): everyone on the server, people who join
  later included.~~ Withdrawn after review (join fixes): **a change to the encryption trust
  model, not only a sharing default.** That mode sealed each phone's place to any account that
  appeared on the server, pinned on first sight, with nobody told: the server operator, a
  compromised server, or anyone holding the registration token (which never expires and now
  travels in every invite and sits on every phone) could add a viewer. That broke
  PLAN-family.md's "the server cannot add a viewer". Now: "Everyone here now" ticks the people
  on the server at that moment (read fresh from the server, refused if it cannot be read), and
  someone who joins later is asked about on the main screen: "Nina is new here. Share your place
  with Nina?" with Share / Not now. Nothing is sealed to them before Share. Old setting 138 is
  read once and turned into ticks for the people then present. Alternatives: the old automatic
  mode (easier, weaker), or keep it but seal only after this phone has seen the account once and
  someone confirmed (same tap, more moving parts).
- The Invite screen no longer has a "share with everyone" tick (it could only ever apply to
  people already here); it says "Your place is not shared with them on its own. When they join,
  your main screen asks whether to share with them. Anyone who has the message can make an
  account here, so send it only to the person you mean." Alternative: keep a tick there for
  "everyone here now".
- Unticking "Everyone here now" on Sharing my place unticks everyone present (it is a select-all
  box now). Alternative: a one-way "Tick everyone here" button with no untick.
- A registration token typed on the Invite screen cannot be checked without making an account,
  so it is kept marked unchecked and stays on show there to be corrected; the joining phone's
  error says "It may have been typed wrong, or the server has a new one". A token is only kept
  as checked once it has made an account. Alternative: a server endpoint to test a token
  (SERVER-TODO).
- The bridge's `share_with: ["*"]` for the iPhone people still includes accounts made later
  (David's decision in PLAN-family.md, server side, not changed tonight). The same weakness
  applies there; a fix is written up in SERVER-TODO-1205.md. Alternative: leave the bridge as is.
- The joining phone makes its own password (five groups of four letters and digits, without
  0/o/1/l/i/s/5/z/2, about 95 bits), keeps it in the encrypted settings, and shows it once, with
  a note that it matters only for the web page or another phone. "Show my password" on
  Settings, Server shows it again (only for phones that made one). Alternative: the person
  types their own password, or never sees it.
- The account name is what the person types, made to fit the server's rule (letters, digits,
  "-" and "_"): "Ada Whitlock" becomes "Ada-Whitlock", accents are dropped, and the screen says
  "The others will see: Ada-Whitlock" before Join. Alternative: refuse anything but one word.
- The registration token is now kept on the phone (encrypted settings, one per server, never
  exported), so any phone in the family can invite, as in Life360. Upstream kept none.
  Alternative: only phones that registered with a typed token can invite.
- The invite carries the server's one registration token, which never expires (no server change
  tonight). Short-lived invite codes are designed in SERVER-TODO-1205.md.
- The server's privacy note is a "Read the privacy note" button with "Joining means agreeing to
  this server's privacy note", not the old forced page with Accept. Alternative: the old page
  before Join (one more screen, and it needs the WebView).
- Permissions in the wizard, one page each, skipped when already granted: location all the
  time, notifications, battery (unoptimized and not background-restricted), "remove permissions
  if unused" off, and DuraSpeed on a Kompakt (shown once, since no app can read that switch).
  Each has "Not now"; nothing is asked again after the wizard. Location refused while sharing
  is on now shows on the main screen ("Your place: sharing is on, but this phone may not use its
  location ...", and "This phone needs attention", whose screen lists Location with Grant;
  hunt round 1). Alternative: leave out the unused-app page.
- A joined phone shares every 30 min (the "How often" choice from slice notes), and turns the
  server connectivity check on at 12 h (it already talks to the server every half hour, so the
  check costs no privacy). Without that, a freshly joined phone showed "This phone needs
  attention" at once. Alternative: 15 min / 1 h; leave the check off.
- An invite link opened on a phone that is already in a family shows "This phone is already in
  a family" and changes nothing. Alternative: offer to leave and join the new one.
- The welcome screen now leads with "Join with an invite"; the old "Get started" is renamed
  "Set up without an invite" and opens the old setup guide unchanged.
- The invite's link path is `/whereabouts/join` on the server's own address, claimed on any
  host (narrowed by the path), plus `ibasho://join`. Alternative: a fixed host of David's
  (would tie every household to one domain).

- Style sweep: Access control's three lists now sit under StoneTabs (copied whole from
  shared-stonetabs into ui/theme, its test beside it) with no pager, so a sideways swipe no
  longer slides the page; tabs change by press only. The icons above the tab labels are gone.
  Alternative: keep MMD's tab row with icons.
- Style sweep: the info icon on "This phone" is gone; About is reached only from the main
  screen's info icon. Alternative: keep a second door to About there.
- Style sweep: the Settings row "Language" is now "Language and dark mode" (the screen held
  both), its rows plain settings rows (label, value beneath, whole row pressed; no pencil icon,
  no bold). Alternative: two Settings rows, "Language" and "Dark mode".
- Style sweep: inherited FindMyDevice wording made plain across about 50 strings ("device" to
  "phone", "executed" to "ran", "Toggle" to "Turn ... on or off", no "!" or "Please"), including
  some texts a command sends back by SMS ("The phone should now be ringing."). Command words and
  keywords are unchanged. Alternative: leave the SMS replies as upstream had them.
- Style sweep: a person's accuracy line follows the place-size units ("Accurate to 30 ft" in
  the US), and their bare coordinates show only once. Alternative: meters everywhere.

- Asking (slice asking): "Where are you now?" on the main screen asks every person the server
  says can be asked (`askState` "can"), one request each, and marks the rest: "Updates on its
  own" (an iPhone through the bridge, or a phone with no push), "Asking is off". With nobody
  askable, or an older server, it looks again as before. Alternative: ask only from a
  person's own screen.
- After asking, the screen looks again at 15, 30, 50, 80 and 120 s after the press, stopping
  as soon as everyone asked has a newer place; only while that screen is open. Each line ("Asked.
  Waiting for a fresh place.", "Sent a fresh place.", "Asked, but no fresh place came yet.",
  "Asked a moment ago. Try again in 88 s.") lasts ten minutes, "Sent a fresh place" three.
  Alternative: one look after a minute, or a background check that notifies.
- A place sent under a minute before the ask counts as the answer: the asked phone re-sends
  that place instead of looking again (next item), so the asker reads "Sent a fresh place".
- On the asked phone: one locate per burst. An ask while an ask's locate is under way (up to
  2 min) rides on it; if the server took a place in the last minute, that place is sealed and
  sent again at once, no locate. The locate is the regular upload's (its sources), and the
  normal sharing step after it marks the asks answered. Asks from someone this phone no
  longer ticks are marked done unanswered. Alternative: a locate per ask (more battery).
- The asked phone shows "Ana asked where you are / This phone sends its place to the people you
  share with." on its own channel "Asked where you are", low importance (shown, never sounds,
  no badge), one note replaced by the next, tap opens the main screen. Alternative: no note,
  or a line on the main screen instead.
- The switch "Let family ask where I am" sits on Sharing my place (the Settings screen for
  sharing), shown while sharing is on, on by default as on the server. The server's value wins:
  each look copies it to the phone, and ticking it changes the server first. With it off the
  phone also ignores pushes for asks. Alternative: a row on the Settings list itself.
- The app also looks for waiting asks each time it opens (a push that went astray is then
  answered late rather than never). Alternative: pushes only.
- A person's screen has "Ask where Tomas is now" (with "Their phone looks once and sends its
  place to everyone it shares with."), or the line "Updates on its own" / "Tomas has turned
  asking off" in its place.
- Right after joining, "Not sharing with you" reads "No place sent to you yet" (on a person's
  screen: "... It comes with their phone's next update.") for the first 24 hours after this
  phone first noted who was here. Phones that joined before this change keep the old words.
  Alternative: always the gentler words, or a time limit other than a day.
- Join permission pages: "Allow" (or "Open settings") is now the dark button and "Not now" the
  light one beneath; once granted the page shows only a dark "Next".
- README and PRIVACY.md describe family sharing, joining, places, notes and asking. The
  shared-about privacy section was left as it is (it is a shared copy). The README's
  screenshots are still the old ones.
- apps.tsv not touched: the `stonetabs` flag for Whereabouts is still to be added there (rounds-check
  warns only).

- Hunt round 1 (fixes, 12-05 early morning):
  - Back on the join's "You are in" page stays on the page (its one way on is Next).
    Alternative: Back goes on to the next page, or leaves to the family as before.
  - A join left before its last page (Home, the app stopped, or the screen closed while
    "Joining..." ran) leaves "Joining is not finished: location and sharing are still to set
    up. Tap to go on." as the first row of the main screen; it opens the wizard again at the
    password page. Alternative: pick up at the first permission page (skipping the password),
    or no row.
  - The join itself now runs outside the screen, and the password, protocol and "not finished"
    mark are written before the server call (put back if joining fails), so an account the
    server makes is never left without its password. Back does nothing while "Joining..." shows.
  - A changed key: the person's screen shows "New key" (the one to check) and "Key this phone
    saw first". Nothing showed a phone its own key, so "check with them" could not be done:
    Sharing my place now ends with "This phone's key: ... Someone checking your key compares
    it with this." Alternative: own key on a separate screen.
  - Sharing my place pages whole rows now (no cut row anywhere on it), as settings screens do.
    Alternative: split it into a settings screen and a people screen with the cut row.
  - On/off settings are switches (SwitchMMD): "Share where this phone was last", "Let family
    ask where I am", the move upload, arrive and leave notes on, low-battery heads-up. Choosing
    people ("Everyone here now", each person, the join's "Share my place with everyone here")
    stays tick boxes.
  - "Registration token" everywhere: README and PRIVACY.md said "sign-up code", every app
    string and the server's own config say registration token. Alternative: "sign-up code" in
    all six app strings.
  - Texts, not SMS, in what people read: Access control's "Text passwords" and "Add text
    password", the plain-worded hints there, the "Texts" channel title, "Commands by text still
    work." "SMS" stays only as the name of Android's own SMS permission.
  - Status lines under a name: one phrase has no full stop ("Sent a fresh place"), two
    sentences keep them ("Asked. Waiting for a fresh place."). A line that starts with "just
    now" starts with a capital.
  - Location refused while sharing is on is a setup warning ("This phone needs attention", and
    Location with Grant on that screen) only while sharing is on; Grant opens App info when
    Android no longer shows its dialog (refused twice), for the first step as well as "all the
    time".
  - The move upload does nothing without a network and listens again after the 15-minute gap
    (no queued upload that would run when coverage returns). Alternative: queue it for the
    network.
  - The place editor shows a problem beside what it is about, and a failed Save goes back to
    the name field with the keyboard up (or to "Where").
  - Pressing "Where are you now?" for someone paused or not sharing notes that, so an older
    ask's "Asked, but no fresh place came yet" no longer sits under "Has turned sharing off".

- Hunt round 2 (12-05, about 05:25):
  - A phone with sharing on that has never sent a place sends one at once when location is
    allowed and whenever the app comes to the front (also when its last upload is over two
    intervals old), at most once in ten minutes. Until the server has taken a first place the
    main screen says "Your place: not sent yet ...". Alternative: wait for the regular upload.
  - Location refused while sharing no longer adds "This phone needs attention" when the "Your
    place" line already says it (both led to the same screen). The row stays for any other
    warning, and when the list has not loaded.
  - Setup warnings now lists Permissions first (Location first among them), then
    Recommendations. A card that is fine has a plain title and text ("Push messages", "Server
    check", "Background use"); the problem title shows only with the problem. The permission
    button says "Allow" everywhere (it said "Grant"). Setup warnings is now a family-path
    screen (the main screen's "Tap to allow it" leads there); it is still the XML screen, not
    PagedColumn, so it has no page arrows.
  - Approximate location counts as not allowed (places and distances need precise); the join
    page says "Allowed, but only roughly" and its button opens the app's settings page.
  - Logging out of a phone that made its own password shows the password first ("Write down
    your password first", Log out / Cancel). A phone whose person typed their password logs
    out as before.
  - The server login page's intro now starts with the family and points to "Join with an
    invite"; the same text shows when it is opened from Settings. Alternative: a family text
    only when opened from the main screen.
  - A backup leaves out where each person was last judged to be, recent askers and two more
    short-lived values. It still carries whom this phone shares with, the people it has seen
    and the keys it pinned (SET_FAMILY_AUDIENCE, _KNOWN, _PINS): restoring onto the same
    account keeps those choices and the key check. Alternative: leave those out too (a restored
    phone would pin keys again on its first look, unchecked).
  - Server: answered ask notes are removed ten minutes after the ask, like waiting ones (each
    ask call sweeps every expired note, and the server sweeps once a minute); pausing removes
    answered notes too. The rate limits are unchanged.

- Hunt round 3 (12-05, about 06:10):
  - The server's privacy policy dialog shows the page at half the screen's height (the page
    scrolls inside it). Accept comes on only once the page has loaded into a view with room.
    Alternative: a full-screen page with Accept at its foot.
  - "Type the coordinates" opens the field at the top of the page with the keyboard up and
    focus in it; after "Use these" the page goes back to "Where", which shows what was typed.
    Alternative: a small dialog for the coordinates.
  - Main screen: "Your place: ... nothing is sent. Tap to allow it." (location refused while
    sharing) and "This phone needs attention" now come first (under an unfinished join, above
    newcomers). Every other "Your place" line, "no one is chosen yet" included, stays at the
    end. Alternative: also move "no one is chosen yet" up.
  - Join's last page with location not allowed: the box stays ticked, the text says nothing is
    sent until location is allowed, and "Allow location" opens the location page again, whose
    Next and Back come straight back to the last page. Alternative: untick the box until
    location is allowed.
  - An ask that has gone out runs to its end even when its screen is left, and is recorded as
    the server answered it; ask-everyone stops sending once its screen has gone. Alternative:
    drop the result of an ask whose screen was left (the line then shows nothing).
  - "Joined" (the gentler "No place sent to you yet" for a day) is stamped when this phone makes
    its account, by the join wizard or Register. Logging in to an existing account and phones
    updated from 0.1.57 keep the plain words. Alternative: stamp on login too.
  - Whole-row pages for every XML screen on PagingScrollView (Setup warnings, Server, the
    register/login dialogs, Access control's dialogs and the rest), not only Setup warnings,
    as STYLE.md asks of settings and dialogs: e.g. Server's page 1 no longer shows half a
    "Delete account" button. The hidden row is still listed to accessibility services (and
    uiautomator), only not drawn or pressable. Alternative: only on Setup warnings.
  - A person whose key has changed is not offered "Ask where ... is now" at all (and is skipped
    by ask-everyone); it comes back after Trust. Alternative: a line "Trust their key to ask".

- Hunt round 4 (12-05, about 07:20):
  - Turning the connection off under Finding this phone now also pauses family sharing on the
    server, as the sharing switch does: the people this phone shares with read "paused" and an
    ask gets "this person has paused sharing" instead of waiting for nothing; the copies on the
    server go, as with any pause. On again lifts the pause and sends the last place at once.
    Alternative: leave the server as it is and only say it on this phone.
  - With the connection off, "Your place" says so first on the main screen and on Sharing my
    place, and a tap opens Finding this phone (its switch is in the title bar). Alternative: a
    "Turn it on" button right there.
  - Ringing when lost is an optional page in the join wizard (after the battery pages, before
    sharing), skipped when both are already allowed. No line on the main screen while ringing
    is not allowed. About now says "a ring once you allow it, a lock if you turn it on".
    Alternative: a quiet "Ring when lost: not allowed yet" line under Settings.
  - Ticks the server could not take (no network, say) are put back, and the screen says the
    change failed. Alternative: keep the tick and send it with the next upload.
  - A join that got no answer logs in with its own password (at once, then after 3 and 10
    seconds). Still nothing: the password is kept (encrypted, with the server and name), and
    joining again with the same name logs in to that account if it was made. Alternative:
    throw it away as before and tell the person to pick another name.
  - The family key is the "sharing key" everywhere; the Server screen's is the "account key".
  - The Server screen's protocol v2 section shows only where the move can be made (an old v1
    account on a 0.17 server); its wording is unchanged for that case.
  - The move upload ("soon after this phone starts moving") stops listening while Share my place
    is off. The regular upload under Finding this phone is left as it is. Alternative: also stop
    the regular upload when sharing is off.
- Hunt round 5:
  - Logging out (or deleting the account, or a lost login) takes the family notes out of the
    shade: arrive, leave, battery and "asked where you are". Alternative: leave them and have a
    tap open the main screen only.
  - Arrive and leave notes stay switched on across a log-out and start again with the next
    account (join or log in). Alternative: switch them off at log-out.
  - The asked phone answers whatever asks the server hands it; it no longer checks its own copy
    of "Let family ask" first (the server already hands out none while it is off).
  - This phone keeps two tabs, Commands and Channels; its Settings tab (the Settings list again,
    under a second cog) is gone. Settings' "Commands" row is now "Command settings" (command
    word, ring sound, lock message), so it is not taken for the Commands tab. Alternative names:
    "Command word and ring".
  - The connection switch on This phone reads "Connection" beside it. When the setup warning
    triangle shows too, the word is left out (the three did not fit beside the title, which was
    cut to "This p..."); the switch keeps its spoken name. The connection-off lines now say
    "Tap to open This phone, then turn on the Connection switch at the top." Alternative: a tap
    on the line turns the connection on at once.
- Hunt round 6:
  - The PagedColumn fix (a row taller than the page, brought under the list's top padding by a
    turn, now opens its page) is made in the shared copy, but on a branch only:
    `tall-row-pad-1205` in worktree `/opt/projects/.wt/shared-pagedcolumn-tallpad-1205` (commit
    fe78179), copied into this app with its `copy.sh`. shared-pagedcolumn's main and the other
    apps are untouched. Rolling it out (merge to main, a round in rounds.json, `copy.sh` in every
    app) is yours to say. Every PagedColumn with top padding and a row taller than a page has the
    same blank-page bug today. Alternative: keep it to Whereabouts.
  - This phone's own fix still counts for distances when its time is up to 2 minutes ahead of
    the phone's clock (fix time against a drifting clock). A fix further ahead is still ignored.
  - Joining: a server error (5xx), 408, 423 or 429 to a join counts as "no sure answer", the same
    as no answer. The phone keeps its password and logs in to check. Only 400, 401, 403 and 404
    (and other 4xx) drop it. The server's own register, which can make the account and then
    answer 500, is left as upstream has it. The app now copes with that.
  - With no regular upload and asking off (or no push), Sharing my place reads "Now this phone
    does not send its place to the family. Choose how often above."
- Hunt round 7:
  - Turning sharing on (the switch on Sharing my place, or ticking someone on their screen, which
    turns it on too) while the regular upload is off starts the upload every 30 minutes and sends
    a place at once, as a join does. A pace already in force is kept. Alternative: send one place
    only and leave the regular upload off ("only when asked").
  - With the regular upload off, "only when asked" shows only once this phone has sent a place
    (until then nobody can ask it). With nothing sent and nothing set to send, the main screen's
    first line reads "Your place: not sent. This phone is set not to send it on its own. Tap to
    choose how often." and opens Sharing my place.
  - Joining with the regular upload already on at another pace still sets it to every 30 minutes,
    as before.
  - A phone updated from 0.1.57 with the connection already off tells the server it is paused on
    its first start (once per install). Alternative: wait until the person flips a switch.
  - The push warning has no "More information" link any more (upstream's page is about separate
    push apps). Its button reads "Set up push" and opens the Server screen, as Register did.
  - An account from before family sharing (protocol v1) gets "Upgrade account", which opens the
    move wizard at once, beside "Server settings". On a server older than 0.17 the wizard fails at
    its first step with an error (the Server screen hides its section there). The wizard's own
    wording ("protocol v2", "More information" to upstream's blog) is unchanged: that is the
    separate, earlier finding about the move section.

## Slice: test rig

What changed: a throwaway server + Overland bridge on the build box (release
v0.17.0-ibasho.4 binaries, sums checked, fake people Ada, Tomas, Nina in Mountain View), and
one app commit: debug builds trust the rig's CA (`app/src/debug/res/raw/fm1205_rig_ca.pem`,
`app/src/debug/res/xml/network_security_config.xml`). Release builds unchanged.

How verified: the debug build on the emulator read the rig server's version over HTTPS,
registered Ada through the app's own register dialog, and Settings → Family showed Tomas
(posted through the Overland bridge, the iPhone path) and Nina as "Shares with you. Last
place just now" with their batteries. rounds-check passes on the worktree.

Left / noticed for later slices:
- The register dialog's Registration token field sits on a second page of the dialog with no
  page arrows; only a long slow swipe reaches it, and Enter from the password goes to Cancel.
  Someone joining a token-protected family server could easily miss it. Worth fixing in the
  easy-join work (one page, or the token folded into a join link).
- Ada is not sharing yet (box unticked), so nobody sees her; later slices can tick it.

## Slice: home

What changed: Family is the main screen. The launcher's `.ui.MainActivity` is now a Compose
screen (TopAppBarMMD "Whereabouts", info + cog): a PagedColumn content list (showCutRow, dotted
rules from Feeds' DottedRule.kt, copied whole into `ui/DottedRule.kt`), one entry a person (bold
name, where, "N min ago · battery N%", or the old not-sharing / paused / not set up / key changed
states), then "Your place: shared with ..." (opens Sharing my place), and a fixed "Where are you
now?" button with a one-line note. Pull to refresh. Tapping a person opens `PersonActivity`
(distance, age and battery, rounded coordinates, accuracy, Open in a map, "Share my place with
<name>", key change + armed trust, fingerprint). Settings moved to its own `SettingsActivity` with
a "Finding this phone" row that opens the old screen (`ThisPhoneActivity`, renamed from
MainActivity.java, whose own Settings tab leaves that row out). The checks the old first screen
made on open (crash screen, setup-guide done, server version, waiting commands, push warning)
moved to the new MainActivity. No account: a Welcome screen with "Get started" into the existing
setup guide; texts-only phones get a short join/Finding-this-phone screen. The debug-only mock
(FamilyMainMockActivity, never committed) is gone. `FamilyRepository` keeps the last look in
memory (`lastLook`, cleared on log-out) so the person screen opens without a second request.
Pure logic in `family/HomeLogic.kt` (distance, units, order, "Ada, Tomas and Nina", the Your
place line) with `HomeLogicTest` (9 tests); SettingsOrderTest updated. Server design note for the
real ask: docs/SERVER-TODO-1205.md.

How verified: assembleDebug + testDebugUnitTest on koeda (all pass), installed on emulator-5644.
With the rig: Tomas and Nina (Overland path) show on the main screen; after a fix for Ada (geo fix
+ in-app "fmd locate") the lines read "About 0.6 mi from you"; moving Tomas with rig-move.sh then
pressing "Where are you now?" showed "Close to you, just now, battery 72%"; moving Nina then pulling
down showed her new place. On Tomas's screen ticking "Share my place with Tomas" turned sharing on,
and `fmd-overland family -device Tomas` decrypted Ada's place while Nina's side still said "not
sharing with this account"; the main screen then read "Your place: shared with Tomas". Welcome and
texts-only screens checked in a throwaway emulator user (removed afterwards; Ada's data untouched).
Shots: shots/home-*.png (main, where-now, pull, person, person-shared, main-shared,
sharing-my-place, settings, this-phone, this-phone-settings, about, welcome, welcome-guide,
texts-only-step, texts-only).

Left:
- The ask itself (server push) per SERVER-TODO-1205.md; the button only looks again until then.
- The setup guide behind "Get started" is still find-my-phone first ("Texts only" / "Texts and a
  server"); slice "join" should lead with joining the family.
- About's text still says "the people who share with you appear on one map" (the web page);
  worth rewording for the new main screen (shared-about's text is the app's own string, check).
- Sharing my place (the old Family screen) still lists everyone with places too; it could shrink
  to the switch and the ticks now that the main screen shows places.
- Notifications still open the main screen by default (they used to open the command screen
  under the same class name); unchanged behavior for anyone tapping them is "the app opens".
- Ada now shares with Tomas on the rig (later slices can rely on that).


## Slice: places

What changed: named places, Life360 style, kept on this phone. Settings has a new "Places" row
(under Sharing my place) opening `ui/places/PlacesActivity` (content list, dotted rules, cut row:
each place with its size and "Tomas is here"; "Add a place" fixed below with "Places are kept on
this phone only."). `PlaceEditActivity` adds or changes one: name, center from "Where I am now"
(`OneFix`: one fix, listeners removed straight after, no background work), "Where <person> is"
for each person whose place this phone can see, or "Type the coordinates" as a fallback (bad
input says how to write them); size as five radio rows with a short note; Save; armed "Delete
this place — tap again" last. A person's screen has "Name this place" (editor opens on their
place) or "Change Home" when they are inside one, and shows "At Home since 1:21 AM" on top. The
main screen shows "At Home" / "At School since 8:05 AM" / "since yesterday, 6:10 PM" in place of
the distance when the person is inside a place. Bookkeeping runs in `FamilyRepository.look()`
(every look, whichever screen asked) through `PlacesRepository.observe()`, which also returns
arrive/leave changes (`FamilyRepository.lastChanges`) for the notes slice to use. Storage:
`Settings.SET_PLACES` (130) and `SET_PLACE_PRESENCE` (131), JSON; NamedPlace/Presence are @Keep
for R8. Pure logic in `family/PlacesLogic.kt` (inside/outside with hysteresis, nearest center on
overlap, since with the 90-minute rule, rejudging after an edit, today/yesterday on the phone's
calendar with java.util.Calendar because minSdk is 24, sizes in ft/mi or m/km, coordinate
parsing, names) with `PlacesLogicTest` (15 tests). Server design for shared places and exact
since: docs/SERVER-TODO-1205.md.

How verified: assembleDebug + testDebugUnitTest on koeda (all pass, 15 new), installed on
emulator-5644, end to end with the rig (Tomas and Nina both on the Overland path). Moved Tomas to
the school stop, named "School" from his screen (main: "At School", since unknown as the place
was drawn around him); set the emulator's GPS and added "Home" with "Where I am now" (fresh fix
used); moved Tomas out (main showed coordinates), then into Home ("At Home since 1:20 AM"), then
180 m north (still Home: hysteresis), force-stopped and reopened (since kept), 260 m north (left),
back in ("since 1:21 AM"); moved Nina into School after a 24-minute gap ("At School since 1:23
AM"). Added "Library" by typed coordinates (and a bad entry first), then deleted it with the armed
button (Back disarms it). Shots: shots/places-*.png (settings, empty, edit-from-person,
edit-size, person-at-school, main-at-school, list-one, edit-finding, edit-me, edit-typed-bad,
edit-typed, list-two, main-left, main-at-home, main-edge-after-restart, main-back-home,
person-at-home, edit-existing, delete-armed, list-after-delete, main-two-places).

Left:
- The editor is three pages on the Kompakt (name and where; size; save and delete). It works, but
  a shorter form (sizes as one row that cycles, or Save at the top) might suit e-ink better.
- Shared places and exact since need the server (SERVER-TODO-1205.md).
- Arrive/leave notes: `FamilyRepository.lastChanges` holds what the last look found; nothing shows
  or notifies yet (slice notes). Since only updates when this phone looks, notes for a phone that
  is not looking need either a periodic look (WorkManager, mind DuraSpeed) or the server path.
- Rig state now: places Home (37.3952,-122.0905, 150 m) and School (37.3874,-122.0846, 150 m) on
  the emulator; Tomas at 37.3955,-122.0903 (Home), Nina at 37.3876,-122.0848 (School); the
  emulator's GPS is set to 37.3952,-122.0905.

## Slice: notes

What changed:
- **Viewer side, arrive and leave notes.** New Settings row "Arrive and leave notes" under Places
  (`ui/family/NotesActivity`, a settings page: whole rows, no lines). It has:
  - the main tick, with a one-line note saying how often it looks;
  - "Also when a battery runs low" ("Below 15%, once each time it drops");
  - "About whom", a tick for each person whose place this phone can see;
  - "No places named yet" + "Name a place" when there are none;
  - on a Kompakt (DuraSpeed present), a line saying notes need Whereabouts switched on in
    DuraSpeed, with the existing "Open DuraSpeed" button.
- `workers/FamilyNotesWorker`: a unique periodic job, 15 min, needs a network, KEEP. It is
  scheduled by `family/FamilyNotes.sync()` from the app start (`restartServices`), the main tick
  and logging out. It does one `FamilyRepository.lookWithChanges()` (the look and its place
  changes under one lock, so a screen looking at the same moment can't take the changes).
  Then `NotesLogic` turns them into notes, which are posted on a new channel "Arrive and leave
  notes" (`Notifications.CHANNEL_FAMILY_NOTES` = 51). The notes read:
  - "Tomas arrived at School" / "Seen at 1:37 AM"
  - "Tomas left School"
  - "Tomas's battery is at 9%" / "Last at School, 10 min ago" or "Last seen just now"
- No retry on failure: the next look is at most 15 min off. Paused connection or no account:
  cancelled.
- **Owner side, steady sharing.** On Sharing my place, while sharing is on, a bold "How often"
  with three radio rows, the "Now ..." line when none applies, and a battery note
  (`family/SteadySharing.setEvery`).
- The move upload (`SteadySharing`) uses `Sensor.TYPE_SIGNIFICANT_MOTION`, a one-shot trigger.
  When it fires, `SteadyLogic.onMotion` decides between uploading once now
  (`ServerLocationUploadService.enqueueUpload`, factored out of the job, same silent "Regular
  Background Upload" path, so family copies follow as usual) and waiting. Either way a one-time
  `RearmWorker` listens again after the gap. Armed again on each app start. It turns off with
  the regular upload's sources (FMDServerActivity) and on log-out.
- Settings 132–137 (notes on, battery, muted, warned, motion on, last motion upload). Log-out
  clears muted and warned.
- Pure logic in `family/NotesLogic.kt` (`NotesLogic`, `SteadyLogic`), with `NotesLogicTest`
  (8 tests). They cover: an edge walk giving exactly one arrive and one leave, no note on the
  first look, muted people and deleted places, battery once per drop with re-arm at 20 %, old
  and unknown levels, battery over a whole look, the pace choices, and the move rate limit
  including a clock set back. `SettingsOrderTest` is updated.

Battery cost, plainly:
- **Watching phone.** One small HTTPS request about every 15 min while notes are on. Android
  batches it into its maintenance windows when the phone is idle, so in deep sleep it can be
  later. There is no fix and no GPS on this side.
- **Sharing phone.** The cost is GPS: one locate per upload, up to the locate's own time limit
  when indoors. Every 15 min is four locates an hour against one at the default hour. That is
  plausibly a noticeable share of a Kompakt's day (not measured), so 60 stays the default and
  the choice says "uses more battery".
- **Move upload.** The sensor itself costs next to nothing (the sensor hub watches it). Each
  move costs one locate, and there are at most 4 an hour on top of the pace.
- **DuraSpeed.** On a Kompakt the watcher's look and the move listener both need Whereabouts
  switched on in DuraSpeed, the same as the regular upload. The move listener only works while
  the app's process is alive. The built-in push connection's foreground service keeps it alive,
  but with another push app and DuraSpeed off it will not fire.

How verified:
- testDebugUnitTest on koeda: all pass, 8 new. assembleDebug, signed, installed on
  emulator-5644.
- End to end with the rig. Turned notes on (the periodic job ran at once: 0 changes).
- Moved Tomas Home → School and ran the look: "Tomas arrived at School / Seen at 1:37 AM".
- Moved him 400 m north with battery 9: "Tomas left School" and "Tomas's battery is at 9% / Last
  seen just now".
- Moved him into Home at 12 %: "arrived at Home", no second battery note.
- Moved Nina out of School: "Nina left School". Unticked Nina and moved her back in: the look
  logged 1 change, 0 notes.
- Tapping a note (in the expanded group) opens Tomas's screen.
- "Every 30 min" on Sharing my place (uploads were off on Ada): upload job 108 started at once
  ("fmd locate fused gps"), "Shared the last place with 1 of 1 chosen", next run at +30 min. The
  emulator has no significant-motion sensor, and the move row is not shown.
- The jobscheduler hook (`cmd jobscheduler run -f`) does not work for this: WorkManager delays
  periodic work run early, hence the debug receiver.
- Shots in shots/notes-*.png:
  - settings-off, settings-on, settings-row, settings-nina-off
  - arrived, left-battery, tap-opens-person
  - steady-off, steady-30, steady-page2

Left:
- The move upload is not tested on a device: the emulator has no such sensor and phones are off
  limits. Only its logic is unit-tested. Whether the Kompakt has the sensor
  (`dumpsys sensorservice | grep -i significant`) is worth a look when David tests. If it does
  not, the row stays hidden there.
- Notes are only as quick as the 15-min look. Real "the moment it happens" notes, and notes for
  places the whole family shares, need the server (SERVER-TODO-1205.md, "Arrive and leave
  notes from the server").
- "No places named yet" was not screenshotted (the emulator has places).
- The share text above "How often" still says "Each time this phone uploads its place", which
  is true but leans on the line under the choices when uploads are off.
- Rig/emulator state now:
  - Tomas is at Home (37.3954,-122.0904), battery 12 %, already warned.
  - Nina is at School (37.3876,-122.0848).
  - On the emulator, Ada uploads every 30 min (fused + gps), and notes are on for both, battery
    included.


## Slice: join

What changed:
- **Invite someone** (a line on the main screen under "Your place", and a Settings row under
  Server, shown only with an account): one message through the share sheet. It says who invites,
  has the link, a line for when the link opens in the browser ("copy this whole message, open
  Whereabouts and choose Join with an invite"), and a line for an iPhone (install Overland, ask
  for its setup link). The screen asks once for the registration token on a phone that never
  had it, and has "Share my place with everyone here, also people who join later", so the new
  person sees the inviter at once. Its last part explains the iPhone path.
  (`ui/join/InviteActivity.kt`)
- **The link**: `<server>/whereabouts/join#v=1&s=…&t=…&f=…`, everything after `#`, and the
  same on `ibasho://join#…`. Parsing finds the link inside a whole pasted message.
  (`family/InviteLink.kt`, 9 tests)
- **Join wizard** (`ui/join/JoinActivity.kt`), opened by the link or from "Join with an invite"
  on the welcome screen (and on the texts-only screen):
  - paste step (only without a link): "Paste what I copied" reads the clipboard;
  - name: "Join Ada's family", the server's address, the name field, "The others will see:
    Ada-Whitlock" when the name had to change, the privacy-note line and button. Errors say what
    to do: the name is taken (400), the invite no longer works (401), the server cannot be
    reached;
  - password: made on the phone, shown once, kept;
  - location (one tap asks, a second asks for "all the time" and Android opens its page),
    notifications, battery, unused-app permissions, DuraSpeed on a Kompakt: one page each,
    skipped when already fine, detected on return;
  - "Your place": "Share my place with everyone here", ticked; Done turns on sharing with
    everyone at every 30 min and lands on the family with nothing behind it.
  - Back walks back through the permission pages; on the password page it stays (hunt round 1;
    it used to go to the family and skip the permissions and sharing).
  - The account is made through the existing `FmdServerApiV2Repository.register`; afterwards the
    same things the server screen does (protocol, connectivity time, built-in push), without its
    nudge notification.
- **Sharing my place** has "Everyone here, also people who join later" under the main tick.
  The main screen says "Your place: shared with everyone here".
- **Settings, Server**: "Show my password" for a phone that made its own; changing the password
  keeps the kept one in step.
- `RegistrationTokenRepository` was a no-op; it now keeps tokens (encrypted settings).
- Server notes in SERVER-TODO-1205.md: the browser page at `/whereabouts/join`, short-lived
  invite codes, the iPhone joining through the bridge (Overland's real `overland://setup` link,
  which the bridge's `register` already prints), and a bridge "trust" command.

How it was checked:
- testDebugUnitTest on koeda: 282 tests, all pass (InviteLinkTest 9 new; FamilyLogicTest,
  HomeLogicTest and SettingsOrderTest extended).
- End to end on emulator-5644 against the rig, twice from cleared app data:
  - Ada's old phone: Invite someone, token typed once, everyone ticked, the share sheet showed
    "Ada invites you…", Copy.
  - Cleared data, welcome, Join with an invite, Paste what I copied: "Join Ada's family". "Ada"
    gave the name-taken message; "Ada Whitlock" joined as Ada-Whitlock. Password shown; location
    while-in-use then all the time, each seen on return; notifications skipped (already on);
    battery allowed through Android's dialog; Done.
  - The bridge's `family` command for Tomas and for Nina showed Ada-Whitlock's place (37.3952,
    -122.0905) about 30 s later. After one Overland point each, the emulator's main screen
    showed Nina and Tomas with places.
  - The https link without a package opens Chrome on Android 12, as expected (see
    SERVER-TODO); `ibasho://join#…` opens the wizard with everything filled in. A link on a
    joined phone shows "already in a family".
  - Second run (account deleted through Settings, Server, then joined again from the link):
    notifications turned off beforehand showed their page and "Allowed" on return; the
    unused-app page and its Android page; "The others will see: Ada-Whitlock". No "needs
    attention" line afterwards.
  - Sharing my place: unticking one person turned "everyone" off and left the others ticked.
- Shots in shots/join-*.png (0-welcome through 11b-show-password, invite-*).

Left:
- The https link opens the browser on Android 12 until the server serves `/whereabouts/join`
  (SERVER-TODO). Tonight the working paths are the pasted message and `ibasho://`. Signal and
  most messengers only make https links tappable, so in practice it is "copy the message, open
  Whereabouts, Join with an invite, Paste" until then.
- The iPhone person still needs whoever runs the server to run `fmd-overland register` and send
  the link it prints; the self-serve page is in SERVER-TODO.
- After joining, the Overland people show "Not sharing with you" until their next point (the
  bridge seals for a new account on its next batch); a real iPhone posts within minutes.
- Re-making an account under the same name trips the bridge's pin ("key changed"); on the rig I
  removed Ada-Whitlock's pin from `bridge.json.family.json` with the bridge stopped.
- The unused-app page's wording was corrected to Android 12's "Remove permissions and free up
  space" after its screenshot; the shot shows the earlier wording.
- On pages with a text field, after the keyboard closes the list can stay turned to where the
  keyboard put it (first line cut at the top). It works; it looks untidy.
- The Settings list is built when the screen opens, so after deleting the account there the
  Invite row stays until Settings is opened again (the Invite screen then says it needs a family).
- DuraSpeed and the Kompakt-specific battery path are untested (no Kompakt; the emulator has no
  DuraSpeed).
- Rig/emulator state now: the emulator is Ada-Whitlock (shares with everyone, every 30 min), and
  its places and notes from earlier slices are gone (app data was cleared). The old "Ada"
  account still exists on the rig and shares with Tomas. Tomas is at 37.3955,-122.0904
  (battery 61 %), Nina at 37.3877,-122.0848 (45 %). The bridge pins file has a backup at
  koeda:/tmp/fampins.bak.

## Slice: join, review fixes

What changed:
- **Must-fix, the trust model**: the "everyone, also people who join later" mode is gone (see
  Choices). `FamilyLogic.withEveryone` / `everyoneChosen` / `newcomers` replace `audienceOf`;
  `FamilyRepository.setEveryone` reads who is on the server now (throws, and changes nothing,
  if it cannot), and remembers who this phone has been asked about (setting 139,
  `SET_FAMILY_KNOWN`, cleared on log-out like the other family settings). The first look or
  share on a phone notes everyone already there, so nobody old is asked about. The main screen
  shows "Nina is new here. Share your place with Nina?" with Share and Not now, only while
  sharing is on. The join wizard's last step ticks everyone here now; its text says "When
  someone new joins, you are asked first."
- **Should-fix, lastLook**: `setSharesWithAll`, `setChosen`'s everyone branch and `chosenNow`
  are gone; nothing builds ticks from the in-memory look any more. Ticking keeps the last look's
  rows in step at once. PersonActivity reads the saved ticks.
- **Should-fix, typed token**: see Choices. `RegistrationTokenRepository.set(…, checked)` and
  `isUnchecked`; the joining phone saves the token only after it made an account.
- Nits: the wizard's start step is remembered once (Back on the name page after a paste goes
  back to the paste page); `busy` is plain `remember` on the name and share pages; a failed join
  puts the server address back as it was; the sharing text no longer contradicts the tick
  ("Everyone here now"; "Someone new is never added on their own: the main screen asks first").

How it was checked:
- testDebugUnitTest on koeda: 283 tests, 0 failures (FamilyLogicTest: the old everyone test
  replaced by everyoneHereTicksThosePresentAndNoOneWhoJoinsLater and
  newcomersAreThoseNotYetAskedAbout). assembleDebug, signed on koeda, installed on emulator-5644.
- Against the rig: the emulator (Ada-Whitlock, old setting 138 on) migrated on its first look
  to ticks for Ada, Nina and Tomas ("Your place: shared with everyone here"). Then a new
  Overland account Nina-iPad (`rig.sh add Nina-iPad`, one point): the main screen asked
  "Nina-iPad is new here…", Sharing my place showed "Everyone here now" unticked, and after a
  forced upload the bridge showed Tomas and Nina receiving Ada-Whitlock's place and Nina-iPad
  "not sharing with this account". Share on the question then gave Nina-iPad the place.
- Android joiner, in a throwaway emulator user (removed afterwards): welcome screen re-shot; an
  `ibasho://join` link with a wrong token gave "The server did not take the invite's
  registration token. It may have been typed wrong…"; the right link joined as Tomas-Phone,
  through the unused-app page and "Your place" (new wording) to the family. Back on Ada-Whitlock:
  "Tomas-Phone is new here…"; Not now removed the line and it stayed gone after a fresh look.
- Shots (same names where the screen existed): join-0-welcome, join-5d-unused, join-6-share,
  join-7-family, join-10-sharing-everyone, join-invite-ready, and new join-2d-token-refused,
  join-12-newcomer, join-12b-newcomer-android, join-12c-not-now, join-13-newcomer-shared.
  Removed as out of date: join-invite-everyone, join-10c-after-untick.
- Not checked by hand: Back on the name page after a paste (the code path is now reachable; the
  emulator run started from a link), and an activity recreated mid-join.
- Rig state now: new accounts Nina-iPad (Overland, `["*"]`) and Tomas-Phone (Android, its
  emulator user removed, so it never uploads). Ada-Whitlock shares with Ada, Nina, Nina-iPad and
  Tomas, every 30 min; Tomas-Phone was answered "Not now". `rig.sh add NAME` is new in rig.sh.

Left:
- The bridge still shares the iPhone people with accounts made later (SERVER-TODO).
- A stranger with the token can still make an account and appear as "new here"; a short-lived
  invite code (SERVER-TODO) would close that. The question shows only the name they chose.

## Slice: style

House-style sweep of every screen against STYLE.md. Shots (light, and dark for the changed
screens) in `~/.claude/handoffs/family-main-1205/shots/style-*.png`: `style-before-*` for
every screen before the change, `style-after-*` and `style-after-dark-*` after.

What changed:
- **View screens drew their next page under the navigation bar.** Eight paged view screens
  (Server, Commands, BeaconDB, Troubleshooting, Language, Log in, Crash, Setup warnings) had
  `clipToPadding="false"` on their PagingScrollView, so the first rows of the next page showed
  faintly behind the navigation bar (Delete account, Missing permissions). Now clipped; the
  page size already left that padding out, so paging is unchanged.
- **Logs list had no visible rules.** The line-shaped drawable in a 1 dp view drew nothing; a
  small `ui/common/DottedRuleView.kt` paints the house dotted rule (same measures as
  DottedRule.kt) and the row uses it. The drawable is deleted.
- **Access control:** StoneTabs, no pager, no icons (Choices).
- **No spinner left:** the view loading dialog (log in, delete account) lost its turning
  ProgressBar; the word alone, as the Compose LoadingDialog already did.
- **One info icon:** This phone's About item removed (Choices).
- **Language and dark mode** screen: plain settings rows, title says what it holds (Choices).
- **Person screen:** coordinates no longer shown twice when this phone has no fresh place of
  its own; accuracy in ft/mi in the US (`accuracyText` in PlaceText.kt).
- **About:** the short description now leads with the family ("Shows where your family is, for
  those who share with you, and finds this phone when it is lost ..."); the privacy text says
  "Sharing my place" (was "Family") and that named places stay on this phone.
- **Words:** about 50 inherited strings made plain US English (Choices); Sharing my place's
  note pared from five sentences to three; its empty and needs-account notes point at Invite
  someone and drop "on the current protocol"; Server screen reads "Server address:",
  "Connection: Working".

How it was checked:
- assembleDebug and testDebugUnitTest on koeda: 288 tests, 0 failures (5 new from
  StoneTabsTest). Signed on koeda, installed on emulator-5644, every changed screen shot and
  looked at in light and (via `cmd uimode night yes`, the house DarkMode) dark mode.
- rounds-check.py --dir on the worktree passes at the branch tip (only the warn-level min-look).
- Not shot: dark mode before the change (dark is a whole-window inversion of the light
  drawing, so the light before/after pairs show the same difference).

Left (larger rethinks, not done tonight):
- "This phone" keeps the fork's bottom bar with its own Settings tab, a second door to
  settings beside the cog. Folding it away needs a look at what the tab holds that the cog
  does not.
- The Server screen keeps icon buttons on its rows (open, copy) and filled black buttons; the
  Commands screen's headings are the literal command text ("fmd ring"). Both are upstream
  layouts; a Compose rewrite as settings rows would bring them in line.
- The Language row's value is the system language picker on Android 13+, the app's own list
  before; untouched.
- The setup guide behind "Set up without an invite" still leads with finding the phone.
- README/PRIVACY.md were not updated to the new About wording.
- rounds-check warns "has StoneTabs.kt but no 'stonetabs' flag in apps.tsv": apps.tsv is
  outside this worktree, so the flag for ibasho is left for whoever merges this branch.

## Final check (whole branch)

- Build, unit tests (288, 0 failures) and rounds-check pass at 3215a30e (warnings only: the
  old min-look one and the missing `stonetabs` flag in apps.tsv).
- Emulator data cleared, then the whole flow walked once as a new person against the rig:
  the https invite link opened Chrome (Android 12, as expected until the server serves
  `/whereabouts/join`), so the message's fallback was used: Welcome → "Join with an invite" →
  pasted link → "Join Tomas's family" → name "Ada Reyes" (shown as Ada-Reyes) → password page →
  location all the time → "Share my place with everyone here" → Done → main screen.
  Shots: `~/.claude/handoffs/family-main-1205/shots/final-*.png`, each looked at.
- Right after joining everyone read "Not sharing with you": the iPhone people's places are
  sealed for a new account only when they next send one. After one post each, Tomas and Nina
  showed with distance and battery. Ada-Reyes's own place reached Tomas through the bridge.
- Named Home from Tomas's screen ("At Home" on the main screen), turned notes on, moved Tomas
  out: "Tomas left Home / Seen at 2:47 AM"; tapping it opened his screen.
- No code changes in this step.

## Slice: asking (app side of "Where are you now?")

What changed: the app follows SERVER-ASK.md. Asking: `POST family/ask` per askable person,
the answer read by `result` (AskLogic.outcomeOf), a line per person, short follow-up looks
(AskUi.followUpAsks). Being asked: every push (and app open) runs `onPushWakeup`, which now
also calls FamilyAsks.check: `GET family/asks`, sort (AskLogic.batch), a quiet note, then one
locate or a re-send (AskLogic.plan); the sharing step after the upload acks the pending asks
(`POST family/asks/ack`). The switch posts `family/asking`; `GET family` gives `askingAllowed`,
`hasPush`, `canAsk`, `askState`. Debug: `DebugPushReceiver --es do message` runs exactly what a
push runs. Also: Allow is the strong button on the join permission pages, "No place sent to
you yet" after joining, README and PRIVACY.md. Rig :8643 moved to the ask server build
(RIG.md).

How verified:
- Unit tests: 308, 0 failures (20 new in AskLogicTest; shown able to fail by dropping the
  "still shared with" check: 2 failed). Debug build on koeda.
- On emulator-5644 against :8643 (scripted account Ana, `rig.sh ana`):
  - Main screen, Ada-Reyes asks: Ana "Asked. Waiting for a fresh place.", Nina and Tomas (Overland)
    "Updates on its own" (ask-02); the push reached the stand-in endpoint; `ana answer` shared
    a fresh place and acked; within one follow-up look Ana read "just now ... Sent a fresh
    place." (ask-03).
  - Ana asks Ada-Reyes (push caught, app woken with the debug broadcast): first time the place
    was 33 s old, so SEND_LAST: sealed again and acked, no locate. Second time (geo moved, last
    upload over a minute old): LOCATE, GPS and fused fixes, shared with 7, "Marked 1 of 1 asks
    answered"; Ana opened the new place (37.3940,-122.0790, 23 s old); `family_asks.done` = 1 for
    every ask. The quiet note "Ana asked where you are" under Silent (ask-04).
  - Refusals from the server, read by Ana: too_soon with retryAfterSeconds 90, not_shared.
  - Switch off on Sharing my place (ask-05, ask-06): server `asking_off` = 1, Ana's ask refused
    `asking_off`; on again: `askState` "can".
  - The "Off. Nobody can ask this phone ..." wording, added after ask-06, seen on the next
    build (ask-14).
  - Person screens: Tomas "Updates on its own", no button (ask-07); Ana: ask button, waiting,
    answered, then "Asked a moment ago. Try again in 88 s." (ask-08 to ask-11).
  - Join after `pm clear` from an `ibasho://join` link: the location page with a dark Allow
    (ask-12); the main screen right after joining reads "No place sent to you yet" (ask-13).
- rounds-check passes at the branch (`--dir ... --at mock/family-main-1205 ibasho`; warnings
  only: min-look, and the missing `stonetabs` flag in apps.tsv).

Not verified:
- A real push end to end: the emulator's built-in distributor holds a Mozilla address, and
  the rig server was not let push through Mozilla's service; the push was caught on koeda and
  the app woken by the debug broadcast, which runs the same function as UnifiedPushService.
  Nothing on a real phone or Kompakt; no release build (R8 and the new JSON-kept pending asks
  are untested there; the class is @Keep).
- The JOIN path (a second ask during a locate) only in unit tests (one asker on the rig).
- "busy" (6 asks in 10 minutes), the `hasPush` false wording, and an older server without the
  new fields were not seen on screen (unit tests cover the parsing).
- A locate that finds no fix leaves its asks to run out on the server (10 minutes); not seen.
- Notifications switched off on the asked phone: the note is skipped (SecurityException
  caught), not tested.

## Hunt round 1: fixes (12-05, about 04:20)

Fixed, one commit each area (12562a93 .. 12c3321f), 312 unit tests pass, debug build installed
on emulator-5644 and checked there (shots `fix1-*.png` in the handoff folder):

- Key changed: Ada-Lane's screen (her identity swapped for Ada-Whitlock's on the rig, then put
  back) shows "New key: 50331 ..." (the swapped-in key) and "Key this phone saw first: 37099
  ...", and its first line no longer says "Tap to check it" (fix1-keychanged-person*). Sharing
  my place ends with "This phone's key" (fix1-sharing-mykey). Unit test: pin A, server sends B,
  the shown fingerprint is B's.
- Join: Back (system and top bar) on "You are in" stays; Join then Back twice at once ends on
  "You are in" with the account whole; after a force-stop the main screen's first row is
  "Joining is not finished ..." and opens the wizard at the password page (fix1-finish-join-row,
  fix1-resume-location); finishing removes the row. Back from the name page keeps the pasted
  invite (checked with uiautomator only, no shot: the field shows the registration token). The
  name page opens at its top after the keyboard closes (fix1-name-after-keyboard).
- Location: refused twice on the join's location page, the third Allow opens App info
  (fix1-join-allow3); the warnings screen's Grant does the same (fix1-location-grant-fallback).
  With sharing on and no location the main screen says so and shows "This phone needs
  attention"; the warnings screen lists Location (fix1-after-join-noloc,
  fix1-location-warnings, fix1-location-row). After the grant it reads "shared with everyone
  here".
- Newcomer first: `rig.sh add Nina-Pine` plus one point, the question is the first item on
  page 1 (fix1-newcomer-first); Share worked.
- Ask: Ana asked, answered, then paused; a pull and a second press show only "Has turned sharing
  off" (fix1-ana-paused), at 70 s and again past the two-minute follow-up.
- Sharing my place: switches, no cut row with asking off (fix1-sharing-askoff), "No place
  sent to you yet." right after joining (fix1-sharing-p2). Notes switches (fix1-notes-switches),
  Access control words (fix1-access-words).
- Place editor: Save with no name goes back to the field, message under it, keyboard up
  (fix1-place-noname); naming it then saves.
- Unit tests only (not on screen): the move upload without a network; log-out forgetting the
  family in memory; the identity tied to the master key.
- Docs: SERVER-ASK.md's order of checks corrected (paused before not_shared, as the code does;
  the server code is unchanged, no new binary). The test helper `rig/emu.sh texts` prints only
  control labels on the "You are in" page and the "Your password" dialog ("[hidden]" for the
  rest).

Not fixed, on purpose:
- README screenshots: the caption now says Sharing my place, but the four shots are still the
  old first screen. New ones need a clean, populated fake family (the rig holds many
  throwaway accounts, most with no place) and David's look before they ship.

Not verified:
- A join whose server call is slow (the rig answers at once): leaving mid-call is covered by
  the code path (JoinRun outside the screen), seen only as Join + Back + Back.
- Process death in the middle of the join's server call (the pre-written password and the
  "not finished" row are meant for it).
- Log-out then join in one run of the app, on screen.
- The move upload on a phone with a significant-motion sensor (the emulator has none).

Rig and emulator after this round: the emulator app is account Tomas-Hill (joined 04:06 from
an `ibasho://join` link, location granted afterwards with `pm grant`, place "School" named,
push address still the built-in Mozilla one: catch it before anyone asks it). The rig gained
Tomas-Hill and the Overland person Nina-Pine. Ana: asking on, pause off, shared again at 04:17.
Ada-Lane's identity was put back. Scratch on koeda: /tmp/hunt-e2e-1205/type-invite.sh (types
the rig invite into the emulator, never prints it).

## Hunt round 2: fixes (12-05, about 05:25)

App: 10 commits on mock/family-main-1205 (7d18c87f .. ced1af6e). Server: 1 commit on
family-ask-1205 (2a6ec25). 323 app unit tests pass (11 new); `go test ./...` and `go test -race`
on ./backend ./user pass on koeda (3 new tests, each seen to fail without its fix). Debug build
(sha256 of the signed APK 286f70d7...62d5) installed on emulator-5644 and checked there; shots
`fix2-*.png` in the handoff folder.

- Cached place with no bearing: the fix is stored without NaN fields and read back from any form
  an older file holds. Checked: NaN and "NaN" planted in the emulator's settings for altitude,
  bearing and speed, force-stop, reopen: "About 0.4 mi from you" / "Close to you" still show
  (fix2-nan-main); Sharing my place off then on: the server went 15 -> 0 -> 15 copies for the
  emulator account, log "Shared the last place with 15 of 15 chosen" (fix2-nan-sharing-on).
  Unit test: a fix with no bearing through Gson save and load, and both old NaN forms.
- First place after location is allowed (catch-up upload): joined as Nina-Fern with location
  only approximate, Done with sharing ticked: 0 copies; the main screen's last page shows only
  "Your place: ... Tap to allow it", no second attention row (fix2-noloc-main-end). Then
  precise + background granted with `pm grant` (as App info does) and back to the main
  screen: 16 copies on the server within 20 s, log "Sharing on but nothing sent lately:
  uploading now", `rig.sh ana family` shows "Nina-Fern: askState=can canAsk=true". "Not sent
  yet" line (fix2-notsent-main, location switched off so the upload could not run) turned
  into "shared with everyone here" about 10 s after the upload job ran (fix2-sent-main).
- Setup warnings from "Tap to allow it": Permissions first, Location first with Allow, the text
  names "Use precise location" (fix2-warnings-p1); pages start on a row edge, but (corrected in
  hunt round 3) they did NOT end on whole rows: fix2-warnings-p1 and -p2 show the last row cut
  by the foot; fixed in round 3 (fix3-warnings-*); "Nothing has been sent yet: this phone may not use its location (see Location above)."
  before any upload; plain titles and texts beside ticks (fix2-warnings-ok-p2, -p3).
- Approximate only: Android's dialog now offers Precise / Approximate (fix2-join-loc-dialog);
  after Approximate + While using the app the join page reads "Allowed, but only roughly ..."
  with "Open settings", which opens App info (fix2-join-loc-approx).
- Unfinished join: force-stop on "You are in", reopen, "Joining is not finished": the page reads
  "... on the web page at 10.0.2.2:8643, ..." (checked by reading that one sentence from a
  uiautomator dump; no shot, the page shows the password).
- Logout: "Log out — tap again" then a dialog "Write down your password first" with Cancel and
  Log out (labels only; the password line was hidden, `rig/emu.sh` now hides that dialog too).
  Cancel kept the account; Log out logged out.
- Server login page from "Join a family server": the family intro (fix2-login-intro).
- Registration token: Register with a wrong token (refused, HTTP 401), Cancel, Register again:
  the token field still holds the rig token (compared on koeda, never printed; the old code
  would have kept the wrong one).
- Key changed (Ana's identity_public swapped for Brook's in the rig DB, put back after): page
  1 holds the short line, the explanation, "New key" and "Key this phone saw first"; page 2
  starts with "Trust their new key", then the ask button (fix2-keychanged-p1, -p2).
- Person screen offline after a force-stop: only "Could not reach the server. Pull down to try
  again.", no "Looking…" (fix2-person-offline).
- Sharing my place: page 2 starts with "How often" and its three choices (fix2-sharing-p2);
  "Off. ... Turn it on to choose who may." read on screen.
- This phone > Channels > Texts: "Only numbers listed under Phone numbers in Access control
  ..." (fix2-thisphone-channels).
- Server: the rig server (:8643) now runs the new build (sha256 9c19c31c...2970), DB and CA kept,
  DB copied first to db-backup-20261205-sweep/. The three ask notes it held (30 to 88 min old,
  answered or not) were gone after the first minute.

Not verified on screen (unit tests or code only):
- The follow-up looks stopping on Home (unit test for the steps left on return; the lifecycle
  gate itself was not watched).
- Allowing location from the in-app dialog (LocationPermission.onResult -> catch-up); on the
  emulator the grant was made with `pm grant` and the catch-up came from returning to the app.
- Deleting an account stopping the move listener and the notes look (the emulator has no
  significant-motion sensor; no account was deleted).
- The backup export leaving out the four values (unit test on the settings copy; no export
  run).
- The Access control hint and the password notification channel's description (strings only).

Rig and emulator after this round: the emulator app is account **Nina-Wren** (joined 05:22 from
an `ibasho://join` link with location already allowed; sharing with everyone, 17 copies). Its
push address is the built-in Mozilla one: catch it before anyone asks it. New throwaway
accounts on the rig: Nina-Fern (logged out on the emulator), Wrong-Token was refused (not
made). Ana shared again at 05:18 (with 16). Scratch on koeda: /tmp/hunt-e2e-1205/open-invite.sh
(opens the rig invite as a link on the emulator) and cmp-token.sh (says whether the token field
holds the rig token, prints no value).

## Hunt round 3: fixes (12-05, about 06:10)

App: 8 commits on mock/family-main-1205 (3833d316 .. ffe0c347). No server finding this round;
the server and the :8643 rig binary are unchanged. 333 app unit tests pass (10 new); with the
two new pieces of logic broken on purpose (finishOnceStarted calling the block straight,
footCut returning null) five of the new tests failed, then passed again once restored.
Debug build (signed APK sha256 2409cf7b...d7fa) installed on emulator-5644 and checked there;
shots `fix3-*.png` in the handoff folder.

- Privacy policy dialog (Settings > Server, rig address, Log in): the policy page shows
  (fix3-privacy-dialog); the dump has the WebView at [65,207][414,533] (326 px, was 0) and
  Accept enabled after the load; Accept opens the Log in dialog. Cancelled there.
- Place editor: "Type the coordinates" opens the field at the top with the keyboard up and the
  cursor in it (fix3-place-coords-open); "37.3874, -122.0846" typed shows above the keyboard
  (fix3-place-coords-typed); "Use these" goes back to "Where: As typed. 37.387, -122.085"
  (fix3-place-coords-used); a bad entry shows its message and "Use these" above the keyboard
  (fix3-place-coords-bad).
- Main screen with location refused (account Ada-Pike, made by hunt 3): the "nothing is sent"
  line is the first row of page 1 (fix3-main-noloc-first); the last page holds only "Invite
  someone" (fix3-main-noloc-last), so it is not said twice.
- Setup warnings: page 1 ends after Battery, with "When the app is not opened" hidden at the
  foot (fix3-warnings-p1); page 2 opens on it and ends after "Background use" (fix3-warnings-p2);
  page 3 is the last (fix3-warnings-p3); two turns back open page 1 again (fix3-warnings-back).
  Server screen (fix3-server-p1, -p2): page 1 ends after "Log out", page 2 opens on "Delete
  account".
- Join with location refused twice (pm clear, rig invite link, name Tomas-Fern): the last page
  says "Sharing is on, but this phone may not use its location yet, so nothing is sent ..."
  with "Allow location" (fix3-join-share-noloc). It opened the location page; after `pm grant`
  of fine, coarse and background location (what App info does) the page read "Allowed all the
  time", and Next came straight back to the last page with the usual text
  (fix3-join-share-allowed). Done: `rig.sh ana family` lists Tomas-Fern askState=can.
- "Joined" stamp: right after that join the main screen reads "No place sent to you yet" (the
  register stamp). Earlier, on Ada-Pike, KNOWN emptied and JOINED set to 0 in settings.json (as
  on a phone updated from 0.1.57), force-stop, open: after the look KNOWN held 18 names and
  JOINED stayed 0, and the rows read "Not sharing with you" (fix3-updated-plain).
- Key changed: after `ana share`, Ana's identity_public was swapped for Brook's in the rig DB
  (saved first, put back after, checked equal). Ana's page 1 shows the key lines
  (fix3-keychanged-p1); page 2 holds only "Trust their new key" and "Share my place with Ana",
  with no ask button (fix3-keychanged-p2). With her key put back, "Ask where Ana is now" shows
  again on her screen.

Not verified on screen:
- Leaving a screen while an ask is on its way (the rig answers at once): unit tests only, for
  the wait running on after a cancel and for nothing new starting after it.
- Back from the location page opened by "Allow location" (code only: it returns to the last
  page). A privacy page that fails to load or is not https (unchanged paths, not rerun).
- Whole-row pages on the other PagingScrollView screens beyond Setup warnings and Server
  (register and login dialogs, Access control, Commands, Debugging, OpenCellID, Appearance).

Not fixed, on purpose:
- The XML screens still have no scrollbar or page arrows. STYLE.md lets Views-based screens
  keep `android:scrollbars="none"` with their own paging, so this stays an open item rather
  than a defect: Setup warnings is now on the family path ("Tap to allow it"), and moving it to
  PagedColumn would give it the house scrollbar.

Rig and emulator after this round: the emulator app is account **Tomas-Fern** (joined about
06:06 from the invite link, location refused twice in the wizard then granted with `pm grant`,
sharing with everyone). Its push address is the built-in Mozilla one: catch it before anyone
asks it. Ada-Pike (hunt 3's account) was left behind by `pm clear`. Ana shared again at 06:00
ET (with 18), her key is her own again. Scratch on koeda: /tmp/hunt-e2e-1205/plant-joined.sh
(reads or plants settings 139/140 in the emulator app's settings.json; prints only those two).

## Hunt round 4: fixes (12-05, about 07:20)

App: 8 commits on mock/family-main-1205 (d130a49e .. 15dc8af9). Server: 1 commit on
family-ask-1205 (e5eaebd, the privacy notice); go test and the web build pass on koeda, and the
:8643 rig runs the new binary (DB and CA kept; RIG.md updated). 341 app unit tests pass (8 new);
with four of the fixes broken on purpose (Trust pinning the server's key, the catch-up gate, the
connection-off line, the lost-answer decision) four tests failed, then passed once restored.
Debug build (signed APK sha256 349b5358...c3ed) installed on emulator-5644 and checked there;
shots `fix4-*.png` in the handoff folder.

- Connection off (account Nina-Birch, push caught): the title-bar switch under Finding this
  phone, off. The log says "Connection off: sharing paused on the server"; `rig.sh ana family`
  reads Nina-Birch askState=paused; `ana ask` gets 403 "this person has paused sharing". The main
  screen's first row says the connection is off and nothing is sent (fix4-conn-off-main); a pull
  keeps sharing on (the server's pause is not taken for a switch-off). Sharing my place says
  "On, but the connection is turned off ..." (fix4-conn-off-sharing); a tap opens Finding this
  phone. Switch on: "Connection on: sharing goes on", the last place went to 20 of 20 at once,
  askState=can, the main screen's last page reads "shared with everyone here"
  (fix4-conn-on-main-last), and an ask from Ana was answered and acked within seconds.
- Ages: left alone after a pull at 06:59:36, the three entries read "2 min ago" at 07:02:06
  (posted 06:59:25), nobody touching the screen (fix4-ages-ticking).
- Join with "While using the app" (pm clear, rig invite, name Nina-Cove): "Not now" on all the
  time, the new ring page (fix4-join-ring), both permissions through Android's pages ("One of
  the two allowed", then "Allowed": fix4-join-ring-half, fix4-join-ring-all), Done. No catch-up
  ran ("SteadySharing" absent from the log). Background location granted with `pm grant`, the
  app brought back: "uploading now" at 07:09:13, shared with 21 of 21 at 07:09:17, askState=can
  (before: not askable for up to 10 minutes).
- Privacy notice, through Settings > Server > Log in (embedded page): heading "Whereabouts",
  "What does family sharing store?" with the plaintext and encrypted lists (fix4-privacy-dialog,
  fix4-privacy-family, fix4-privacy-family2). Cancelled there.
- Server screen (Nina-Cove): no protocol v2 section; page 1 ends after Log out (fix4-server-p1);
  "Delete account" is the last row, outlined (fix4-server-last). The first build here had a long
  "Account key (...)" label that squeezed the key to nothing and ran the row past a page
  (fix4-server-p1b, fix4-server-p2-broken); fixed with the label "Account key:" (15dc8af9).
- Place editor: new place, page 2 opens on "Size" with its five sizes (fix4-place-new-p2); a saved
  place in edit mode, page 1 ends after "Type the coordinates" and page 2 opens on "Size"
  (fix4-place-edit-p1, -p2).
- Trust: Ana's key swapped for Brook's on the rig, Ana's screen opened (new sharing key 06343...),
  Ana's real key put back on the server while the screen stayed open, Trust pressed: the phone
  pinned 06343... (the key shown) and now flags the server's 64111... as changed
  (fix4-trust-swapped). Trusted again with her real key on screen; her key is back and checked.

Not verified on screen:
- Leaving a screen during "Saving..." (the rig answers too fast to leave in time) and a tick the
  server refuses: code only, as finishOnceStarted was tested in round 3.
- The move upload stopping with sharing: the emulator has no significant-motion sensor.
- A join whose answer is lost: not reproduced (it needs the server to commit and the answer to be
  dropped); the decision is unit-tested, the login path is the app's ordinary login.
- A ring sent from the web page to Nina-Cove (the account's password lives only on the phone);
  the two permissions it needs are granted.

Found, not fixed:
- The Server screen's page 4 ends on the "Location source" heading, its text and boxes on page
  5 (the XML paging keeps whole rows, but a heading and its row are separate views there; older
  than tonight). Same kind of fix as the place editor's Size, in XML.
- With "While using the app" only, the regular upload's own first run (started when joining)
  still tries a locate that fails; it is the regular job, not a catch-up, and holds nothing up.

Rig and emulator after this round: the emulator app is account **Nina-Cove** (Mozilla push
address: catch it before anyone asks it), sharing with everyone, one place "School". Nina-Birch
is logged out with its push address restored. The :8643 server runs e5eaebd (sha256
ab54db35...8a3c); the 05:01 binary is kept as `.prev-0501`, the DB copy from before in
`db-backup-20261205-privacy/`. Scratch on koeda: /tmp/hunt-e2e-1205/keyswap.py.

## Hunt round 5: fixes (12-05, about 08:10)

Seven confirmed findings, all fixed in the app; the server needed no change (its asks list
already filters asking off, paused and not shared), so the :8643 rig binary is unchanged.
Commits on mock/family-main-1205 (local): babb8db3, 90e97dbd, 8d89de24, 57e794d2, 2a810eb6,
562a5c64. 343 unit tests pass (2 new). With the KeyChanged line and the
kept-attempt rule broken on purpose, exactly those 2 tests failed, then passed once restored.

- Old notes after log-out: `SettingsRepository.removeServerAccount` (every way an account goes)
  ends with `FamilyNotes.clearAll`, which cancels the active notes on the two family channels
  (found by channel: the IDs are slots made from names). `PersonActivity` with no account opens
  the main screen instead of "Could not reach the server". Emulator (account Ada-Fox): Ana asked,
  the push was woken by hand, "Ana asked where you are" (id 0x32000000, channel 52) was in the
  shade; Log out: the log reads "FamilyNotes: Cleared 1 family notes", `dumpsys notification`
  lists no family note, the notes work is cancelled. A PersonActivity started for Tomas then
  landed on the main screen's "join your family's server" notice (fix5-loggedout-person). An
  arrive/leave note was not in the shade for this check (the periodic look would not run before
  its time); the same code clears that channel.
- Key changed + answered ask: `AskLogic.line` treats KeyChanged like Paused for an ASKED ask
  (test). Emulator: asked Ana, `rig.sh ana answer` ("Sent a fresh place"), Ana's key swapped for
  Brook's, 2 min 15 s later her row reads only "Their key changed. Tap to check it."
  (fix5-keychanged-main) and her screen has no ask line (fix5-keychanged-person). Key put back
  and checked equal (91647765).
- Join stopped mid-call: `JoinRun` keeps the attempt (server, name, password) before every
  register call and lets it go once the server answered for sure (`JoinLogic.keepAttempt`,
  test), so a retry after a kill logs in first. `JoinRun.finished` also lets it go. Logging in
  or registering on the server screen runs `JoinRun.forgetAttempt` (clears "not finished yet",
  the kept join password and the attempt). Not verified on screen: a force-stop 1.5 s after
  Join (name Tomas-Vale) came just after the join had finished, so the reopened wizard resumed
  at "You are in" (the old resume path), not the kill-mid-call path; the manual-login clearing
  was not driven either.
- Notes after a new account: `JoinRun.afterJoining`, the server screen's login/register and the
  move to protocol v2 call `FamilyNotes.sync`. Emulator: in the same app process that logged
  out at 08:07:11 (and cancelled the notes work), the join at 08:07:57 enqueued a new notes work
  and its first look ran ("FamilyNotes: Looked: 0 place changes, 0 notes").
- Asking turned back on from the web page: `FamilyAsks.answer` no longer returns on the phone's
  stale copy of the switch. Code only; not reproduced (needs the web page's switch).
- Connection-off lines and the switch: shots fix5-conn-off-main, fix5-conn-off-sharing,
  fix5-thisphone, fix5-thisphone-off, fix5-thisphone-warn (with a background restriction set by
  appops to bring up the triangle, set back to allow afterwards). The first try with a margin on
  the switch still ran into the edge (the title bar drops an action view's margins); the frame's
  padding fixed it. A tap on the Sharing my place line opened This phone; Connection turned off
  and on again from there; afterwards `rig.sh ana family` reads askState=can.
- This phone's Settings tab and "Command settings": fix5-settings, fix5-thisphone.

Rig and emulator after this round: the emulator app is account **Tomas-Vale** (joined 08:07
from the invite link, sharing with everyone; its Mozilla push address is NOT caught). Ada-Fox
is logged out, its push address restored. Ana's key is her own. Tomas was moved to
37.3950,-122.0950 with battery 8% (to try for notes).

## Final check (12-05, about 08:25)

Whole branch: debug build on koeda, 343 unit tests run fresh (`--rerun`, none failed),
rounds-check at mock/family-main-1205 passes (warnings only: min-look, and the missing
`stonetabs` flag in apps.tsv). Server worktree family-ask-1205 (e5eaebd, same source as the
copy on koeda): `go test -count=1 ./...` and the web build pass.

Walk as a brand-new person on emulator-5644 after `pm clear` (shots final2-01 to final2-29,
each looked at): welcome, invite link, privacy note (opens the browser), name "Ada Quill"
shown as Ada-Quill, password page (labels only, not shot), location while using then all the
time, the ring page ("Not now"), "Share my place with everyone here" ticked, Done. The new
phone's place reached Ana within a minute ("Your place: shared with everyone here"). After
Ana shared and Tomas moved: distances, ages, battery. Asked: Ana "Asked. Waiting ...", then
"Sent a fresh place" after `ana answer`; Tomas "Updates on its own". Named Ana's place School
("At School"). Being asked (push caught, woken by the debug broadcast): one locate, place sent,
"Marked 1 of 1 asks answered", Ana sees the new place; quiet note "Ana asked where you are"
on channel 52. Switch off: Ana's ask gets 403 asking_off; on again: askState=can. Newcomer
Nina-Moor: "is new here. Share ...?" first on the main screen, gone after Share.

Fixed (301a6208): after "Where are you now?" the lines under each person appeared only at the
first follow-up look, 15 s later, because they read what was asked (not screen state) and
nothing redrew them. Now they show at once (seen: "Asked. Waiting for a fresh place." one
second after the press, final2-22).

Seen, not changed:
- The battery and "unused app" join pages were skipped: those settings survive `pm clear` on
  this emulator (allowed in earlier runs). A new phone sees them; earlier shots cover them.
- Joining shared the first place four times within 0.1 s (log: "Shared the last place with
  24 of 24 chosen" x4); the known "each locate shares twice", here doubled by the catch-up.
  Harmless (same place), costs a few requests.
- A second press within 2 minutes after an answer keeps "Sent a fresh place" (server said
  too soon); the press shows nothing new. Reasonable, but nothing says "try again in N s" there.
- The rig holds about 25 leftover test accounts, so the new phone's list runs five pages.

Rig and emulator after this check: the emulator app is account **Ada-Quill** (push address
restored to Mozilla's after the catch). New Overland newcomer Nina-Moor. Ana last shared
37.3879,-122.0822.

## Hunt round 6: fixes (12-05, about 09:30)

Four confirmed findings, all fixed in the app. The server needed no change, so the :8643 rig
binary is unchanged. Commits on mock/family-main-1205 (local): 8470bbce, ff622699, 8f97245d,
cb5f7c2d. The shared PagedColumn change is on branch tall-row-pad-1205 (fe78179) of
shared-pagedcolumn, in its own worktree. 346 unit tests pass (3 new, 2 extended), run fresh on
koeda; rounds-check passes (min-look warns only, as before).

- Blank page at a person whose key changed (Sharing my place): the cause was in PagedColumn. With
  top padding, the list lays out the row before the page's first row to fill the padding. The
  page took it as its own first row, so the tall key-changed row looked cut at the foot: nothing
  drawn, and a turn forward went to where the list already was. `rowsOnPage` now leaves out a
  row that ends at or above the top of the content (an empty row at the very top stays).
  PagedColumnTest has the laid-out case, both with and without spacing; its "before" asserts show
  the old reading (foot 8, Turn.To). Emulator (account Nina-Hollow, Ana's key swapped for
  Brook's, Ana asked, push woken by hand; the log read 25 of 27): paging went Ada-Whitlock >
  Ana's row top (fix6-02-ana-top) > the rest of it, Trust button and both keys (fix6-03-ana-rest)
  > Brook, Nina ... > Tomas-Vale and "This phone's sharing key" (fix6-01-end), 17 pages. The
  second part of Ana's row opens with a line cut in half under the top edge. That is how every
  row taller than a page is read (a turn moves one page height), not new. Ana's key was put back
  and checked equal (91647765), the saved copy deleted.
- Coordinates instead of distance after a fresh fix: `now` was read on the minute, on ask ticks
  and on resumes. A look that brought a fix newer than that `now` gave a negative age, and the fix
  was ignored. Now `now` is read again with each look (MainActivity and PersonActivity), and
  `selfUsable` takes a fix up to 2 min ahead (HomeLogicTest). Emulator: main screen open at
  09:25:02 (pulled down), geo fix sent, Ana asked Nina-Hollow, the push was woken by hand. The
  phone stored its fix at 09:25:14. Pulled down again at 09:25:30: Ana reads "About 0.5 mi from
  you" (fix6-05-distance-after-fix). Both changes were in, so this does not show which one did it.
- Join after a server error: `JoinLogic.sureAnswer` (4xx except 408, 423 and 429).
  `afterLostAnswer` and `keepAttempt` use it, and `JoinRun` checks by logging in after any
  register error that is not sure, not only after no answer. JoinLogicTest covers 500, 502, 503,
  504, 429, 408 and 423 against 400, 401, 403 and 404. Unit tests only: the rig server cannot be
  made to answer 500 after it has made an account without changing its code.
- "Only when asked" with asking off: `steadyItems` is told whether anyone can ask (asking on and
  push not known to be missing). Emulator, regular upload off (Fused and GPS unticked under
  Server): asking on reads "Now this phone sends its place only when asked."
  (fix6-07-steady-off-ask-on). Asking off reads "Now this phone does not send its place to the
  family. Choose how often above." (fix6-08-steady-off-ask-off). Then asking on, Fused + GPS
  ticked again (interval still 30).

Not done this round: no break-on-purpose run of the new tests. The PagedColumn test asserts the
old reading next to the new one. The join and self-fix tests assert values the old code got
wrong (500 kept, now + 1 usable), by reading, not by running the old code.

Rig and emulator after this round: the emulator app is account **Nina-Hollow** (its push address
caught for the asks, then restored). Ana last shared 37.3910,-122.0700. The emulator's own place
is 37.3960,-122.0810 (geo fix).

## Hunt round 7: fixes (12-05, about 10:25)

Seven confirmed findings, all fixed in the app. The server needed no change, so the :8643 rig
binary is unchanged. Commits on mock/family-main-1205 (local): ab57bc1e, 10030b92, 5fee7f08,
e28a2cd9, 569f2f6f, 0b427a81, abb86fdf. 355 unit tests pass (9 new), run fresh on koeda;
rounds-check passes (min-look warns only, as before).

- Sharing turned on after declining it at join sent nothing: only the join's last page turned the
  regular upload on. Now `FamilyRepository.setSharing(true)` does it whenever the upload is off
  (`SteadyLogic.startUploads`, every 30 min, `FAMILY_PACE_MINUTES`), so the share switch and a
  person's tick are covered too; the join calls it the same way. "Only when asked" needs a place
  sent (`SteadyLogic.offLine`), and the main screen has a new line for "nothing set to send"
  (`MyPlace.NothingSet`, first on the list). Emulator: `pm clear`, joined from the invite link as
  **Nina-Quay** (location all the time, ring Not now, share box UNticked, Done; fix7-01, fix7-02).
  Only jobs 0 and 112 then, as in the hunt (fix7-03). Switch on: upload job 108 scheduled, an
  upload ran (fix7-04). Everyone ticked: "Shared the last place with 29 of 30 chosen". How often
  reads Every 30 min, ticked (fix7-05). `rig.sh ana see Nina-Quay` shows her place;
  `ana family`: "Nina-Quay: askState=can canAsk=true". The NothingSet line itself was not seen
  on screen (it needs sharing on, uploads off and nothing ever sent, which the fix no longer
  leaves); HomeLogicTest covers it.
- Trust their new key on Sharing my place showing keys after the button: keys first, then Trust
  (fix7-07, Ana's key swapped for Brook's).
- Trust left the page at no page edge. Sharing my place keeps the last look's rows while it looks
  again ("Looking..." where "Saving..." was), every item is keyed, and after Trust a page that
  opened part-way into the person's row opens at its top. The person screen opens at page 1 after
  Trust. PagedColumn itself is untouched. Emulator: page 8 was the second part of Ana's row
  (fix7-07); after Trust the page opens on Ana's name, then Brook (fix7-08); Previous gives
  whole rows, Ada-Reyes and Ada-Whitlock (fix7-09). Person screen: Ana's key restored on the rig
  (so this phone saw it change again), Ana's page 2 (keys, Trust; fix7-11), Trust: page 1 with
  "About 0.7 mi from you" at the top (fix7-12). Ana's key was put back and checked equal
  (91647765), the saved copy deleted.
- Connection off from 0.1.57: `ConnectionPause.migrate` (once, from `FmdApplication`) marks the
  pause as owed; ConnectionPauseTest. Emulator: app stopped, `connection_pause.xml` set to only
  `paused=true` (as 0.1.57 left it), app opened: log "Connection off: sharing paused on the
  server", `ana family`: "Nina-Quay: askState=paused" (fix7-13). Connection switched on again:
  "askState=can paused=false". Not run: the old build, to see it fail the same way (the hunt
  read the code).
- Place editor's stale rough fix: no process-wide field any more; each wait keeps its own best
  answer, and a rough fix keeps its own time (capped at now). OneFixTest covers the pick. On
  screen only the ordinary path was checked: "Where I am now" with a geo fix reads "Where this
  phone is now." (fix7-17). The leave-early-then-no-fix case was not driven on the emulator.
- Push warning in plain words: "Push messages are off", "The server can't wake this phone, so
  commands and "Where are you now?" asks wait until Whereabouts is opened.", button "Set up
  push", no upstream link. NOT seen on screen: setting the push choice to "another app" did not
  bring it up (an acknowledged distributor still counts as set up), and breaking the push
  registration on purpose was not worth it; checked by reading only (fix7-14 shows no dialog).
- Main screen for a v1 account: new wording with "Upgrade account" and "Server settings"
  (fix7-15, the setting set to v1 for the look and put back to v2); "Upgrade account" opens the
  move wizard (fix7-16; not run through).

Rig and emulator after this round: the emulator app is account **Nina-Quay** (joined 10:17 from
the invite link; shares with everyone here; its Mozilla push address was NOT caught: catch it
before anyone asks it). Ana last shared 37.3910,-122.0700. The emulator's own place is
37.3962,-122.0812 (geo fix).
