# Shotcall

A 75-second game about reading a tactical round and making the captain's call.

A situation appears on the map: where both teams stand, where the relay is, how much time is left. You get
three calls and six seconds. The right one can always be worked out from what is on screen. Right calls in a
row multiply the score, one wrong call resets the multiplier.

Shotcall is built for an event booth: a run is short, the screen reads from two metres, two visitors can
duel on one keyboard. Booth mode plays an attract demo when nobody is at the machine.

## Play

Play it in the browser: <https://merridian-forge.github.io/shotcall/> (also on itch.io: <https://juancodepyandc.itch.io/shotcall>)

| | Solo | Duel |
| --- | --- | --- |
| Start from the front page | `Enter` | `D` |
| Make a call | `1` `2` `3`, mouse or touch | left player `1` `2` `3`, right player `8` `9` `0` |
| Leave a run | `Esc` | `Esc` |

`M` turns the sound on and off, `F` toggles full screen. The rules, the scoring and the reasons behind them
are in [docs/design.md](docs/design.md).

After the buzzer, open **Review your calls** to compare each decision with the best call and see why.
In duels both choices and response times appear together in the same round history.
The debrief is available on the live result. An unsigned solo score can be recovered after reload,
but its round-by-round debrief is not stored.

Try **Clock Flip** on the result after saving or skipping your score. It changes only the clock and
asks you to rethink a call, then shows the route timing. The drill is optional and unscored.
See the [Clock Flip judge guide and verification](docs/clock-flip-proof.md).
Choose **Try one free call** on the title screen for the untimed Clock Flip practice: start with the
original short decision, then follow up to four authored situations. A route breakdown
shows the actual map's corridor times and objective time after each answer. It never writes a score or alters a match.
See the [route practice replay](docs/clock-flip-practice.md).

### Duel on two phones

Choose **Duel on two phones** (or press `P`) on the front page. No account, room code or game server is involved:

1. The first phone shows a code. The second phone scans it with its ordinary camera app, which opens Shotcall ready to join.
2. The second phone then shows its own code. The first phone scans it with its camera and goes back to its Shotcall tab.
   The link the camera opens hands the code to that waiting tab in the same browser. **Share link instead** and a paste field cover a phone without a camera or a laptop.
3. Both phones count down and play the same situations. Each phone has its own three calls; the faster right call scores more.
   **Rematch** on either phone starts another run on the same connection. If one phone leaves, the other says so and keeps no result.

The phones talk to each other directly over a WebRTC data channel. The codes carry only what that
connection needs (about 160 characters). The first phone runs the match and decides which calls count; the second
replays exactly what it reports, so both screens always show the same calls and scores.
Both phones need to reach each other: the same Wi-Fi, or one phone's hotspot, works best. A public STUN address
(`stun.l.google.com`) is offered so phones on different networks can still try; a venue Wi-Fi that isolates its
clients can block a duel, and the hotspot is the fallback. The one-screen duel and solo play are unchanged and stay fully offline.
See the [phone duel checks](docs/phone-duel.md).

### At an event booth

Open the game with `?booth=1` on the end of its URL. The front page shows **Booth mode**.
In booth mode, a solo or duel run with no accepted answer for 12 active seconds returns to the front page without saving a score. Regular web visitors are not sent into the attract demo or returned early for inactivity.
Either duel player's accepted answer keeps the run active. The attract demo, normal buzzer and ordinary play are unchanged.
In the standalone booth, the operator can use **Pause** during countdown, a choice, or its explanation. Both the match and decision clocks stop; player inputs are disabled and tactical information is covered. **Resume** continues the same run with the original committed scores and locked choices. Paused wall time does not count towards the idle timeout or speed bonus. **Quit** still discards an unfinished run. This is a supervised local control, not a protected operator account; leaving the game tab remains abandonment.

See the [20-turn booth endurance report](docs/booth-endurance.md) and the [first-visitor viewport checks](docs/first-visitor-viewport.md).

In a standalone game, choose **Open stand mode (new tab)**, then open the live spectator
board **before** starting a match. Keep the game visible on its screen. The **Arena board** tab can
sit on a second screen on the same device, in the same browser profile and exact origin. It shows
the current match phase, time remaining and each player's committed score, including an explicit PAUSED state with frozen totals. The live display does
not reveal the current choice, correct call, scenario, or unsaved player identifier. A run ends on
the game tab; leaving it clears the live state, while only completed Duel results and signed Solo
scores appear in the separate records. This is a read-only local display, not a network feed.
Regular play and embedded play do not broadcast live. See the [Arena board checks](docs/arena-board-proof.md)
and [live scoreboard protocol](docs/live-arena-night-proof.md).

