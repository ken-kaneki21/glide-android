# Glide 1.14.0

A Zune-style launcher, music player and offline toolbox. For Android 9 or newer on arm64-v8a phones.

**This is the final release.** Glide is open source under the MIT licence, so anyone can use it, change it and share it. The bundled fonts, keyboard word list and libraries keep their own licences, listed in [THIRD_PARTY_NOTICES.md](https://github.com/ken-kaneki21/glide-android/blob/main/THIRD_PARTY_NOTICES.md).

## New since 1.13.2

- **Read printed text** from a saved image, then copy a line or hear it.
- **Search a manual:** find words in a text file or an English PDF of up to 30 pages.
- **Translate a Hindi lyric line** to English on the phone.
- **Find a photo** among selected images by object, colour, name or orientation.
- **Capture a page** with hints for light, glare and focus.
- **Clean a voice clip** and compare it with the original before saving.
- **Voice controls** in lyrics: hold to say play music, pause music, rewind ten seconds or repeat this line.
- **Search a recording** after transcribing it, and play from the match.
- **Check duplicate audio**, a **desk dock** shortcut on Home, and **resume** from the headphone banner.

Glide's player, library, synced lyrics, mixes, live page, maps, keyboard, volume panel and lock curtain are all included. The [README](https://github.com/ken-kaneki21/glide-android/blob/main/README.md) lists every feature and where to get the model files that some offline tools need.

## Install

Download `Glide-1.14.0-public-arm64.apk` below, open it on the phone and allow the install.

**If you installed 1.13.2 from GitHub, this can't update it**, because this version has a new signing key. In Glide, use **home → mix → export backup**, uninstall 1.13.2, install this version and import the backup. The backup covers hearts, playlists, pins, lyric timing and appearance; other app data is lost.

## Tested, and not tested

- All 74 unit tests passed for this source. The APK's signature, fonts and contents were checked.
- This exact APK has not been run on a phone yet. The personal edition of 1.14.0, which uses different fonts, runs on an LG G6.
- PDF search, translation, object search, voice commands and headphone reconnect have not had a full check on a phone.

## Verify the download

- APK SHA-256: `901329a60e23454fe06758cf60569db52bd37a4e8ce9b3f250aa5e3ea40c227b`
- Signing certificate SHA-256: `29eeee0766870241a5d46b71c967925f76f3941d2d97dcc8326aaff4b3ea8ae2`
