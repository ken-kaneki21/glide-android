# Glide 1.14.0 offline tools private preview

Version code 11014. Android 9 or later, arm64-v8a. This build targets the personal edition of Glide on the LG G6.

| Feature | What you can do in this candidate | Evidence and limits |
|---|---|---|
| Voice cleanup | In Settings, choose Clean voice clip, select a PCM16 WAV up to 30 seconds, compare Original and Cleaned, then save a separate WAV. | Synthetic JVM checks cover attenuation between phrases, steady-level inputs, source preservation and output decoding. Speech mixed with background noise remains audible. Listening quality is unmeasured. |
| Read printed text | In Settings, import eng.traineddata under Read printed text. Select a saved image, tap a recognized line, then copy it or use an available offline English voice. | The English pack read a synthetic line containing letters and digits. A blank fixture produced empty text. Tests used a workstation Tesseract WebAssembly build. Android recognition, rotation and voice availability need device tests. |
| Search a manual | Choose Search a manual, select a UTF-8 text file or an English PDF up to 30 pages and search for words. PDF pages use the same English OCR pack. Results include the source page and passage. | Literal token matching with all query words required. Tests covered page references, absent terms and whole words. Paraphrased Q&A and opening the original PDF at a result are outstanding. |
| Translate lyrics | On the full lyrics page, choose Translate a Hindi line, tap a line, import the three Hindi-to-English files and tap Translate line. Close the dialog to release the WebView. | Local Bergamot inference produced the expected English for three ordinary sentences on Windows. Idioms, songs, native WebView execution, speed and memory on the G6 are unverified. |
| Find a photo | In Settings, choose Find a photo, optionally import mobilenet.tflite, select up to 100 images and search by object label, filename, orientation or dominant colour. Tap a result to open it. | Quantized MobileNet returned military uniform for the Grace Hopper reference portrait on Windows. The Android classifier uses the same model with TFLite 2.14. Results describe a whole image. Searches run over the current selection and do not index a folder in the background. |
| Capture a readable page | In Settings, open Capture a page. The preview can suggest adding light, checking glare or refocusing. Capture manually and save a copy. | Synthetic brightness and malformed-buffer tests passed. Hints use luminance and local contrast. Retake rate, framing, rotation and focus on actual cameras are unmeasured. |
| Push-to-talk player commands | Open Voice controls on the lyrics page, grant microphone access if desired, hold to speak, then confirm a recognized command. The English Vosk pack is required. | Supports play music, pause music, rewind ten seconds and repeat this line. Listening is limited to five seconds. Audio stays in memory. Recognition in the presence of music and actual transport actions are unverified. |
| Search a recording | Transcribe an English or Hindi WAV and enter a spoken phrase. Tap a matching timestamp to hear the clip from that point. | JVM checks cover repeated phrases, offsets and absent phrases. Results exist for this open dialog. There is no persistent cross-recording index. |
| Desk dock | Open Desk dock from Home for the existing landscape clock and music screen. | Existing dock exposed through a new entry. Long-session thermal behavior and visibility at desk distance remain unmeasured. |
| Resume on headphones | Use the Resume action on a real accessory banner when a saved session is available. The user initiates playback. | Existing accessory tests passed. Physical Bluetooth/wired reconnect and queue resume on this candidate remain unverified. |
| Library health | Use Check duplicate audio in Settings for a read-only SHA-256 comparison of 2–30 selected files, up to 256 MiB total. The existing library repair screen remains available. | Finds byte-identical copies. Different encodings and altered tags can produce different hashes for the same recording. |
| Library responsiveness | Library warming now runs before launcher-icon prefetch. Local artist-album lookup compiles its punctuation expression once and normalizes the requested artist once per lookup. | Both changes compile. First display, library readiness, frame times and memory need a matched baseline on the G6. |

## Verification

Gradle release assembly and normal debug unit tests passed. There were 74 tests, zero failures, errors or skips. Lint completed with zero errors, 136 warnings and two hints. The translation adapter's dedicated Chromium smoke test timed out before it produced a result. Android instrumentation, mobile WebView integration and physical-device end-to-end tests were not run in this pass. No phone-side action was taken.

