# Live scoreboard for a standalone event stand

Private development candidate on base be76beee12e99cd305ef66dc18d350ecc6788fae, December 23, 2026.
This is **not the submitted or deployed release**.

## Why this change

The spectator board used to show a compact phase description and completed scores, but an
audience could not follow the *live* score. Its two players' totals and remaining match clock
now occupy a dedicated, responsive panel. The current score is visibly distinct from saved
records. It still never exposes a current call, its answer, a scenario or player IDs, and
the game engine/scoring is unchanged.

Both tabs must use the exact same origin and browser profile. Open stand mode before
opening the spectator board, and keep the game visible during the run. Only a
standalone stand publishes; regular play, embedded itch.io play and the attract demo do not.
No network service, storage fallback, account or device sharing is added.

Every broadcast is ephemeral. The bounded receiver validates the payload and phase
constraints and keeps the selected live stand stable even across heartbeats from other tabs.
A stop clears it; after 2.5 seconds with no heartbeat the board expires it. The panel
never saves a score. Persistence of completed results is unchanged.

## Verification, December 23, 2026

- Exact base: be76beee12e99cd305ef66dc18d350ecc6788fae. Both public demo links responded HTTP 200.
  The public JavaScript bundle was 377,175 bytes, SHA-256
  f97dc029d57c73c39b7b619d486b742b81a721f5e1680f2ff17ec46191a5fc51; its protocol v1
  was present and the new live-score-display/v2 markers were absent.
- All **77 JVM tests** passed when directly compiled with Kotlin 2.5.0 plus JUnit 4.13.2.
  All **81 Node tests** (the same shared and JS @Test methods) passed when directly compiled
  with Kotlin/JS 2.5.0 and kotlin-test-js, called by a small explicit test harness. These are
  actual test methods, not a count of assertions or duplicate runs.
- The full candidate browser source (including the generated scenario bundle) compiled
  with the exact Kotlin/JS 2.5.0 compiler, the serialization compiler plugin 2.5.0,
  and Kotlinx serialization 1.13.0. The private direct production-style output is not
  the final optimized Webpack/Gradle bundle; the standard Gradle build is still downloading
  its locked Yarn dependencies.
- Real Chrome Headless Shell 159.0.8154.112, sandbox enabled, same-origin local entry:
  a normal-speed duel completed in 76.419 s from the first visible options with 23 scripted
  decisions. Before Player 2 answered, both live scores stayed 0; after the first resolved
  round, the player HUD and spectator showed 149 to 0. The final displayed and recorded
  score was 15,630 to 0 on both screens. The live panel cleared on completion and on a
  separate abandoned solo run, without an extra completed duel. Ordinary play did not
  broadcast. No page errors or off-origin requests were seen.
- Three tested viewports (1440×900, 390×844, 568×320) showed the updated live panel
  without horizontal clipping; actual screenshots inspected. These are engineering checks,
  not a physical booth/user study or a tested viewing distance.

The public production source and submission have not been changed.
