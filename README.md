# Glide

A typography-led launcher, music player and offline toolbox for Android, in the spirit of the Zune HD and Windows Phone. It was built to give an LG G6 a second life.

**1.14.0 is the final release.** No more work is planned, and the code is open for anyone to use, change and share.

**[Download the latest APK](https://github.com/ken-kaneki21/glide-android/releases)** · Android 9 or newer · arm64-v8a · free and open source

## What it does

Glide opens as six pages you swipe between: **live, now playing, home, library, apps and settings**. You can set it as your Home app or just open it as a player.

### Music
- **Player:** gapless playback, queue and play next, lock-screen controls, resume where you left off, speed, sleep timer (minutes, end of song or end of album), ReplayGain levelling, and an optional fade or an experimental overlapping crossfade. "Hi-res (pure)" sends float output with no effects.
- **Library:** artists, albums, songs and genres, search, A–Z jump grid, album wall, favourites, quick list, playlists, saved queues, and pins on Home.
- **Lyrics:** synced lyrics with word-by-word fill, from your own `.lrc` file or LRCLIB. Tap a line to jump to it.
- **Sing:** lowers the centre-panned voice. Full vocal control needs a separated stem pack made on a computer.
- **Mix:** smart DJ, similar songs from your own collection, listening recap, and backup of hearts, playlists and pins.
- **Long recordings:** chapters from CUE sheets, bookmarks and long-form resume.
- **Library care:** a fixer for messy names, a duplicate check and artwork download. Fixes are display-only; your audio files and their tags are never changed.
- **Downloads:** Jamendo (with your own API client ID), a source registry you control, or a direct HTTPS audio link. Only download what you have the right to.
- **Visualizer, screen saver, desk dock, charging dock and a music lock view.**

### Phone
- **Live:** new releases and news for artists you follow, sports, concerts and weather.
- **Maps:** OpenStreetMap search, saved places, dropped pins and route directions.
- **Glide keyboard:** swipe typing, autocorrect and suggestions. It learns on the phone and never uses the network.
- **Zune-style volume panel, lock curtain and recent-apps switcher.** Each is optional.
- **Headphones:** a connection banner with resume and remembered volume, plus your own clip per device.
- **Look:** dark and light themes, Windows Phone accents, nine backgrounds, corner art and optional motion.

### Offline tools (in Settings)
- **Transcribe** an English or Hindi WAV clip up to 30 seconds, then search it and play from a match.
- **Read printed text** from an image, and **search a manual** (text file, or English PDF up to 30 pages).
- **Translate a Hindi lyric line** to English.
- **Find a photo** among up to 100 selected images by object, colour, name or orientation.
- **Clean a voice clip**, comparing original and cleaned before you save a copy.
- **Capture a page** with light, glare and focus hints.
- **Enhance a photo:** lift shadows, stack three frames, or repair a small mark, always on a copy.
- **Voice controls:** hold to say play music, pause music, rewind ten seconds or repeat this line.

Processing for these tools runs on the phone. Some need a model file, which you import once.

## Install

1. Download the APK from [Releases](https://github.com/ken-kaneki21/glide-android/releases) and open it on the phone. Allow installs from your browser or file manager if asked.
2. Open Glide and allow music access. Everything else is optional and asked for when needed.

If another build of Glide signed with a different key is installed, Android will refuse the update. Uninstalling that build deletes its data, so export a backup from **home → mix** first.

## Model files for the offline tools

The app checks each file's size and SHA-256 when you import it, so use these exact versions.

| Tool | File to import | Where to get it |
|---|---|---|
| Transcription, voice controls | `vosk-model-small-en-us-0.15.zip` | [Vosk models](https://alphacephei.com/vosk/models) |
| Hindi transcription | `vosk-model-small-hi-0.22.zip` | [Vosk models](https://alphacephei.com/vosk/models) |
| Printed text, PDF search | `eng.traineddata` | [tessdata_fast 4.0.0](https://github.com/tesseract-ocr/tessdata_fast/raw/4.0.0/eng.traineddata) |
| Find a photo by object | `mobilenet.tflite` | Extract `mobilenet_v1_1.0_224_quant.tflite` from [this archive](https://storage.googleapis.com/download.tensorflow.org/models/mobilenet_v1_2018_08_02/mobilenet_v1_1.0_224_quant.tgz) |
| Hindi lyric translation | `model.hien.intgemm.alphas.bin`, `vocab.hien.spm`, `lex.50.50.hien.s2t.bin` | Hindi–English 1.0 files in Mozilla's Firefox translation models |

## Known limits

- The app was made for one phone, the LG G6. Other phones are untested.
- The published edition uses the free Selawik fonts, and that layout has not had a full visual check on a phone.
- On the G6, the personal edition of 1.14.0 imported the English pack and read a test image. PDF search, translation, object search, voice commands and headphone reconnect still need a full check on a phone.
- Speech recognition, translation and photo labels can be wrong.

Details: [offline tools and test results](docs/OFFLINE_TOOLS_CANDIDATE.md) · [music sources](docs/MUSIC_SOURCE_CATALOG.md) · [transcription](docs/OFFLINE_TRANSCRIPTION.md)

## Privacy

There is no account, advertising or telemetry. Live, maps, artwork, lyrics and downloads contact outside services when used. See [PRIVACY.md](PRIVACY.md).

## Build

You need JDK 25 for the Gradle daemon, the Android SDK (platform 37) and two folders of pinned runtime files described in [offline transcription](docs/OFFLINE_TRANSCRIPTION.md) and [offline tools](docs/OFFLINE_TOOLS_CANDIDATE.md). Gradle checks each file's SHA-256.

```
./gradlew --no-configuration-cache -PglideSpeechInputs=<dir> -PglideToolInputs=<dir> :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

The release build is unsigned; sign it with your own key. If you publish your own version, change `applicationId` in `app/build.gradle.kts` so it can be installed beside this one.

## Licence

Glide's own code is [MIT](LICENSE): use it, change it, share it or sell it, as long as you keep the copyright and licence notice. The keyboard word list is CC BY-SA 4.0, and fonts and libraries keep their own licences. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
