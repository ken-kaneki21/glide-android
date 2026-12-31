# Offline features for Glide

[Current implementation, scope and test results for all twelve items](OFFLINE_TOOLS_CANDIDATE.md)

Glide gives an LG G6 a second life as a music player and pocket audio tool. This design builds on version 11013. The seven proposals below describe future behavior. Each row identifies the first useful interaction and an observable test. Model support, quality and performance on Android 9 ARM64 need evidence for each feature.

## Seven new workflows

| Feature | Where it belongs and what the user does | First implementation and acceptance check |
|---|---|---|
| Clean up a voice clip | Under audio tools, choose one WAV, process it, switch between Original and Cleaned at the same timestamp, then save a copy. | Reuse the bounded WAV reader. Evaluate a licensed speech denoiser on clean speech and the same speech mixed with noise. Check speech intelligibility, processing time, memory and cancellation. |
| Read text from a saved image | From the photo screen, pick a screenshot or label, select a recognized line and tap Copy or Read aloud. | Start with printed English. Evaluate exact matches for serial numbers separately from prose. Test rotated input and a blank image. Offer read-aloud only if a local voice is available. |
| Find an answer in a manual | Import a text-based PDF, ask a question and open the matching passage on its original page. | Index passages locally with page references. Compare keyword search with a compact semantic model on paraphrases, exact part numbers and questions absent from the manual. Count correct pages and misleading answers. |
| Translate one line | Tap a lyric or select text, choose a supported language pair and show the translation beside the original. | Evaluate one direction first, such as Hindi to English. Verify pack licence and offline operation. Have a bilingual reader check names, negation and idioms before claiming translation quality. |
| Find photos by description | Select one folder and search for something visible, such as a red bicycle. | Index thumbnails on demand. Compare results against labelled photos and filename search. Measure top-five retrieval, indexing time and index size. Removing the folder should remove its index entries. |
| Help capture a readable page | Open the existing camera workflow and show one actionable hint, such as Move closer or Hold steady. The user takes the photo. | Start with blur, highlight and page-size measurements. Compare retake rate and text readability with hints enabled and disabled on the same pages. Include glossy paper and dim light. |
| Push to talk | Hold a player control, speak a command such as “repeat this line,” release and see the recognized action. | Limit the first vocabulary to existing player actions. Microphone permission belongs at first use. Test unrelated speech, cancellation, playback leaking into the mic and release-to-stop. Track unintended actions separately from missed commands. |

## First candidate for implementation

Voice cleanup fits the existing audio workflow and can be judged by listening to the same sentence at the same volume. Start with the existing PCM16 WAV limits of 30 seconds and 8 MiB. Keep the source untouched. Generate a separate temporary result and enable Save copy after processing succeeds. A failed replacement should leave the previous result playable. Closing the tool should cancel the job and release the model. Keep processing outside the music playback path.

The earlier research identifies GTCRN as a candidate. Before shipping, verify the exact checkpoint, licence, runtime, supported operations and actual memory use. Use an original clean recording plus reproducible fan noise and background speech at documented levels. Preserve the clean reference, report distortion on clean input and compare loudness-matched outputs. Keep listening judgments separate from automated checks. A smaller file or louder voice alone does not establish better speech quality.

[Existing model and runtime research](LOCAL_AI_RESEARCH.md) · [Current audio input and model handling](OFFLINE_TRANSCRIPTION.md)

## Five earlier improvements to retain

| Improvement | Existing starting point | Smallest useful verification |
|---|---|---|
| Search inside recordings | English/Hindi file transcription. Keeping transcripts would introduce a new storage choice. | Opt in to indexing one clip, find a phrase, tap through to its timestamp, then remove the index and verify deletion. |
| Desk music dock | Existing ambient and screensaver views. | Make the track title and playback controls readable at desk distance and measure heat over 30 minutes. |
| Resume from a headphone connection | Existing connection banner and manual accessory actions. | Offer a saved album or recording when available. Verify that connecting alone leaves playback and volume alone. |
| Library health check | Existing library repair screen. Inspect its checks before adding any. | Run a read-only scan against deliberate duplicate files, missing artwork and mismatched lyric sidecars. Show findings before any edits. |
| Faster library and navigation | On the G6, median activity launch was 215 ms on 11009 and 360 ms on 11013 across three runs each. | Time first display separately from a successful Library search. Profile the measured delay before changing code. |

## Release evidence

For a model-backed feature, record the fixture licence, runtime and model hashes, exact phone/build, input length, cold load, warm processing time, sampled memory and failures. Use synthetic or consented inputs throughout. Store weights separately from public Git. Give each feature its own supported-language list. Device performance and model licences cannot be inherited from another feature.

For the public GitHub edition use Selawik. Preserve the personal edition's existing font resources and signing identity. A proposal becomes a visible tool after its useful path works; test the actual screen and export behavior before advertising it.
