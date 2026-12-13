# Fidget Games — Design & Usability Brief

## Iteration 1 (Locked — 2026-12-12)

**North Star:** A pocket worry-stone disguised as a match-3. Every swipe should feel quiet, matte, and effortless—zero pressure, zero chrome, zero visual noise.

### Visual Direction & Palette
- **Mood:** Calm twilight matte (Weather Tiles dusk sky, not glossy candy).
- **Canvas:** Deep matte slate `#141821` (avoids harsh pure-black OLED smear in dim rooms), full edge-to-edge with no heavy frame.
- **Tile Geometry:** Soft rounded squares (`10dp` corner radius, `6dp` gutters). Flat matte fill with a subtle `1dp` top-edge specular tint (`#FFFFFF` at 8% alpha) so tiles read like soft keycaps without drop-shadow clutter.
- **5-Color Dusk Palette** (separated by both hue and luminance for low-brightness and color-vision legibility; maps cleanly to a 5-note jazz maj9 voicing in Iteration 3):
  - **Amber Dusk** `#E6B85C` — bright warm
  - **Terracotta** `#C95B48` — deep warm
  - **Seafoam Mist** `#76C2BC` — bright cool
  - **Twilight Cobalt** `#4E74C4` — deep cool
  - **Orchid Haze** `#B97DB5` — muted mid-violet

### Grid & Mobile Ergonomics
- **Grid:** 7×7 (hits ~49dp tiles on modern 412dp portrait phones with `16dp` side margins and `6dp` gutters).
- **Placement:** Square grid positioned slightly below vertical center (~56% down, clear of the bottom gesture bar) so most tiles sit inside a relaxed one-handed thumb arc.

### Interaction & Touch Feel
- **Short Directional Flick (Primary):** Commit swap once thumb travels ~30% of a tile width (~16dp).
- **Tap-then-Tap (Secondary):** Tapping a tile scales it softly (`1.06×`) with a crisp light ring; tapping an adjacent tile swaps.
- **Invalid Swap:** Gentle elastic nudge-and-return (~140ms out and back). No red flash, no shake-scold.
- **Haptics (Silent Audio):** Subtle tick on swap commit (`CLOCK_TICK`); soft confirmation pulse on match clear (`CONFIRM`); skip harsh reject buzzes.

### Zen Loop Rules
- **Clean Open:** Initial board spawns with zero pre-existing matches and at least one valid move.
- **Deadlock Handling:** Detect zero valid moves after every settle, pause `350ms`, then gently fade-shuffle into a fresh valid board. No modal, no toast, no button.
- **Zero Chrome:** No score, timer, move counter, header bar, or settings gear.

---

## Persistent Design Tensions & Future Iterations

### Core Tension: Calm vs. Variety Over Time (Director Note — 2026-12-12)
> "Zen is nice, but in time the sparse visual noise might become boring. We need variety over time — not something to worry about in Iteration 1, just a real creative problem to solve."

Seeds held by Design & Usability Lead for Iteration 2+:
1. **Slow atmospheric palette drift** across sessions or time-of-day (Weather Tiles mood shifts without adding visual clutter).
2. **Understated spatial payoff** for 4+/L/T matches (soft radial ripple washes or calm geometric clears instead of noisy explosions).
3. **Evolving harmonic seasons** in Iteration 3 (different jazz chord voicings/modes so the board feels subtly fresh each time you pick it up).

### Iteration Roadmap
- **Iteration 1 (Shipped):** Tactile core — 7×7 grid, 5 dusk colors, swipe + tap-to-swap, 3+ match clearing (rows/cols/intersections), gravity drop + top refill, cascades, crisp transitions (150–220ms), native haptics, silent deadlock auto-refresh.
- **Iteration 2 (Now — Suntile):** Palm Springs Mid-Century light aesthetic, 7×9 portrait grid, deliberate calm `VibrationEffect` haptics, early pure-Kotlin Fmaj9 jazz-chord audio with floating ambient tape delay, and whisper-subtle mute control.
- **Iteration 3+:** Calm special cubes / match payoffs (4-in-a-row, 2×2, L/T) and evolving harmonic/atmospheric variety over time.

---

## Iteration 2 — Suntile (Locked — 2026-12-13)

**App Name:** `Suntile` (retains `com.wadlow.fidgetgames` package and `applicationId` for seamless in-place updates).

### Visual Direction & Palm Springs Palette
- **Canvas:** Warm Desert Sand `#EAE0D0`, edge-to-edge with light system bars and matching `windowBackground` (zero dark flash on launch).
- **Tile Craft:** `10dp` rounded squares, solid matte fills, crisp `1dp` top catchlight (`#FFFFFF` @ 22% alpha) + `1dp` warm bottom lip (`#2A2118` @ 10% alpha) for glazed Mid-Century ceramic tactility.
- **Selection Ring:** Warm Espresso `#2D2620` @ 82% alpha (`2.5dp` stroke).
- **5-Color Palm Springs Palette (index 0 → 4, low → high):**
  - `0` **Deep Pool Cobalt** `#395B99`
  - `1` **Desert Terracotta** `#C6513B`
  - `2` **Desert Orchid** `#A66A9E`
  - `3` **Poolside Aqua** `#3EA69E`
  - `4` **Sunbaked Ochre** `#E3A93C`

