# Suntile — Iteration 3 Locked Build Brief

**Date:** 2026-12-19
**Director Decisions:** `1A` (Twin-Color Sunwash on Sunburst+Sunburst), `2A` (Recessed Travertine Tray + Whisper Grout Wells), `3A` (Free Tempo-Matched Cascades), `4B` (Soft Tile Gravity Bass Drift)

---

## 1. Generative Music & Octave Variety (`audio/`)

### Two-Bus Pure-Kotlin Audio Architecture
- Keep the existing `44.1 kHz` stereo 16-bit PCM `AudioTrack` loop (`256`-frame blocks, zero per-frame allocations, `XorShift32` RNG).
- **SFX Bus (Foreground):** Rhodes pool (`MAX_VOICES = 32`) → shared stereo Floating Ambient tape delay (`441.2 ms` = `19,456` samples @ `44.1 kHz`, `30%` wet, `0.44` feedback, `1.4 kHz` LP / `90 Hz` HP). Gated by `sfxGain` (`15 ms` ramp).
- **Music Bus (Backing Bed):** `GrooveEngine` clocked off the same `sampleClock` at **68 BPM** (`1/16 = 220.6 ms`, subtle `55.5%` swing = `+24 ms` on odd 16ths). Runs `DrumSynth` + `BassSynth` (`15 ms` mono overlap-fade). Kick & bass stay 100% dry; brushed snare/rim (`14%`) and ghost fills (`18%`) send lightly to the shared tape delay. Gated by `musicGain` (`30 ms` ramp; skip groove synthesis when `musicGain == 0f`).
- **Master Bus:** `(sfxBus * sfxGain + musicBus * musicGain)` → `25 Hz` 1-pole DC blocker → existing `tanh` soft limiter.
- **Gain Staging:** Rhodes remains hero (`BASE_CHORD_GAIN = 0.28f / sqrt(n)`); backing stems sit `-8 to -11 dB` underneath.

### Pluggable Interfaces (Future Options Ready)
- `interface DrumStyle` (`id`, `displayName`, `stepsPerBar`, `swingAmount`, `lfoSpecs`, `fillStepHits(...)`, `configureVoice(...)`) — Iteration 3 ships **`PalmSpringsBrush`**.
- `interface BassStyle` (`id`, `displayName`, `lfoSpec`, `noteForStep(...)`, `configureVoice(...)`) — Iteration 3 ships **`WarmUprightSub`**.

### Synthesis Recipes (Default Styles)
- **Soft Felt Kick:** Sine `118 → 48 Hz` (`τ=28 ms`), `4 ms` cosine attack, `τ=115 ms` decay, 1-pole LP `260 Hz`, `tanh(1.3x)`. 2-bar pattern: beats `1`, sparse `& of 2`, `3` / `a of 3`, `±8%` vel humanize. Mix `0.17`, pan `0.0`, dry.
- **Brush Snare / Rim:** Layer A: noise → 2-pole SVF BP (`3.2 kHz`, `Q=0.85`) + LP `5.2 kHz`, `12 ms` rise / `110 ms` decay. Layer B: woody rim `185 → 155 Hz` (`τ=22 ms`) + `780 Hz` tap (`τ=14 ms`, `0.18` mix). Beats `2` & `4`. Mix `0.10`, pan `-0.12`, `14%` delay.
- **Sand Shaker / Hat:** Noise → SVF BP (`5.4 kHz ± 400 Hz`, `Q=1.4`) + LP `6.8 kHz`, `14 ms` attack / `42 ms` decay (`95 ms` off-beat breath). Swung 8th/16th contour (`0.90 / 0.35 / 0.70 / 0.45`). Mix `0.055`, pan `+0.18`, dry.
- **Brush Ghost Fills:** Higher BP (`3.8 kHz`), `55 ms` decay, soft velocity (`0.35–0.60`), sparse syncopated steps (`7, 11, 14, 15, 23, 30, 31`), probability `0.45–0.70`. Mix `0.065`, pan `±0.24`, `18%` delay.
- **Warm Upright / Sub Bass:** Fundamental sine (`1.0`) + 2nd harmonic (`0.26`, `τ=180 ms` for phone speaker clarity) + woody 3rd (`0.06`, `τ=35 ms`) + `8 ms` finger-thump @ `180 Hz`; LP sweep `520 → 210 Hz` (`110 ms`), `8 ms` attack, `τ=680 ms`, `tanh(1.25x)`. Beat `1` sustained + soft `& of 3`/`4` pickup + 1-beat diatonic approach note before root shift. Mix `0.18`, pan `0.0`, dry.

