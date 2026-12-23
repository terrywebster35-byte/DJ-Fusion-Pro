# DJ Fusion Pro

**One Platform. Every DJ.**

DJ Fusion Pro is a cross-platform DJ software project. The first milestone is an Android two-deck audio-mixing prototype; the longer-term roadmap includes a professional Windows application, four decks, waveform and track analysis, effects, recording, and broad MIDI/HID controller support.

## Current status

This repository starts with an Android prototype that provides:
- Two independent audio decks
- Android audio-file selection
- Play and pause controls per deck
- Independent deck volume controls
- A crossfader-style blend control
- A GitHub Actions workflow to build a debug APK

This is an early prototype, not yet a professional DJ system. Beat matching, scratching, cue points, effects, recording, waveform analysis, and hardware-controller integration are planned milestones.

## Build

Open this project in Android Studio, allow Gradle to sync, then run the `app` configuration on an Android device or emulator.

GitHub Actions builds a debug APK on pushes and pull requests. The APK is published as a workflow artifact when the build succeeds.

## Roadmap

1. Android two-deck playback prototype
2. Transport controls, cueing, and track-position displays
3. Accurate low-latency audio engine
4. MIDI Learn and controller profiles
5. Four decks, loops, hot cues, EQ, and effects
6. Windows desktop application
7. Track analysis, recording, and advanced features

## Controller compatibility

The goal is broad support for MIDI-capable DJ controllers through configurable mappings. Compatibility cannot be promised for every device: some controllers use proprietary HID protocols, vendor drivers, or device-specific integrations. Each model will need testing.

## License

No license has been selected yet. All rights are reserved unless a license is added to this repository.
