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
