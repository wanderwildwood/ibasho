# 居場所 ibasho — Whereabouts

See where your family is, and find your phone when it is lost: see where it is, make it
ring, or lock it.

Whereabouts sends a phone's location to a server you run yourself. The location
is encrypted on the phone before it leaves, so the server holds it without being
able to read it: only the password chosen on the device can open it, and it
cannot be reset. Commands can also be sent by text, with no server involved at
all.

Built for a 4.3" e-ink phone, so: no animation, no color, one screen where one
screen will do.

| | |
|---|---|
| ![Setting up: texts only, or texts and a server](../screenshots/1-setup.png) | ![Ready: what a phone you trust can text it](../screenshots/2-ready.png) |
| ![The commands it answers, and what each needs](../screenshots/3-commands.png) | ![Settings: Server, Sharing my place, Commands and more](../screenshots/4-settings.png) |

## Family

The app opens on your family: one entry a person, with how far away they are, how long ago
that place was sent, and their battery. Tap someone for their own screen.

- **Sharing.** Under **Settings → Sharing my place** you choose who sees where this phone
  was last. Each time the phone sends its place (every 15 minutes, half hour or hour, as you
  set it), each person you ticked gets a copy sealed on the phone so only they can open it.
  Only the last place is kept, never a trail. Everyone shares at once: someone new on the
  server is ticked on your phone's next look, as their phone ticks everyone already there,
  and you can untick anyone. Each place carries the name the family sees ("Ada Whitlock"),
  sealed with it; the server's account name stays one word.
- **Joining.** **Invite someone** sends one message with a link. The new person opens it in
  Whereabouts (or pastes it under **Join with an invite**), types their name and a password of
  their own (at least 8 characters; the phone does not keep it), and is in; their phone shares
  with everyone already there, ticked for them, and they can untick anyone. The invite carries
  your server's registration token, and anyone who joins with it is shared with by everyone,
  so send it only to the person you mean.
- **Places.** Name Home, School and so on, from where you are, where someone is, or typed
  coordinates. The main screen then says "At School since 8:05 AM". Places live on each
  phone; nothing about them goes to the server.
- **Arrive and leave notes.** Off until you turn them on. About every 15 minutes the phone
  looks, and tells you "Tomas arrived at School", "Tomas left School", or that someone's
  battery is low.
- **"Where are you now?"** asks the phones of the people who share with you for a fresh
  place. Each asked phone looks once and sends its place, as it always does, to everyone it
  shares with; the screen shows the newer place as it comes in, over the next two minutes or
  so. You can ask the same person once every two minutes. Only someone a phone shares with can ask
  it, the asked phone shows a notification ("Ada asked where you are"), and one switch, **Let
  family ask where I am** on the Settings list, turns asking off. An iPhone sharing through the Overland app
  cannot be woken, so it shows "Updates on its own". Asking needs a Whereabouts server that
  knows how; with any other server the button looks again at the newest places the server
  holds.
- **Map.** The floating action button (location icon) on the family screen opens an inline
  map. Shared people appear as pins; tap the list icon to switch between map and list view.
  The map uses OSMDroid (OpenStreetMap) with no API key needed.

## What it does not do

**It cannot erase the phone.** Upstream's wipe command is gone, along with the
device-admin right to erase. A lost phone can be found, rung or locked; nobody
who gets hold of a server login or fakes a text can factory-reset it. Device
admin is asked for only to lock the screen.

**Lock from the server is off until you switch it on.** Lock can put any message
on the screen, so on a new setup the server may not use it until you allow it
on the phone, under **Settings → Server → Choose allowed commands**. A phone set
up before keeps what it had. The server's page gets no answer when a command is
not allowed, so a lock pressed there while it is off simply does nothing.

**Guessing passwords is slow.** After five wrong passwords in a row from one
number by text, or from one conversation by notification, that sender's
passwords are not checked for an hour, and each one it sends meanwhile starts
its hour again; everyone else's still are. After 30 wrong ones within an hour
from all senders together, no password sent that way is checked until the hour
is over, so someone sending wrong passwords from many numbers can still keep
yours out for a while. The phone says when either happens. Numbers listed
under Phone numbers in Access control, and your server, keep working. Passwords
are shown as `***` in the notification that a command ran and in the app's log.

**It cannot take a photograph.** The camera command is gone, along with the
camera permission. A silent photo is something the person holding the phone
cannot tell has happened; that is reasonable in a stolen-phone tool and does not
belong here.

## Locating

