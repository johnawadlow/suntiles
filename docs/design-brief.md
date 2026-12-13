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
- **Iteration 1 (Now):** Tactile core — 7×7 grid, 5 dusk colors, swipe + tap-to-swap, 3+ match clearing (rows/cols/intersections), gravity drop + top refill, cascades, crisp transitions (150–220ms), native haptics, silent deadlock auto-refresh.
- **Iteration 2:** Juice, calm polish, and first "variety over time" experiment (spring landing, soft dissolve/shimmer, cascade rhythm, subtle ambient drift).
- **Iteration 3:** Audio hook — 5 tile colors mapped to jazz chord tones over a low synthwave bed + minimal mute control.