### Unsynced Sine-Wave LFO Matrix
Advance at block rate (`256` frames) with smoothstep gate `s = 0.5 + 0.5 * sin(2πt / T + φ0)` → `smoothstep((s - low) / (high - low))`:
- Kick: `T = 47.3 s`, `φ0 = 0.15`, `[0.30, 0.72]`
- Brush Snare/Rim: `T = 61.7 s`, `φ0 = 0.35`, `[0.32, 0.75]`
- Sand Shaker: `T = 37.9 s`, `φ0 = 0.00`, `[0.25, 0.68]`
- Upright Bass: `T = 73.1 s`, `φ0 = 0.22`, `[0.22, 0.65]`
- Ghost Fills: `T = 29.3 s`, `φ0 = 0.75`, `[0.52, 0.88]`

**Guardrails:**
1. **Pocket Floor:** If `max(kick, brush, shaker, bass) < 0.35`, slew-lift the highest rising voice (`3.0 s` slew, preferring Bass or Shaker) to `0.35`.
2. **Density Trim:** If `sum(all 5) > 3.2`, apply `1 / sqrt(sum / 3.2)` trim and duck Ghost Fills `30%`.
3. **Warm Opening:** Slight per-session phase jitter while ensuring ≥ 2 voices start `> 0.65` with a `1.5 s` fade-in.

### Bass Root Drift — Decision `4B` (Soft Tile Gravity)
- Diatonic F-Major roots in `C2–Bb2`: `F2 (87.31 Hz)`, `D2 (73.42 Hz)`, `G2 (98.00 Hz)`, `C2 (65.41 Hz)`, `Bb1/Bb2 (58.27 Hz / 116.54 Hz)`.
- Holds each root for **4–8 bars** (`~14–28 s`), transitioning on Bar 1 Beat 1 (with 1-beat diatonic approach note).
- **Soft Tile Gravity:** Track cleared tile counts per color over the last 4 bars. Map tile colors to their diatonic chord roots (`0 Cobalt/Dm9 → D2`, `1 Terracotta/Gm9 → G2`, `2 Orchid/Fmaj9 → F2`, `3 Aqua/Am7(11) → F2` [avoiding A clash], `4 Ochre/C9sus → C2`). Blend base Markov weights (`F: 35%, D: 25%, G: 20%, C: 12%, Bb: 8%`) with a gentle `+35%` weight pull toward the most-cleared color's harmonic root, then reset the 4-bar histogram. Bassist subtly "listens" while still drifting organically.

### Tile Chord Octave Variety & 2×2 Color-Clear Ripple
- **Standard Clears:** Track previous voicing per color and rotate subtly across Standard, Open Drop-2 (`+1 oct` on 2nd note if `≤ 880 Hz`), and Warm Low-Tuck (on Aqua/Ochre, drop top note `-1 oct` if `≥ 165 Hz`). Clears in the top third of the board (`avgRow < 3f`) gently favor lifting the top note `+1 oct` (`≤ 880 Hz`). Cascade step 2 lifts top 2 notes `+1 oct` (`≤ 880 Hz`); step 3+ adds warm upper shimmer (`≤ 987 Hz`).
- **2×2 Color-Clear Ripple (`triggerColorRipple`):** Sort cleared tiles radially from the Sunburst origin; trigger an ascending 2.5-octave Rhodes harp arpeggio from that color's 5 chord tones (`146 Hz – 1,175 Hz`), stepped every `55–75 ms`, panned by column (`±0.45`), with one warm `-6 dB` low root anchor on tile 0 and gently shortening decay (`0.42 s → 0.24 s`) as pitch rises into the `441 ms` tape delay.

---

## 2. 2×2 Match & Sunburst Special Tile (`game/`)

