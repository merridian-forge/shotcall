# Clock Flip: one fact changes the call

**Play:** [Open Shotcall](https://merridian-forge.github.io/shotcall/) → **Play solo**. After
the 75-second run, save or skip the score as usual. On the result, open **Clock Flip**,
read the new clock, and choose a call. There is no extra timed round and the drill
does not change your score. The original, full **Review your calls** is still available.
The drill also works after a duel; an unsigned score recovered after reload does not
retain its original round history.

## What makes the drill different

The timed game asks you to choose a plan from the map, the objective, and the clock.
The debrief then changes exactly one piece of information, the clock, and asks whether
your plan still works. For example, with 12 seconds the defender can walk for
3 seconds and disarm for 7. With 8 seconds, the same route is two seconds short:
saving the loadout is now the better call. The actual time budget is shown, so a
player can check the reasoning instead of memorizing an answer.

This is a timing constraint, not a simulator of a hypothetical fight. The coach
prefers an eligible missed round, then an eligible played round. If neither exists,
the card says **Training round · not from your run**. All four examples were
authored and reviewed. Travel is computed from the same Foundry route graph and the
objective duration from the same rules as the timed game. A card is suppressed if the
modified clock would not flip the decision or lies exactly on the timing threshold.

| Situation | Original → changed | Fastest uncontested budget | What changes |
| --- | ---: | --- | --- |
| Disarm right away | 12s → 8s | Coolant room → South pad: 3s travel + 7s disarm = 10s | Reach and disarm → save the loadout |
| Already won | 6s → 14s | Furnace → North pad: 3s travel + 7s disarm = 10s | Wait out an impossible disarm → cover the relay and be ready to interrupt |
| Clock wins it | 8s → 16s | Crane hall → nearest pad: 6s travel + 4s arm = 10s | Let the clock expire → deny an arm while covering both pads |
| Retake out of time | 9s → 23s | Control room → North pad: 8s travel + 7s disarm = 15s | Save both loadouts → contest together, with 8s of margin before opposition |

The proof is visible as text as well as a travel/action bar with a deadline mark.
Native details and buttons work with keyboard, mouse, and touch. The arrow/text
labels and feedback do not depend on color. The bar does not animate when reduced
motion is requested. The drill makes no storage writes and works offline.

## What was verified

- Gameplay, scenarios, and result drill verified at product source
  [`e542bf5`](https://github.com/merridian-forge/shotcall/commit/e542bf50972468dd8ec01285e3de98fea227bc87).
  **132 automated tests passed**: 64 JVM and 68 Node, including three new common
  tests on both targets. The production web build compiled.
- A local, full-speed scripted booth run in Chrome 158.0.8127.107 made 44 accepted
  correct calls. Results appeared **76.166s** after the visible first options, including
  the transition. The score was saved with the drill still closed. The selected drill
  came from a played round. With the drill open and no further input, the front page
  was observed **40.040s** after the last result screenshot. These are sample
  measurements, not guaranteed tolerances. The design has a 75s game clock and a
  separate 40s result-screen inactivity timeout; opening the drill does not suspend it.
- Seven browser regression suites: (1) Clock Flip on 320×568 solo and 1280×720 duel;
  (2) tournament, real-clock abandonment and live same-profile spectator; (3) original
  round review and pending-score recovery; (4) legacy migration and interrupted cleanup;
  (5) quota failure and retry; (6) 12 real-clock touch launches, desktop keyboard and
  spectator; (7) all 42 scenarios at each of three narrow viewport modes. No timed
  option was clipped on those runs. Clock Flip controls were at least 44px high with
  no horizontal overflow in the two inspected layouts.
- A separate clean clone/build independently reproduced 64 JVM and 68 Node passes.
  A separate Chromium and Firefox smoke check exercised touch emulation at 320×568
  and keyboard-led duel at 1280×720 in each engine. It checked the first accepted
  calls, live same-origin spectator, both drill choices, unchanged storage and
  spectator, keyboard/Space, no horizontal overflow or JavaScript errors, and the
  unattended handoff. This was four smoke cases, not the seven-suite or 42-scenario matrix.
- The [20-turn booth rehearsal](booth-endurance.md) and
  [first-visitor report](first-visitor-viewport.md) are separate, earlier baseline
  evidence. The checks here are scripted, not a public event, a physical booth test,
  a claim about novice comprehension, or a claim that no other game offers a similar drill.

## Reproduce

Run from the repository root with a JDK 21:

```sh
./gradlew jvmTest jsNodeTest jsBrowserDistribution
python3 -m http.server 8765 --bind 127.0.0.1 --directory build/dist/js/productionExecutable
```

With the local server running, use the [Playwright CLI](https://github.com/microsoft/playwright-cli)
in a fresh browser session. This fast browser check advances the game clock; it does
not measure real-time handoff.

```sh
playwright-cli -s=shotcall-clock-flip open http://127.0.0.1:8765/
playwright-cli -s=shotcall-clock-flip run-code --filename=./scripts/check-clock-flip.js
playwright-cli -s=shotcall-clock-flip close
```

For a separate wall-clock test, use Python 3 with Playwright and its Chromium
browser installed, then run:

```sh
python3 scripts/check-clock-flip-realtime.py
# Or specify a compatible local Chrome executable:
python3 scripts/check-clock-flip-realtime.py --chrome /usr/bin/google-chrome
```

The test serves the production build on an ephemeral loopback port and uses a fresh
profile. It completes a full round with normal UI actions (no score injection),
saves before opening the drill, checks reduced-motion behavior, and waits for the
automatic return. Allow about two minutes. The
[original sanitized observation](qa/clock-flip-realtime.txt) identifies the measured build.

### Measured web artifact

The sampled production package and core browser assets had these SHA-256 values;
archive metadata can differ if you repackage it.

```text
HTML5 review ZIP  21f95b221eb13bb3d98468c80dbe9b4ca2d00603ebbbcee4667aab47f8a59790
index.html        1a044b28e6df3b65aae73b57df851390dd641adf1864cd4195bfd0df3e5cdedc
styles.css        92c54ccf2d53c515e885b65b78b3d4c20d7be6c173e4dd5ca6b0525d44bfd391
shotcall.js       7de3c08d9b07511ad9307fe1218368b8f7e4126abf857fd8ae59519db99cac5b
```
