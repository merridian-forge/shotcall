# Tactical map text alternative

During a timed Solo or Duel, the map image exposes a text description of the current
relay state and location, friendly positions, visible and last-seen opponent positions,
unlocated opponents, low-health markers and the map's corridor times. This is the same
state the canvas depicts; it does not disclose the best call or compute a route for the
player. The description updates with the round, without live-region chatter or a new tab
stop. The attract demo's map is decorative. The existing timer and scoring are unchanged.

## Verification

- `./gradlew jvmTest jsNodeTest jsBrowserDistribution` includes common tests for visibility,
  concealed solution fields and raw corridor edges.
- Run `scripts/check-tactical-map-accessibility.js` with Playwright/Chromium against the
  production distribution. It inspects Chromium's actual accessibility tree in 320×568
  Solo and 568×320 Duel, confirms usable compact input targets, changes rounds and checks
  the existing final debrief. The previous build exposed only the generic image name
  “Map of the round,” without an accessible description.
- This is a text alternative, **not** a claim of full screen-reader usability, equivalent
  timed performance or a human accessibility study. The decision window is still six
  seconds and is a reason to do real user testing before making broader claims.