- **Model:** Add `enum class TileKind { STANDARD, SUNBURST }` to `Tile(id, colorIndex, kind = STANDARD)`. `SUNBURST` has `colorIndex = -1` (neutral stoneware; never matches by color in 3-in-a-row runs).
- **Valid Swaps:** `isValidSwap` returns `true` whenever either tile is `SUNBURST` (counts as a valid move in `hasValidMove()`).
- **Clean Opening Board:** `generateMatchFreeBoard()` forbids initial `2×2` same-color blocks in addition to 3-in-a-row runs.
- **2×2 Detection & Spawn Rules:**
  - `findMatches()` finds all horizontal/vertical 3+ runs (4-in-a-row stays untouched as the 4-note chord reward) **plus** all same-color `2×2` blocks of `STANDARD` tiles.
  - **Spawn Anchor:** Pass `swappedPair: Pair<GridPos, GridPos>?` on step 1 (`null` on cascades). Spawn `SUNBURST` at `swappedPair.second` if inside the `2×2`, else `swappedPair.first`, else top-left `(r, c)` on cascades.
  - **Overlaps:**
    - `2×2` overlapping a 3-in-a-row: all matched cells clear except the Sunburst anchor, which morphs in place into a `SUNBURST`.
    - Connected/overlapping `2×2`s of the same color (e.g., `2×3`): cap at **1 Sunburst spawn** per connected cluster. Disjoint `2×2`s each spawn 1.
  - **Forge Pulse:** Anchor tile pulses (`0.88× → 1.05× → 1.0×`, `240 ms`) as the brass sunburst inlays into view.
- **Activation:**
  - **Sunburst ↔ Colored Tile (either direction):** Clears the Sunburst + every `STANDARD` tile of `targetColor` across the 7×9 board in a **calm radial ripple** outward from the Sunburst (`delayMs = (gridDistance * rippleStepMs).coerceAtMost(maxRippleMs)`), paired with `triggerColorRipple(...)` and a warm haptic bloom (`PRIMITIVE_THUD 0.62` → `70ms` → `PRIMITIVE_THUD 0.48` → `55ms` → `PRIMITIVE_TICK 0.42`).
  - **Sunburst ↔ Sunburst — Decision `1A` (Twin-Color Sunwash):** Clears both Sunbursts + all `STANDARD` tiles of the **2 most populous colors** on the board in two calm overlapping radial ripples (2nd color offset by `140 ms`) + two staggered color-clear chord ripples.

---

## 3. Slower Pop Pacing — Decision `3A` (Free Tempo-Matched)

Configurable `enum class PopPace` (`CRISP`, `RELAXED` [default], `SLOW_DRIFT`):

| Preset | Swap | Clear (Ack Hold + Melt) | Drop / Settle | Cascade Cadence | Strum | Sunburst Ripple |
|---|---|---|---|---|---|---|
| **Crisp** | `165 ms` | `200 ms` (`40` + `160`) | `216 ms` / `25 ms` | **`441 ms`** (1/8) | `24 ms` | `32 ms`/ring (cap `200 ms`) |
| **Relaxed** *(Default)* | `210 ms` | `310 ms` (`60` + `250`) | `282 ms` / `70 ms` | **`662 ms`** (3/16) | `34 ms` | `48 ms`/ring (cap `300 ms`) |
| **Slow Drift** | `250 ms` | `420 ms` (`90` + `330`) | `352 ms` / `110 ms` | **`882 ms`** (1/4) | `44 ms` | `64 ms`/ring (cap `400 ms`) |

During Ack Hold, clearing tiles softly lift (`1.03×`) before melting smoothly (`0.72×` scale, `0f` alpha).

---

## 4. Mid-Century Ceramic Dimension — Decision `2A` (Travertine Tray + Grout Wells)