Location comes from whatever the phone can offer: GPS, the Android fused
provider, and optionally cell towers and Wi-Fi networks looked up through
[BeaconDB](https://beacondb.net/) and [OpenCelliD](https://opencellid.org/).
Those two services learn roughly where the phone is each time they are asked;
that is the trade for working indoors. A plain `locate` asks them only once
"Locate by cell towers and Wi-Fi" is turned on (Settings, BeaconDB & OpenCelliD;
off at first). `locate cell` and `locate all`, and Cell ticked for the server's
regular upload, ask them because they name it.

On a degoogled phone with no network location provider, expect GPS only —
sparse, and outdoors.

## Sharing where you are with another app

Another app can ask Whereabouts for one location, once. Whereabouts names the app
that asked ("Share where you are with Messaging?"); on **Share** it takes one
fresh fix and hands it back. If no fresh fix comes in within a minute, it offers
the last one it has, saying how old it is, but only if that is under ten minutes
old. Nothing is kept, and nothing goes anywhere but to the app that asked.
Messaging uses this for **Send where I am**.

For an app that wants to do the same, start this for a result:

    action  com.wanderwildwood.ibasho.action.SHARE_LOCATION_ONCE

`RESULT_OK` carries `latitude` and `longitude` (double), `time` (long, when the
fix was taken, in milliseconds since 1970) and, when the phone knows it,
`accuracy` (float, meters). Cancel, Back, or no fix at all give `RESULT_CANCELED`.
When there is a reason, it is in `reason`: `no_fix`, or `no_permission` if
Whereabouts has not been allowed location. Started without asking for a result,
it closes at once. No permission is needed to ask, and this is the only thing
Whereabouts lets another app reach.

## Server

It talks to [FMD Server](https://gitlab.com/fmd-foss/fmd-server), self-hosted.
There is no public instance behind this app and no default server: you enter
your own.

[Whereabouts server](https://github.com/wanderwildwood/ibasho-server) is FMD
Server with a map of the other people who share with you, including an iPhone
through the Overland app, and the same ink-on-paper look. It speaks the same
protocol, so this app works with either. With FMD Server 0.17 or later a new account uses the server's protocol
version 2, and an older account can be moved to it from the FMD Server screen.

Commands from the server reach the phone by push. Whereabouts keeps its own quiet
connection to Mozilla's push service for this, so no separate push app is needed;
if you already use one, such as Sunup or ntfy, choose it under **Push** instead.
Mozilla's service learns that the phone is connected and when your server wakes
it — not what the command is, which the phone fetches from your server itself.

## On a Mudita Kompakt

On KompaktOS there is no DuraSpeed. Its own SpeedGuard, in the Kompakt app, can close apps in the
background too: if uploads stop, add Whereabouts there under **Never close**. **Setup warnings**
says so when it happens, and opens the Kompakt app. The rest of this section is about MuditaOS.

DuraSpeed, a MediaTek service on the Kompakt, closes installed apps a few
minutes after the screen goes dark and keeps them closed until they are opened
again. Until it lets Whereabouts be, the app can answer a text message but
cannot upload on its own or hear commands from the server. Its **Setup
warnings** screen says so when it happens. Mudita's own apps are on DuraSpeed's
allow list; this one has to be added, once.

Kompakt's Settings has no way in to DuraSpeed: no menu entry, and no search box
to look for it in. Its own screen will not open for another app either, but its
App info page will, and Whereabouts' **Open DuraSpeed** button, in the setup
guide and in **Setup warnings**, goes there. Then:

1. Tap **Open** on DuraSpeed's App info page.
2. Switch **Whereabouts** on in the list. **On means allowed** to run in the
   background, which is easy to read the wrong way round. Switching DuraSpeed off
   at the top works too, for every app.

**Setup warnings** looks again each time it opens. If it still says background running is
off, open DuraSpeed from there once more and check that Whereabouts is on.

Ringing also needs **Display over other apps** and **Do Not Disturb access**.
Both can be granted on the phone: the app's permission buttons open the right
screens.

## Credit

Whereabouts is a fork of [FindMyDevice](https://gitlab.com/Nulide/findmydevice)
by Nulide and its contributors. **Most of the code here is theirs**, and the
parts worth thanking somebody for — the protocol, the encryption design, the
transports — are all upstream's work. What is different here is what has been
taken out and how it reads on a small gray screen.

The built-in push connection is adapted from [Sunup](https://codeberg.org/Sunup/android)
and the UnifiedPush Android distributor library, both Apache-2.0; see [NOTICE](../NOTICE).

## Getting it, and keeping it

Download <https://github.com/wanderwildwood/ibasho/releases/latest/download/ibasho.apk>
and sideload it. That address always points at the newest release, and every release
publishes a `.sha256` beside the APK if you would rather check than trust.

For updates without doing this by hand, add this repository to
[Obtainium](https://github.com/ImranR98/Obtainium):

    https://github.com/wanderwildwood/ibasho

Questions, ideas, or just saying hello: the wander the dev Discord, <https://discord.gg/UMW8yJg7dQ>

## License

GNU General Public License, version 3 or later — the same as upstream, whose
terms this inherits and keeps. See [LICENSE](../LICENSE).

In the app, the (i) in the top bar opens Privacy, Terms and Licenses; Licenses lists the app and then
every library it is built with; a row opens its author, website and full license text, and the app's own page the source address.

    Copyright (C) 2022-2026  Nulide and FindMyDevice contributors
    Copyright (C) 2026  wander wildwood

    This program is free software: you can redistribute it and/or modify it
    under the terms of the GNU General Public License as published by the Free
    Software Foundation, either version 3 of the License, or (at your option)
    any later version.

    This program is distributed in the hope that it will be useful, but WITHOUT
    ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
    FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
    more details.

    You should have received a copy of the GNU General Public License along
    with this program.  If not, see <https://www.gnu.org/licenses/>.
