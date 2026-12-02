# Glide music source catalog

Open **Library → download music**. Choose Jamendo, Source registry or Direct link.

- **Jamendo** uses the official Tracks API. Enter your own API client ID in the dialog, search by track or artist, select a result and choose Download. Glide checks the track’s download flag again by ID immediately before transfer. The client ID stays in the open dialog. [Jamendo Tracks API](https://developer.jamendo.com/v3.0/tracks)
- **Source registry** loads a versioned HTTPS index you control, lets you choose a provider and searches its API. The provider resolves the selected ID to the current authorized audio URL on demand.
- **Direct link** retains the existing authorized-file workflow. All three modes use the existing Android storage and library path. Android 9 asks for an internal shared Music folder.

## Source registry protocol

A registry is UTF-8 JSON. Search and resolve endpoints are absolute or relative URLs on the registry origin. Endpoints use HTTPS and carry no preset query string. Responses return HTTP 200 without redirects. Examples:

```json
{"version":1,"sources":[{"name":"My catalogue","search":"/tracks","resolve":"/track-download"}]}
```

`GET /tracks?q=example&limit=24` responds with:

```json
{"tracks":[{"id":"track-1","title":"Example","artist":"Artist","license":"CC BY 4.0","download_allowed":true}]}
```

`GET /track-download?id=track-1` responds with:

```json
{"id":"track-1","download_allowed":true,"download_url":"https://files.example.org/track-1.flac"}
```

Serve only recordings you have authority to offer. Each result has an explicit approval flag and licence. The selected recording ID and permission must match at resolution. Search returns at most 24 accepted entries from the first 24 rows, and each response is capped at 512 KiB. The native downloader follows bounded HTTPS redirects and inspects the resulting audio before publication.

## How this maps to the requested upstream architecture

SpotiFLAC loads provider registries and prioritizes installed extensions. BitChord loads a module index and resolves a stream separately from track metadata. Glide follows that registry → provider → search → track ID → resolve → native transfer sequence. Glide’s registry is declarative. Upstream SpotiFLAC Rust/JavaScript extension packages and BitChord QuickJS modules have different wire formats and runtime APIs. Existing third-party packages from either application will not load. Upstream source was reviewed for behavior and the implementation is original. [SpotiFLAC source](https://github.com/spotiflac-app/spotiflac) · [BitChord source](https://github.com/kushagrasinghx/BitChord) · [Pinned-source comparison](MUSIC_DOWNLOADS.md)

This preview has one active download and no background resume. The Jamendo integration requires a client ID; the automated Jamendo fixture checks parsing, request construction and explicit download permission. It does not contact Jamendo. A separate localhost HTTPS fixture exercises the registry, search, resolve, redirect, byte-exact WAV transfer and permission revocation. Android media publication and Compose gestures still require Android runtime coverage. See [phone acceptance](PHONE_ACCEPTANCE.md).
