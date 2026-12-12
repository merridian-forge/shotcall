# Shotcall: 20-turn booth endurance check

**Result: 20 of 20 consecutive normal-speed turns passed in 19 minutes 1.79 seconds.**
This is a historical automated browser test of the production JavaScript originally
deployed to GitHub Pages from merge commit
[`e2b169e`](https://github.com/merridian-forge/shotcall/commit/e2b169eb4b19bea61628e83385ac49e410a597f9)
and unchanged at the documentation merge `5a3474e`. It is not a visitor or physical
booth test. The subsequent [first-visitor layout qualification](first-visitor-viewport.md)
used a different browser bundle; this 20-turn run did not test that newer bundle.

## Setup

- Linux, headless Chrome 158.0.8127.107, one disposable browser profile. One booth tab and one spectator tab used the ZIP’s real Python launcher on loopback.
- Browser Internet traffic was blocked: non-loopback page requests were aborted, background networking was disabled, and the browser proxy pointed to a closed local port. Host Wi-Fi was not changed.
- No virtual browser clock. The script made choices through the game’s controls and compared visible results. It did not inject scoreboard data or access the storage implementation. A final fresh spectator tab checked the saved results.
- Original measured ZIP SHA-256: `938e3dd8dbdb1107830d378e6d7ce328db7b4ba00b9e572f7509b7d93fef4efb`.
- Game JavaScript SHA-256: `9ace31d323de2980e6564110370a584b9895e3658e160cb453668a6e81998f0e`.

## What happened

| Check | Measured result |
|---|---|
| Solo scores and duel results | Seven unique signed solo scores and four completed duels appeared live exactly as shown in the player results. A fresh spectator tab saw the same tally and score values. |
| Unrecorded rounds | Two completed solo rounds where the script selected Skip and seven abandoned rounds (solo and duel) left the board unchanged. |
| Abandoned reset | 11.848–11.862 s (median 11.854 s), measured from enabled choices to the visible title. |
| Completed turn and handoff | 79.546–79.713 s (median 79.643 s), measured from start through return to title with scripted saving, skipping, or returning. |
| Navigation and errors | Zero reloads of the player and live spectator tabs, zero observed JavaScript page errors, zero off-loopback page requests attempted. |

[Per-round JSON](qa/shotcall-endurance-result.json) includes timestamps, scoreboard totals, and raw Chromium resource snapshots.
This run does not estimate human reaction time or learning, measure visible frame rate, prove absence
of memory leaks, validate physical monitors or touch hardware, or cover other browser engines.


## Reproduce

Use the [booth build instructions](../booth/README.md#build-a-new-kit-from-source)
to produce the tested payload, or use a retained copy. The ZIP container may have
different timestamps or compression when rebuilt. The harness accepts that repack
only if the exact set of 14 paths, file sizes and SHA-256 hashes match the
[measured archive manifest](qa/booth-kit-manifest.json); added, missing, duplicate
or changed members are rejected. Each new report records the actual archive hash
separately from the original measurement and identifies an original or repacked ZIP.
Use a checkout with the same scenario content.

With the Python Playwright package and a local Chrome/Chromium installed, run:

```sh
python3 docs/qa/soak-booth.py /path/to/shotcall-debrief-booth.zip \
  --chrome /usr/bin/google-chrome --report /tmp/shotcall-soak.json
```

Use a new report path, make sure port 8765 on loopback is free, and leave the invocation
running for approximately 19 minutes. Use `--verify-only` to check the archive
without starting Chrome, or `--smoke` for one real-time abandoned-turn check. The full harness opens no production scoreboards and sends no game traffic
off loopback.
