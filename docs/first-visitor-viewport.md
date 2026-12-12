# First-visitor viewport qualification

On the production baseline, a short portrait viewport could hide one or more
choices below the fold while the six-second decision timer was already running.
The layout change reserves room for the visible briefing, map, and choices on
small displays. The title now explains the relay and how to select a call.
No scenario, scoring rule, timer, or keyboard binding changed.

## Browser evidence

In the same first scenario at 320 × 568 CSS pixels, with no scrolling, the
bottom of the final solo choice moved from **643.3 px** on the production baseline
to **538.7 px** after the fix. In 12 normal-speed cold launches, Chromium
touch emulation confirmed that every initial choice stayed visible and the
script could select the correct choice without scrolling. Buttons measured at
least 44 CSS pixels high in all 12 launches.

A separate clock-accelerated layout sweep rendered all 42 scenarios at each of
the following settings. The clock acceleration was for layout coverage, not
a timing or input-latency measurement.

| Viewport and mode | Scenarios | Lowest edge of the last choice | Clipped choices |
| --- | ---: | ---: | ---: |
| 320 × 568 solo | 42/42 | 564.0 px | 0 |
| 360 × 640 solo | 42/42 | 595.1 px | 0 |
| 390 × 844 duel | 42/42 | 813.2 px | 0 |

Desktop Tab → Enter → number-key play and the read-only spectator route also
passed. The packaged build passed five full browser regression runs, legacy
score migration, interrupted-save recovery, storage-quota retry and debrief.
The Gradle reports showed 61 JVM and 65 Node tests passing, and the launcher
served all nine linked resources locally.

## Version and limits

- Historical endurance measurements: [20-turn result and original kit identity](booth-endurance.md).
- Layout application changes: `a24b2ee`.
- Qualified layout ZIP SHA-256: `ebf50a2537e98c0c30e7cfc847086e823588ddc546c4610f389ecf253735a5a5`.
- Qualified layout JavaScript SHA-256: `750ba4f16b1e202c47b93647edba35ecb3c6964f969503bc098effda371e25da`.

These are automated checks in Linux Chromium 158.0.8127.107. They do not measure
human comprehension or reaction time, test actual phones, or repeat the
historical 20-turn endurance run on the newer bundle.
