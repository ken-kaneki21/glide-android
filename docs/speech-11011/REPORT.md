# Glide 11011 private speech candidate

2 December 2026. Runtime code d28f1b2b01acbbc66eb93f1476383b64b270a46b. Built from the reviewed public source with the existing private font and signing overlay. Draft PR #1 was open at a52e55797a16eac87441ff12ac97e77b1fd856ea. This continuation is local.

| Language / engine | Clean WER / CER | Noisy WER / CER | Clean RTF | Load s | Peak process MiB | Model MiB |
|---|---|---|---:|---:|---:|---:|
| English Vosk | 19.9% / 12.6% | 51.9% / 41.3% | .170 | .416 | 208 | 39.3 |
| Hindi Vosk | 13.0% / 5.6% | 27.9% / 19.4% | .145 | .507 | 309 | 42.4 |
| English Whisper Tiny Q5_1 | 17.3% / 7.0% | 28.8% / 13.8% | .086 | .066 | 165 | 30.7 |
| Hindi Whisper Tiny Q5_1 | 109.1% / 125.6% | 101.9% / 107.5% | .090 | .064 | 169 | 30.7 |
| Kannada Whisper Tiny Q5_1 | 137.7% / 111.0% | 158.2% / 163.4% | .069 | .071 | 171 | 30.7 |

Windows AMD64 family 25 model 80, Python 3.10, NumPy 2.2.6. Vosk Windows 0.3.45 and pywhispercpp 1.5.1 CPU. Eight human recordings per language, eight distinct prompts per language, with male and female metadata. Distinct speaker IDs are unavailable. Each clip was decoded clean and with deterministic white noise at 12 dB. Real-time factor is decoding seconds divided by audio seconds. Windows peak working set includes the Python process and file preparation. Timing comes from one workstation pass. No Snapdragon timings were collected.

The fixed gate required WER at most 50%, CER at most 25%, eight nonempty expected-script results, and exact normalized historical English smoke output. Vosk passed both available languages. Whisper English returned “Go forward 10 meters.” versus the reference “go forward ten meters”. Both express the same command, but number expansion was outside the frozen normalization. For Kannada, zero clean results had majority Kannada letters. The first result was an unrelated English sentence. Insertions can take WER above 100%. No official Kannada Vosk pack was located. Kannada and OCR are deferred. Speech quality on conversational, accented, code-switched and natural noisy audio is unmeasured.

Recordings and references are from Google FLEURS, CC BY 4.0, revision 70bb2e84b976b7e960aa89f1c648e09c59f894dd. Fixtures are converted to 16 kHz mono PCM16, and noise is a derived test condition. Per-clip JSON files alongside this report include references, outputs, prompt IDs, hashes and timings. The historical command is the CMU PocketSphinx goforward fixture. [FLEURS](https://huggingface.co/datasets/google/fleurs) · [Licence](https://creativecommons.org/licenses/by/4.0/) · [Protocol](../../tools/speech_eval/PROTOCOL.md)

## Operation and verification

Select the speech language, import its official ZIP and choose a PCM16 WAV up to 30 seconds. English uses small-en-us-0.15 (68 MiB installed), Hindi small-hi-0.22 (79 MiB installed). Both carry Apache 2.0 per the upstream catalogue. Their SHA-256 values are in the corresponding vosk JSON result. Both model directories coexist; importing a corrupt or wrong-language file preserves the prior model. Cancelled/failed input retains the last successful transcript in the open dialog. Removing one language removes only its files. The legacy English installation remains discoverable. [Model downloads](https://alphacephei.com/vosk/models)

60 normal Gradle JVM tests passed with zero skips, failures or errors, including import of the actual Hindi ZIP, interruption, recovery, WAV conversion and independent removal. Release and Android test APK assembly passed. Lint recorded zero errors, 128 warnings and two hints. One new UsableSpace warning reflects the conservative free-space check, which can decline an import when Android could reclaim cache. Eight instrumentation methods compiled. Android UI, picker, native Hindi, airplane-mode operation and playback coexistence were unexecuted because the workstation has no AVD/system image. Earlier English G6 evidence applies only to 11009. [Build and signature](android.json)

Private candidate com.gharaudio.launcher, version 1.13.0-speech-preview / 11011, minimum API 28, target API 37, arm64-v8a only. Inspection found libvosk and JNA and no model weights. APK SHA-256 67acfb226bb8296cdd2eebda87124f06b4d03ec01737428ddbbf929674559091. No device access, spending or public publication occurred.

## Later device acceptance and recovery

Before a future update record model, chipset, Android API, supported ABIs, installed version, free space and signer. Preserve and hash the installed APK and available app export. Verify that the candidate signer matches and its version permits an in-place update. Preserve the current install if any check fails. Recovery after upgrade requires a reviewed revert signed by the same key at a higher unused version code. Never uninstall to downgrade. The prior source bundle is stored beside this candidate's source directory.

On each eligible phone independently, verify import, both languages offline, wrong pack, cancellation, recovery, language switching, library navigation and playback continuity. Measure cold model construction and warm recognition separately with the same recordings, sample process PSS, record thermals and repeat conditions. Preserve results by device. Physical verification is outside this run.
