# DJ Fusion Pro — Cross-platform port

## Goal
Preserve the approved DJ Fusion Pro experience and deliver native installable builds for Android, iOS/iPadOS, Windows, macOS, Linux, plus a browser-based web edition.

## Baseline to preserve
- The Android APK release remains available and is not replaced by this port.
- Two decks: A on the left, B on the right; master section and crossfader in the middle.
- Rotary EQ controls, channel faders, jog wheels, waveforms, transport, cues, loops, pads and library.
- Dark charcoal interface; deck accent colours are reserved for Play, Cue and performance pads.

## Recommended architecture
1. Build a shared cross-platform UI in Flutter, with responsive layouts for phone, tablet and desktop.
2. Extract the audio/mixing core behind a stable platform-neutral interface. Reuse portable C/C++ DSP where licensing and platform support permit; keep device audio I/O in platform adapters.
3. Implement platform audio backends separately: Android low-latency output, iOS audio session/output, desktop audio backends, and browser Web Audio. Do not claim feature parity until each backend is tested.
4. Keep file access, audio permissions, background playback, MIDI/HID, and controller support behind platform adapters.
5. Share analysis, BPM/key estimates, waveform data, playlist logic, and mix-state models across targets where practical.

## Delivery stages
- [ ] Inventory existing Android Kotlin, JNI/C++, third-party dependencies, licences and platform-specific APIs.
- [ ] Define shared audio-engine interfaces and cross-platform project structure.
- [ ] Build the Flutter UI shell to match the approved Android layout and colour rules.
- [ ] Port deck loading, playback, seek, volume, EQ, crossfader and master gain.
- [ ] Port waveform, BPM/key analysis, cue/loop/pads, effects and playlists.
- [ ] Add MIDI/HID and controller mapping per platform.
- [ ] Add platform-specific permissions, packaging, signing and release workflows.
- [ ] Test audio latency, sample-rate changes, device routing, interruptions, and stability on real hardware for every platform.

## Important constraints
- The existing Android app is Kotlin/Android and cannot simply be packaged for iOS, Windows, macOS, Linux or browsers.
- Browser audio has different latency, file access and background-playback constraints from native apps.
- iOS and desktop builds require platform-specific signing/toolchains; GitHub Actions can build many targets, but Apple signing and real-device validation require suitable credentials and hardware.
- A successful CI build proves compilation only, not reliable DJ audio performance.
- The current Android APK remains the baseline until the cross-platform builds reach feature parity.
