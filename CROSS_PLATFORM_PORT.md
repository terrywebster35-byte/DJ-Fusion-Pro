# DJ Fusion Pro — Cross-platform port

## Goal
Preserve the approved DJ Fusion Pro experience and prioritise native installable builds for Windows PC and iOS/iPadOS, while retaining Android as the reference release. Other platforms are deferred.

## Baseline to preserve
- The Android APK release remains available and is not replaced by this port.
- Two decks: A on the left, B on the right; master section and crossfader in the middle.
- Rotary EQ controls, channel faders, jog wheels, waveforms, transport, cues, loops, pads and library.
- Dark charcoal interface; deck accent colours are reserved for Play, Cue and performance pads.

## Recommended architecture
1. Port the existing Android interface faithfully into a shared Flutter UI for iOS/iPadOS and Windows. Treat the current MainActivity layout and FusionStyle palette as the visual specification; do not redesign or simplify it.
2. Extract playback, mixing, EQ, pitch, cue/loop, waveform and analysis logic behind a stable platform-neutral interface. Reuse portable C/C++ DSP where licensing and platform support permit; replace Android MediaPlayer/MediaCodec/Equalizer/MediaExtractor with native iOS and Windows audio backends.
3. Implement and validate iOS AVAudioEngine/Audio Session and Windows WASAPI backends. Keep latency-sensitive deck playback and mixing in native audio code; do not rely on a generic UI audio plugin for beatmatched DJ playback.
4. Keep file access, audio permissions, background playback, MIDI/HID, and controller support behind iOS and Windows platform adapters.
5. Share BPM/key analysis, waveform data, playlist logic, and mix-state models across iOS and Windows where practical.

## Streaming services (all platforms)

Target a single Streaming Library in the shared UI, with provider-specific adapters and a unified search/library view. The planned providers are:
- Spotify
- Apple Music
- TIDAL
- SoundCloud
- Beatport

Provider support is conditional on written/API/SDK approval and the provider's current terms. Do not scrape websites, extract stream URLs, record/copy protected streams, or claim a provider is integrated until credentials, approval and playback tests are complete. The UI must show which provider a track comes from and its playback restrictions.

Important provider-specific gates:
- Spotify: use only an approved DJ integration route and permitted playback. Spotify's current support page describes DJ-software mixing, but developer terms still prohibit unauthorized copying/stream-ripping. Confirm eligibility and commercial permissions before shipping.
- Apple Music: use MusicKit for catalog access and playback only as its terms permit. Apple prohibits downloading/modifying MusicKit content or synchronizing it with other content unless explicitly allowed. Do not run stem separation on Apple Music streams.
- TIDAL: pursue the official DJ integration/partner route and required subscriber DJ entitlement; no unofficial stream access.
- SoundCloud: API access requires registration and its terms restrict building an aggregated on-demand streaming service without explicit licensing. Do not use SoundCloud API audio as input to stem-separation/AI processing.
- Beatport: apply for the appropriate partner access. Its current program distinguishes catalog/preview API access from DJ SDK access for full-track playback; SDK access is selective and eligibility-based.

For every provider, ship a graceful "connect provider" state until approval and credentials are available. If a provider does not grant DJ playback rights, offer catalog linking/metadata only where permitted rather than pretending tracks can be loaded into decks.

## Desktop stem separation

Add on-device stem separation to the desktop editions (Windows, macOS and Linux) for user-owned/local audio files:
- Integrate the existing Demucs-derived native engine behind a desktop audio-processing interface after reviewing its exact licence and dependencies.
- Support vocal, drums, bass and other stems first; expose guitar/piano only if the selected model supports them.
- Provide CPU fallback and optional GPU acceleration where supported; show progress, cancellation, output location and clear resource requirements.
- Keep the original file unchanged and write separated stems to a user-selected folder.
- Make stem separation an explicitly local-file feature. Do not feed streaming-service audio into it unless that provider has expressly licensed/authorized that exact use.
- Validate output quality, memory use, speed, and stability on representative Windows, macOS and Linux hardware before release.

## Delivery stages
- [ ] Inventory existing Android Kotlin, JNI/C++, third-party dependencies, licences and platform-specific APIs.
- [ ] Define shared audio-engine interfaces and cross-platform project structure.
- [ ] Build the Flutter UI shell to match the approved Android layout and colour rules.
- [ ] Port deck loading, playback, seek, volume, EQ, crossfader and master gain.
- [ ] Port waveform, BPM/key analysis, cue/loop/pads, effects and playlists.
- [ ] Build and test Windows desktop first, then iOS/iPadOS, against the Android reference screen and behaviour.
- [ ] Port local-file stem separation to Windows with CPU fallback and optional GPU acceleration.
- [ ] Add approved provider integrations for Spotify, Apple Music, TIDAL, SoundCloud and Beatport on iOS and Windows; leave unapproved providers disabled with clear status.
- [ ] Add MIDI/HID and controller mapping on Windows and iOS where supported.
- [ ] Add platform-specific permissions, packaging, signing and release workflows.
- [ ] Test audio latency, sample-rate changes, device routing, interruptions, and stability on real hardware for every platform.

## Important constraints
- The existing Android app is Kotlin/Android and cannot simply be packaged for iOS, Windows, macOS, Linux or browsers.
- Browser audio has different latency, file access and background-playback constraints from native apps.
- iOS and desktop builds require platform-specific signing/toolchains; GitHub Actions can build many targets, but Apple signing and real-device validation require suitable credentials and hardware.
- A successful CI build proves compilation only, not reliable DJ audio performance.
- The current Android APK remains the baseline until the cross-platform builds reach feature parity.
