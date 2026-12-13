# Fidget Games — Playtest & Director Log

## Iteration 1 Playtest — 2026-12-12 (Galaxy S26, live on phone)

**Overall read:** Surprisingly fun even in minimal form; build felt solid on the first try. Cascades felt great when triggered.

### Director Feedback (`@john`)
- **Aesthetic shift — Palm Springs / Mid-Century Modern:** Likes the colors, didn't really feel "deep dusk" — they leaned *almost* Palm Springs, and leaning intentionally into a **Mid-Century Modern / Palm Springs** vibe is exciting.
- **Grid proportions — taller portrait board:** Surprised how spacious/busy 7 across already looks; wants to explore a **taller grid** (e.g. 6×8 or 7×9) to use the phone's portrait height and fuel better cascades.
- **Special cubes / match payoffs:** Missed having special tiles—kept wanting 4-in-a-row / 2×2 / L/T matches to *create something* and drive bigger cascades. Connects directly to the **"Calm vs. Variety Over Time"** tension.
- **Sound:** Felt the absence of audio—sound would noticeably elevate the feel.

### Queued Options for Iteration 2 (pick 1–2 next session)
1. **Board + Vibe Pass:** Taller portrait grid (e.g., 7×9 or 6×8) + intentional **Mid-Century Modern / Palm Springs** palette & geometric polish.
2. **Calm Special Cubes:** Add 1–2 understated special tiles earned on 4-in-a-row / L-T / 2×2 clears (e.g., line-clear or soft pulse tile) to reward setup and spark cascades without adding score/pressure.
3. **Audio Prototype (Iteration 3 pulled earlier?):** Simple jazz-chord clear tones (5 colors → 5 chord tones) to test how sound transforms the loop.

### Housekeeping (when ready)
- `git init` + initial commit for `C:\work\ai-workshop-projects\fidget-games` (and optional GitHub remote later).
- Update `fidget-001` stickies on the workshop board if desired.

---

## Iteration 2 Playtest — 2026-12-13 (Galaxy S26, live on phone — "Suntile")

**Overall read:** 7×9 portrait grid, glazed Mid-Century tile craft, corner mute icon, and warm Rhodes + tape delay all landed well. Three targeted polish items surfaced immediately for Iteration 2.1.

### Director Feedback (`@john`)
- **Canvas background:** Flat Warm Desert Sand (`#EAE0D0`) read a little too flat beige; wants a **Palm Springs Noon Sky Gradient** (pale pool-sky blue at the top fading smoothly through sunlit mist into warm sunlit limestone at the bottom).
- **Audio — Chord per color + match size:** Instead of single Fmaj9 tones per color, link each color to its own **diatonic F Major jazz chord** (`Dm9`, `Gm9`, `Fmaj9`, `Am7(11)`, `C9sus`) and map **match size (`3` / `4` / `5+`) to note count**, micro-strummed (`28ms`) into the `440ms / 0.44` Floating Ambient tape delay so bigger clears bloom harmonically while cascades stay lush and consonant.
- **Haptics:** Liked the calm, non-harsh character — wants *"a hair more"* (~20% stronger) tactile presence across swap, clear, and cascades.

### Device / Install Note (Galaxy S26)
- **Samsung Auto Blocker reminder:** Turning off Auto Blocker for USB ADB installs auto-resets after **30 minutes** on Galaxy S26 — if `adb install` gets blocked on a later build, toggle Auto Blocker temporarily off again before sideloading.

### Iteration 2.1 Live Verification — 2026-12-13 (Galaxy S26)
- **Chords landed:** Diatonic F-Major chord-per-color + 3/4/5-note Rhodes rolls into the 440ms tape delay felt great on the phone.
- **Sky gradient saturation fix:** First gradient pass (`#C8DFEB` → `#E7ECE9` → `#F2EAE0`) washed out to off-white on OLED; deepened to `#76B4D4` → `#C9DCE0` → `#E4CEB1` and re-verified live on S26 (*"It's really nice"*). Ready for extended evening playtest.
