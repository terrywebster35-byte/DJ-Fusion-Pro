# DJ Fusion Pro — iOS and Windows engineering plan

## Non-negotiable product requirement
The Android release is the visual and behavioural reference. The iOS and Windows editions must reproduce the same DJ Fusion Pro product, not a reduced demo or a new design. Preserve Deck A left, master mixer centre, Deck B right, dual waveforms, jog wheels, transport, cue/hot-cue pads, loop controls, EQ, channel faders, crossfader, FX, library/playlist and the restrained charcoal palette.

## Existing Android implementation (verified from source)
The current app is a native Android Activity written in Kotlin (MainActivity.kt, approximately 92 KB). It relies on Android Views, MediaPlayer/PlaybackParams, Android Equalizer/BassBoost/PresetReverb, MediaExtractor/MediaCodec, Android URI/file-picker APIs, Android MIDI APIs and Android-specific lifecycle/preferences. Stem separation is a separate Android pipeline using MediaCodec decoding and a JNI wrapper around the Demucs Android engine.

These classes cannot be compiled for iOS or Windows. Repackaging the APK is not a port. The Android APK and its main branch must remain unchanged.

## Selected port architecture
Use Kotlin Multiplatform with Compose Multiplatform for shared application state and UI, with native platform audio backends:
- Shared Kotlin: deck state, transport commands, playlist/automix state, cue and loop state, BPM/key display models, waveform data models, mixer controls, and UI layout/theme.
- Compose Multiplatform: recreate the existing screen faithfully with adaptive sizing for Windows desktop and iPhone/iPad. Match the Android reference layout and colours; do not redesign it.
- Audio abstraction: define a platform-neutral DeckAudio interface for load, play, pause, seek, position, duration, pitch, gain, EQ, effects, and disposal. Keep crossfade/master calculations in shared mixer logic.
- Windows backend: native Windows audio output (WASAPI) with a real-time mixing callback, independent deck decoders, sample-rate/device selection, and MIDI support.
- iOS backend: AVAudioEngine/AVAudioPlayerNode (or a custom AudioUnit graph where needed), audio-session handling, route changes, interruptions, and background/lock-screen policy.
- Shared DSP: move reusable DSP/analysis into a portable C++ library only after separating it from Android JNI and Android media decoding. Build the same source for Windows and iOS.
- File access: platform-specific pickers and security-scoped access on iOS; normal file dialogs on Windows.

## Audio correctness requirements
Do not implement deck mixing by independently setting each player's volume if that causes crossfade law or timing drift. The final engine must mix both decks on a common audio clock. Pitch/time-stretch must be explicitly implemented and measured; simple playback-rate changes are not professional time-stretch. Sync must use beat grids and phase alignment rather than BPM-number matching alone. EQ/FX must be implemented in the audio graph and verified at multiple sample rates.

## Stem separation
The existing Android StemSeparator.kt is not portable: it uses MediaCodec, Android Context/Uri and an Android-specific JNI engine. Reuse the model/algorithm only after auditing its dependencies and separating audio decode, model inference and file output. Windows desktop can use CPU inference first, with optional GPU support later. iOS stem separation is not in the current target request. Never process protected streaming-service audio unless that provider expressly authorizes it.

## Platform build/test matrix
- Windows: compile and package x64 desktop app on a Windows CI runner; unit tests for shared state and audio math; integration tests for file decode, dual-deck playback, mixer, MIDI and stem separation; physical-device audio latency and routing tests.
- iOS: compile simulator and device targets on macOS CI; unit tests for shared state and audio math; simulator UI smoke tests; signed device build and real iPhone/iPad tests for audio session, route changes, interruptions, file access and latency.
- Android regression: keep the existing Android workflow and APK as the reference; do not replace it during the port.

## Acceptance checklist
- [ ] Pixel/layout comparison against the approved Android reference at phone, tablet and desktop sizes.
- [ ] Both decks load supported local audio independently.
- [ ] Both decks play simultaneously without drift or glitches.
- [ ] Seek, cue, hot cues, loops and pitch operate correctly.
- [ ] EQ, FX, per-deck gain, channel faders, master gain and crossfader operate in the shared mix engine.
- [ ] Waveforms and track metadata remain synchronized with playback.
- [ ] Playlist and automix transitions work on the shared audio clock.
- [ ] Windows MIDI/controller enumeration and mapping.
- [ ] iOS audio interruptions, Bluetooth/wired route changes and file permissions.
- [ ] Windows stem separation works on local files and reports progress/cancellation.
- [ ] CI build and automated tests pass; physical-device testing recorded separately.

## Delivery policy
Do not label either platform as working until its application compiles, tests pass, and the core two-deck playback/mixing path is exercised on real hardware. Do not mark streaming providers as integrated until official developer access and DJ playback permissions have been granted and tested.