### Grid & Minimal Controls
- **7×9 Portrait Grid:** `rows = 9, cols = 7`, `16dp` horizontal margins, `6dp` gutters, true-square tiles fitted to the tighter of width/height, centered at `0.54f` vertical bias. Preserves clean open, zero pre-existing matches, valid-move guarantee, and silent deadlock auto-refresh.
- **Whisper-Subtle Mute Icon:** Top-right safe area (`statusBarsPadding()`, `16dp` end padding), Warm Espresso `#2D2620` at ~30% alpha, `48dp` touch target, zero background chrome. Starts unmuted; toggles audio immediately while keeping haptics active.

### Deliberate Calm Haptics (`VibrationEffect`)
- Uses `VibrationEffect.Composition` primitives on API 30/31+ (`PRIMITIVE_LOW_TICK`, `PRIMITIVE_TICK`, `PRIMITIVE_THUD`) with soft one-shot/waveform fallbacks on API 26–29 and `performHapticFeedback` on API 24–25:
  - **Tile Tap Select:** `PRIMITIVE_LOW_TICK` (0.28)
  - **Swap Commit:** `PRIMITIVE_TICK` (0.45)
  - **Invalid Nudge Apex:** `PRIMITIVE_LOW_TICK` (0.22)
  - **Match Clear (Step 1):** `PRIMITIVE_THUD` (0.45)
  - **Cascade (Steps 2, 3+):** `PRIMITIVE_THUD` + `28ms` + `PRIMITIVE_TICK`, gently scaling `0.52` → `0.72` cap.

### Early Jazz-Chord Audio & Floating Ambient Tape Delay
- **Engine:** Pure Kotlin `AudioTrack` (`MODE_STREAM`, 44.1 kHz 16-bit stereo PCM, ~1024-frame buffer, zero audio assets, lifecycle-managed pause/resume/release).
- **Fmaj9 Voicing (index 0 → 4):** F3 (`174.61 Hz`), C4 (`261.63 Hz`), E4 (`329.63 Hz`), G4 (`392.00 Hz`), A4 (`440.00 Hz`).
- **Timbre:** Warm Rhodes/vibraphone (fundamental + faster-decay 2nd harmonic `0.22` + soft mallet 3rd harmonic `0.06`), 1-pole LPF sweeping ~1,800 Hz → ~650 Hz over `120ms`, `10ms` raised-cosine attack, `750ms` exponential decay, gentle `±0.35` stereo pan from match column center.
- **Harmonic Response:** 4+ tile clears add a `-14 dB` upper octave; multi-color clears micro-strum low-to-high (`20ms` stagger); Cascade Step 2 lifts +1 octave with +15% filter brightness; Step 3+ adds a soft warm C5/D5 shimmer under ~900 Hz.
- **Floating Ambient Tape Delay:** `440ms` delay, `0.44` feedback, `30%` wet mix, with a 1-pole ~1,400 Hz darkening LPF and ~90 Hz DC/rumble blocker inside the feedback loop. 14-voice polyphony with `10ms` fade voice-stealing, `0.28` per-voice gain, and `tanh` soft limiter.

### Iteration 2.1 Polish Pass (Locked — 2026-12-13, post-S26 playtest)
- **Palm Springs Noon Sky Gradient:** Replaces flat Warm Desert Sand with a vertical sky-to-sandstone gradient (`#76B4D4` desert sky blue @ 0% → `#C9DCE0` sunlit haze @ 48% → `#E4CEB1` warm sandstone @ 100%, deepened after pale 92%-white pastels washed out on OLED), matching `windowBackground` `#C9DCE0`, and mute icon at `45%` alpha `#1E2C36` for clean legibility against the sky top.
- **Diatonic F Major Chord-Per-Color Audio:** Each tile color triggers its own diatonic F Major jazz chord (`0` Dm9, `1` Gm9, `2` Fmaj9, `3` Am7(11), `4` C9sus), with match size driving chord richness (`3` tiles = 3-note shell, `4` tiles = +9th/11th, `5+` tiles = full 5-note voicing), sorted low-to-high and micro-strummed `28ms` apart into the `440ms / 0.44` Floating Ambient tape delay. Voice pool expanded to `24` with `0.28 / sqrt(n)` gain normalization; Cascade Step 2+ brightens the LPF sweep (+15%) and Step 3+ adds a warm upper-octave shimmer under ~900 Hz.
- **Haptics (+~20% presence):** Tuned up slightly while keeping the calm tactile profile — Tap Select `0.30`, Swap Commit `0.55`, Invalid Nudge `0.26`, Match Clear `0.58`, Cascade `0.66 → 0.85` cap.
