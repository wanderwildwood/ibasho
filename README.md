<img src="screenshots/icon-512.png" width="96" alt="">

# Whereabouts

See where your family is, and find your phone when it is lost: see where it is, make it ring, or lock it. For the [Mudita Kompakt](https://mudita.com/products/kompakt/) and other E Ink devices with Android 7 or later.

| | | | |
|---|---|---|---|
| ![Setting up](screenshots/1-setup.png) | ![Ready](screenshots/2-ready.png) | ![Commands](screenshots/3-commands.png) | ![Settings](screenshots/4-settings.png) |

## Features

- **Family:** how far away each person is, how long ago, and their battery.
- **Sharing:** you pick who sees your last place. No trail is kept.
- **Places:** name Home or School, and get arrive and leave notes if you turn them on.
- **Ask:** "Where are you now?" asks for a fresh place.
- **Map:** see the people who share with you on an OpenStreetMap map.
- **Lost phone:** find, ring or lock it, by text or from your server.
- **Invite:** add a family member with one message.

Everything it does, in detail: [the guide](docs/GUIDE.md).

## Good to know

- Family sharing needs a server you run yourself: [FMD Server](https://gitlab.com/fmd-foss/fmd-server) or [Whereabouts server](https://github.com/wanderwildwood/ibasho-server). Text commands work without one.
- The password that protects your locations cannot be reset. The app cannot erase the phone.
- On MuditaOS, allow it in DuraSpeed, or it cannot upload or hear the server. The guide shows how.

## Install

Download [ibasho.apk](https://github.com/wanderwildwood/ibasho/releases/latest/download/ibasho.apk) and open it on the phone. For updates, use [InkWell](https://github.com/kongeskog/inkwell) or [Obtainium](https://github.com/ImranR98/Obtainium).

## Privacy

Locations sent to your server are encrypted on the phone first. Your location goes only where you set it up to: your server, people you pick, numbers you allow, or a reply to a message with your password. Locating by cell towers and Wi-Fi is off at first, and asks BeaconDB or OpenCelliD when used. The full list is in the [privacy policy](PRIVACY.md).

## Building

```
./gradlew assembleRelease
```

Without a signing key of your own in `signing/`, the APK comes out unsigned.

## Credits and license

A fork of [FindMyDevice](https://gitlab.com/Nulide/findmydevice) by Nulide and its contributors, who wrote most of the code. The push connection is adapted from [Sunup](https://codeberg.org/Sunup/android) and the UnifiedPush Android distributor library (both Apache-2.0, see [NOTICE](NOTICE)). Locating can use [BeaconDB](https://beacondb.net/) and [OpenCelliD](https://opencellid.org/); the map is OSMDroid with OpenStreetMap.

[GPL-3.0-or-later](LICENSE), as upstream is. Questions and ideas: [Discord](https://discord.gg/UMW8yJg7dQ).