Pure Jetpack Compose `Canvas` craft (11 o'clock desert sun, matte stoneware — zero glossy bubbles):
1. **Tighter Ceramic Corners:** `TileCornerRadius` `10.dp → 8.dp`.
2. **Layer 0 — Recessed Travertine Tray:** `10.dp` padding around the 7×9 grid (`14.dp` outer radius), subtle `trayTint` (`#1E2A30` @ `7%` on light skies, `#0E1620` @ `28%` on Midnight Pool), `1.dp` top recessed shadow (`#1E1914` @ `9%`), `1.dp` bottom inner catchlight (`#FFFFFF` @ `18%`), plus whisper **grout wells** at each cell (`8.dp` radius, `#1E1914` @ `4.5%`).
3. **Layer 1 — Grounded Sun Shadow:** Dual crisp offset `drawRoundRect` (`8.dp` radius): `(0.dp, 2.dp)` `#221B15` @ `14%` + `(0.dp, 3.5.dp)` @ `6%` (lifts to `3.5.dp` @ `18%` when selected).
4. **Layer 2 — Fired Ceramic Footing:** `drawRoundRect` shifted `y + 1.5.dp` in `tileColor` darkened `-16%`.
5. **Layer 3 — Matte Satin Glaze Face:** Diagonal `Brush.linearGradient` (TL → BR): `+4%` warm-lightened → true color @ `0.55f` → `-5%` deepened.
6. **Layer 4 — Kiln-Chamfered Edge:** Top-left `1.dp` warm cream catchlight (`#FFF9F0` @ `26%` fading by 40% height) + inner `0.75.dp` chamfer inset `2.5.dp` (`#FFFFFF` @ `7%` TL, `#1A140F` @ `6%` BR).
7. **Sunburst Tile Craft:** Warm Glazed Travertine body (`#F1E9DC`, or `#E5DCCB` on Midnight Pool) with the exact ceramic tile stack + whisper-recessed central dish (`#2A2118` @ `5%`) + thin Brushed Brass ring (`#B88B4A`, `1.2.dp`, `0.28 * tileSize`) + 4 slender N/S/E/W diamond rays (`0.36 * tileSize`) + 4 shorter diagonal hairline rays (`0.24 * tileSize`) + warm gold center dot (`#D4A85B`), gently breathing luminance (`0.78 ↔ 0.96` over `3.2 s`).

---

## 5. Options Sheet, Corner Controls & Palettes (`ui/`)

- **Top-Right Corner Controls:** 3 quiet `20.dp` line icons (`1.7.dp` stroke, `44.dp` touch targets, adaptive `45%` ink / `26%` + slash when off, zero button chrome): **Music** (beamed eighth note), **SFX** (speaker), **Options** (6-tooth Dieter Rams gear).
- **Live-Preview Slide-Up Sheet:** Half-height (~50% screen) with light `12%` scrim so the 7×9 board stays clearly visible and live-updates (`260 ms` crossfade) above it. Surface `#F5EFE6` @ `96%` (`#1F2B38` @ `96%` on Midnight Pool), `24.dp` top radius, drag handle, tap-outside dismiss. All settings persisted in `SharedPreferences`.
- **Sections:**
  1. **Tile Palette (4):**
     - **Palm Springs** *(default)*: `#395B99`, `#C6513B`, `#A66A9E`, `#3EA69E`, `#E3A93C`
     - **Heath Kiln:** `#334E68`, `#B85038`, `#6B8E78`, `#7E5274`, `#D49A3A`
     - **Bauhaus Breeze:** `#2F558C`, `#C84638`, `#2E8A84`, `#5E6472`, `#E2AC30`
     - **Canyon Twilight:** `#4468B5`, `#C45746`, `#A96EA6`, `#52A8A1`, `#DDA94B`
  2. **Sky & Atmosphere (4, independent):**
     - **Noon Sky** *(default)*: `#76B4D4` → `#C9DCE0` → `#E4CEB1` (light bars)
     - **Golden Hour:** `#D68867` → `#E5B596` → `#DFC7A9` (light bars)
     - **Desert Mist:** `#8BA8A4` → `#C4D2CC` → `#DDD4C3` (light bars)
     - **Midnight Pool:** `#162334` → `#233344` → `#2D353C` (dark bars)
  3. **Pop Pace:** 3-segment pill (`Crisp` | `Relaxed` | `Slow Drift`)
  4. **Sound & Touch:** 3 inline toggles (`Music`, `SFX`, `Haptics`)

---

## 6. Dedicated Dark Mode Addendum ("Palm Springs After Dark")

**Director Decisions:** `1B` (Moonlit Limestone + Antique Bronze Night Sunburst), `2B` (Default `AppearanceMode.SYSTEM` — follows phone Dark Mode automatically)

### Appearance Mode & Per-Mode Persistence
- Add `enum class AppearanceMode { DAY, NIGHT, SYSTEM }` (default **`SYSTEM`**).
- Top of Options sheet: clean 3-segment architectural pill **`Day` | `Night` | `System`**.
- Persist separate `daySkyId / nightSkyId` and `dayPaletteId / nightPaletteId` in `SharedPreferences` (smooth `350 ms` crossfade when switching Day ↔ Night or when system dark mode flips; users can still mix-and-match freely within each mode).
- Options sheet surface adapts cleanly: Day `#F5EFE6 @ 96%` with dark ink; Night `#1D2630 @ 96%` with `#EFE7DA` ink and `#C99944` warm brass active accents.

### Dark Mode Ceramic Stack (Reuses Exact 5-Layer Canvas Draw Stack)
- **Layer 0 — Recessed Basalt Tray & Carved Grout Wells:** Tray wash `#0B1017 @ 44%`, `1.dp` top recessed shadow `#05080C @ 48%`, `1.dp` bottom warm grazing lip `#EBDAC2 @ 10%`. Mortar wells `#080C12 @ 34%` fill + `0.75.dp` bottom micro-catchlight `#EAD8BE @ 5%`.
- **Layer 1 — Grounded Contact Shadow:** `(0.dp, 2.dp)` `#070A0F @ 42%` + `(0.dp, 3.5.dp)` `@ 18%` (lifts to `4.dp @ 48%` when selected).
- **Layer 2 — Fired Ceramic Footing:** `tileColor` darkened **`-28%`** (vs `-16%` in Day) at `y + 1.5.dp`.
- **Layer 3 — Candlelit Satin Glaze Face:** Diagonal TL→BR gradient: `+5%` lightened & `4%` warm-tinted (`#FFE4BA`) → true `tileColor` (`0.55f`) → `-8%` deepened.
- **Layer 4 — Warm 2700K Kiln-Chamfer Edge:** Outer `1.dp` TL catchlight `#FFE8C6 @ 20%` (fading by 38% height) + inner `0.75.dp` chamfer inset `2.5.dp` (`#FFEAD0 @ 8%` TL, `#080B10 @ 22%` BR).
- **Selection Ring (Night):** Warm Ivory `#EFE6D8 @ 78%`, `2.dp` stroke.

### Night Sunburst Tile — Decision `1B` (Moonlit Limestone + Antique Bronze)
- Body: **Moonlit Limestone** `#C6BEB0` (footing `-28%`, recessed central dish `#1A1714 @ 18%`), inlaid with **Antique Bronze** ring (`#7A5C2E`, `1.2.dp`), 4 slender primary diamond rays (`#8C6B38`), 4 diagonal hairline rays (`#7A5C2E`), and warm amber-bronze center dot (`#B58C4C`), breathing softly `0.74 ↔ 0.94`.

### Night Skies (3 Curated Evening Atmospheres — Dark System Bars, Icon Ink `#EFE7DA @ 54%`)
1. **Midnight Pool** *(Night Default)*: `#142030` → `#1E2E3E` → `#273139`
2. **Desert Dusk**: `#1A1D2E` → `#2B2738` → `#3A2C2E`
3. **Walnut Lounge**: `#1C1917` → `#26211D` → `#302821`

### Night Velvet Tile Palettes (Velvety `L* 44–62%` Bedtime Glazes)
1. **Palm Springs (Night Velvet)** *(Night Default)*: `#4B72B0`, `#B85845`, `#9C6D96`, `#3E928C`, `#C99944`
2. **Heath Kiln (Night Velvet)**: `#486B8A`, `#AD5742`, `#648772`, `#8A6082`, `#BC8C40`
3. **Moonlit Cactus** *(New Evening Palette)*: `#4F749E`, `#B55E4B`, `#5A8F7D`, `#9E6684`, `#C4964C`
4. **Bauhaus Breeze & Canyon Twilight:** Provide velvety Night-adapted twins when active in Night Mode (lifting deep blues ~`+8–10%` luminance and hushing bright ochres/aquas ~`-10%` so none glare in bed).

### Zero-Flash 11pm Cold Start
- Add `app/src/main/res/values-night/themes.xml` (`parent="android:Theme.Material.NoActionBar"`, `<item name="android:windowBackground">#1E2E3E</item>`).
- In `MainActivity.onCreate()`, read saved `AppearanceMode` (resolving `SYSTEM` against `Configuration.UI_MODE_NIGHT_MASK`) synchronously before `setContent`, set `window.decorView.setBackgroundColor(...)` to the active sky's mid-stop, and apply `enableEdgeToEdge` with matching light/dark `SystemBarStyle` both on launch and live via `SideEffect` when changed in Options.
