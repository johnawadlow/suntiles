# Suntiles

A calm, no-score, no-fail **Mid-Century Modern match-3 fidget game** for Android, inspired by Palm Springs architecture, glazed Heath Ceramics stoneware, and warm jazz harmony.

Built in pure **Kotlin + Jetpack Compose** with a real-time procedural audio engine—zero external audio files, zero third-party UI libraries, zero ads or timers.

## Highlights

- **Zen Match-3 Loop:** A 7×9 portrait grid with no score, no lives, and no fail state. Automatic smooth shuffle if the board ever runs out of moves.
- **2×2 Sunburst Special:** Matching any 2×2 square forges a neutral ceramic Sunburst tile inlaid with brushed brass (or antique bronze in Night Mode). Swap it onto any color to clear all tiles of that color in a calm radial ripple—or swap two Sunbursts for a Twin-Color Sunwash.
- **Mid-Century Ceramic Craft:** Subtle matte ceramic depth in pure Jetpack Compose `Canvas`—recessed travertine/basalt tray, whisper grout wells, fired ceramic footing, directional light, and kiln-chamfered edges (zero glossy bubbles).
- **Palm Springs After Dark:** Dedicated Dark Mode (`Day | Night | System`, defaulting to `System`) with warm 2700K architectural lighting, Night Velvet tile glazes, three evening skies (*Midnight Pool*, *Desert Dusk*, *Walnut Lounge*), and zero-flash night launches.
- **Live Procedural Jazz Audio & Haptics:** Five tile colors map to five diatonic F-Major jazz chords (`Dm9`, `Gm9`, `Fmaj9`, `Am7(11)`, `C9sus`) played on a pure-Kotlin Rhodes synthesizer into a 441 ms stereo tape delay, with octave variety, 2.5-octave Sunburst harp ripples, an experimental generative 68 BPM backing groove driven by unsynced sine-wave LFOs, and calm `VibrationEffect` haptics.
- **Live-Preview Options Sheet:** Mix and match tile palettes, sky gradients, Day/Night mode, pop pacing (`Crisp` / `Relaxed` / `Slow Drift`), and independent Music / SFX / Haptics toggles while watching the board update live.

## Building Locally

Requires Android Studio (or JDK 17+ and Android SDK 35).

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

The debug APK outputs to `app/build/outputs/apk/debug/app-debug.apk` and can be installed over USB with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Project Layout

- `app/src/main/java/com/wadlow/fidgetgames/game/` — pure-Kotlin `BoardEngine` (7×9 matching, 2×2 Sunburst, collapse/refill) and `GameController`
- `app/src/main/java/com/wadlow/fidgetgames/audio/` — real-time 44.1 kHz PCM `SoundSynthesizer`, `GrooveEngine`, `DrumSynth`, `BassSynth`, and `AudioTrack` host
- `app/src/main/java/com/wadlow/fidgetgames/ui/` — Jetpack Compose ceramic board renderer, live-preview `OptionsSheet`, `SuntileSettings`, `Palette`, and `HapticsEngine`
- `docs/` — design briefs and playtest notes across iterations
