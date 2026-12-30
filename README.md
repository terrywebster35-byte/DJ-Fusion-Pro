# DJ Fusion Pro

**One Platform. Every DJ.**

DJ Fusion Pro is an original Android two-deck DJ mixing app prototype. The current build is focused on local audio playback and hands-on mixing controls.

## Implemented in the Android build

- Two independent audio decks with Android file picker support
- Per-deck play/pause, track position and seek controls
- Animated spinning vinyl for each deck while its track is playing
- Embedded album artwork displayed in the centre of each deck record; deck-specific fallback artwork when a file has no embedded picture
- Audio-derived scrolling waveform with touch-to-seek
- Approximate BPM and musical-key analysis
- Pitch/tempo adjustment and key-lock mode
- Master deck selection and estimated BPM sync
- Cue, four hot-cue slots and loop in/out
- Per-deck volume and channel faders
- Equal-power crossfader and 10-second Automix
- Multi-track playlist queue and automatic transitions
- Three-band EQ controls, bass boost and reverb (availability depends on Android audio-effect support)

## Important limitations

This is not yet a finished professional DJ platform. The following are not implemented in this Android build:

- On-device AI stem separation (the disabled controls remain placeholders until the model runtime and audio pipeline are integrated and tested)
- Direct in-app streaming or account integration with Spotify, Apple Music, TIDAL and other providers; service links open the provider externally
- Audio recording/export
- Advanced jog-wheel relative/absolute mapping, MIDI 2.0 and HID controller support and hardware compatibility
- A dedicated low-latency mixing engine, beat-grid detection, reliable phase-locked sync, or high-quality time-stretching
- Windows desktop application and four-deck mode

BPM and key detection are estimates and should be checked by ear. Audio effects and playback behaviour can vary between Android devices. The APK is built by GitHub Actions; a successful build confirms compilation, not physical-device testing.

## Build

The GitHub Actions workflow builds a debug APK on pushes to the main branch. The APK is uploaded as a workflow artifact.

## Project status

The Android two-deck prototype is actively being developed. The implemented items above should not be confused with the future features listed under limitations.

## License

No license has been selected yet. All rights are reserved unless a license is added.


### Pioneer DDJ-200 automatic controller profile

The controller layer now detects a connected device whose reported product/name contains `DDJ-200` and activates the built-in Pioneer DDJ-200 mapping. The profile uses the published MIDI channel layout for the two decks, mixer and performance pads. It maps play/pause, cue, sync, tempo, channel faders, EQ, crossfader, jog movement and performance pads. Unknown controllers continue to use the generic MIDI Learn mappings.

The DDJ-200 profile is based on the official [DDJ-200 MIDI message list](https://downloads.support.alphatheta.com/software_info/dj-controllers/DDJ-200/DDJ-200_MIDI_Message_List_E2.pdf). Hardware testing is still required to fine-tune jog sensitivity and verify the Bluetooth/USB connection path on the target Android device.