## Build and run

You need a JDK 21. Everything else is fetched by the Gradle wrapper.

```sh
./gradlew jsBrowserDevelopmentRun     # serves the game with live reload
./gradlew jsBrowserDistribution       # production build in build/dist/js/productionExecutable
./gradlew jvmTest jsNodeTest          # runs the tests on the JVM and on Node
```

The production build is a folder of static files (one page, one script, one stylesheet, five font files).
It runs from any static host and needs no network once loaded.

### In IntelliJ IDEA

The project is tested and inspected in IntelliJ IDEA (Community 2025.2); see [AI_SHOWCASE.md](AI_SHOWCASE.md) for the full workflow. Open the folder, let the Gradle import
finish with a 21 JDK as Gradle JVM, and run `jvmTest` from the Gradle tool window.

The inspection profile the code is held to is checked in as `.idea/inspectionProfiles/Strict.xml`:
the default profile plus the stricter Kotlin inspections (unused symbols, visibility that can be
private, implicit types on public API, redundant constructs). *Code | Inspect Code* uses it, and so
does the command-line inspector:

```sh
"<IDEA>/bin/inspect.sh" "$PWD" .idea/inspectionProfiles/Strict.xml /tmp/shotcall-inspections -v2 -format json -d src
```

Run it on a fresh checkout: a project analysed once before its Gradle import keeps reporting nothing for Kotlin.

## How it is put together

The project is Kotlin Multiplatform with two targets. The rules of the game are plain Kotlin shared by both;
only the screen is specific to the browser.

```
content/                      the map and the situations, as JSON
src/commonMain/.../model      the data read from those files
src/commonMain/.../content    parsing and validation of packs
src/commonMain/.../game       session, scoring, deck, leaderboard
src/commonTest                tests of all of the above, run on JVM and Node
src/jsMain/.../ui             screens, canvas map, input, sound, storage
```

A few choices worth knowing about:

- **The session has no clock of its own.** Every call takes the current time as an argument. The same deck
  and the same calls at the same times always give the same score, which is what makes the timing rules
  testable to the millisecond.
- **Content is data.** Situations live in `content/scenarios/*.json` and follow
  `content/scenario.schema.json`. The build turns them into a source file, so the game carries them with it
  and the tests check exactly what ships: zones that exist, a relay somebody can be holding, clocks that fit
  the round, and the walking times quoted in the explanations.
- **Nothing leaves the machine.** The leaderboard is in local storage, read defensively: a damaged or
  tampered entry is cleaned or dropped, never trusted. Text reaches the page through `textContent` only and
  the page ships a strict content security policy.

## Writing situations

Add an object to a file in `content/scenarios/` (or add a new file there) and run the tests.

```json
{
  "id": "retake-out-of-time",
  "side": "defense",
  "clock": 9,
  "relay": { "state": "armed", "zone": "north-pad" },
  "us": [{ "zone": "link" }, { "zone": "link" }],
  "them": [{ "zone": "north-back", "seen": true }],
  "themAlive": 1,
  "prompt": "Relay armed North, 9 seconds on the fuse.",
  "calls": ["Retake North now", "Save the loadouts", "Go around through the Crane hall"],
  "best": 1,
  "why": "8 s to reach the pad plus 7 s to disarm is more than the 9 s left.",
  "tags": ["time", "retake", "economy"],
  "difficulty": 1
}
```

The rule for a good situation: one best call, defensible in one sentence with numbers the player can see.
The order of the calls is shuffled every time a situation is shown.

## Optional audio

**Music** starts off. Enable it from the front page to hear the quiet background loop
during active games, with **Sound** still acting as the master switch. Practice, spectator,
and idle screens do not play music, and the normal timer and verdict cues remain independent.

The four-bar loop is original procedural Web Audio synthesis in
[`Sound.kt`](src/jsMain/kotlin/shotcall/ui/Sound.kt), covered by this project's MIT licence.
It uses no recorded samples, downloads, or third-party audio assets.

## Licence

The code and the situations are under the [MIT licence](LICENSE). The Barlow typefaces in
`src/jsMain/resources/fonts` are under the SIL Open Font License, included next to them.