Workstation fixtures used the imported production weights and separate host runtimes. Bergamot 0.4.9 returned **My name is Ram.**, **I need water.** and **It's raining today.** for the three corresponding Hindi sentences. Tesseract.js-core 6.0.0 returned **GLIDE 4827** for synthetic printed text and an empty result for a white image. Windows LiteRT 2.4.1 returned **military uniform** for Matplotlib's Grace Hopper sample. These small checks establish a working model path on the workstation. Accuracy across personal media remains unknown.

## LG G6 follow-up, 4 December 2026

The private 11014 APK was updated in place and verified by installed SHA-256. The release app imported the English OCR pack and read the synthetic image as **GLIDE 4827**. A two-page PDF test stopped when Android accessibility automation could not reach an idle state. PDF search, translation and photo object search still require end-to-end confirmation on this APK.

| Paused navigation workload | 11013 median of three p95 samples | 11014 median of three p95 samples | Janky frames, 11013 then 11014 |
|---|---:|---:|---|
| Library | 18 ms | 13 ms | 5/30 then 1/27 |
| Now Playing | 38 ms | 57 ms | 6/75 then 9/81 |

These short navigation samples establish no general speedup. The timing of Now Playing warrants further measurement. The public Selawik source variant has not been device-tested at this revision.

## Model setup

Extract the separate private model pack ZIP. Import each named file using its tool in Glide. Imports check the complete byte length and SHA-256 before replacing an installed pack. The APK includes the inference libraries. Speech and microphone commands reuse the existing Vosk packs.

| Import file | Bytes | Consumer |
|---|---:|---|
| eng.traineddata | 4,113,088 | Printed English and PDF pages |
| mobilenet.tflite | 4,276,352 | Photo object labels |
| model.hien.intgemm.alphas.bin | 17,141,051 | Hindi-to-English model |
| vocab.hien.spm | 925,436 | Shared vocabulary |
| lex.50.50.hien.s2t.bin | 4,605,984 | Translation shortlist |

## Build and provenance

Use the existing private build runner and fonts. In addition to the existing Vosk inputs, Gradle takes `-PglideToolInputs=<directory>`. Place the following upstream files in that directory and run `python tools/prepare_vision_inputs.py DIRECTORY`. All compiled runtime inputs are digest-checked by Gradle. The model imports are digest-checked separately by the app. The helper uses the local archives and validates them before extraction.

- **Tesseract4Android 4.9.0** supplies tesseract.aar from JitPack under cz/adaptech/tesseract4android/tesseract4android/4.9.0. English weights come from tesseract-ocr/tessdata_fast at 4.0.0.
- **TensorFlow Lite 2.14.0** supplies tflite.aar and tflite-api.aar from Maven Central's org.tensorflow group. Extract only the API classes from the latter to avoid its duplicate Android namespace. MobileNet comes from the TensorFlow 2018-08-02 mobilenet_v1_1.0_224_quant.tgz archive (local archive name mobilenet.zip). ImageNetLabels.txt includes the background label at index zero.
- **Bergamot 0.4.9** supplies the dedicated-worker wrapper, JavaScript glue and WASM from the @browsermt/bergamot-translator npm archive (local archive name bergamot.tgz). Model, vocabulary and shortlist are the hi-to-en 1.0 attachments in Mozilla's Firefox Remote Settings translations-models collection. Imported weights stay outside Git. The private model handoff carries no grant of public redistribution rights.
- Existing third-party notices and licences apply. Additional runtime notices are in licenses/ and app/src/main/assets/third_party/offline_tools/. Any public build requires its own asset and distribution review.

## Installation and recovery

The expected personal certificate SHA-256 is 5160cafdbacc6a5e01f5010ef556d1765e6a751a1a8450eee021c856fab235a3. The separate public Selawik edition has a different signer. Check the installed package, signer, version and available storage before any update. Preserve the installed binary and existing data. An owner-approved in-place update requires the same signer and an acceptable version code. Recovery uses a reviewed revert with the original signer and a higher unused code. Uninstalling would put app data at risk.

