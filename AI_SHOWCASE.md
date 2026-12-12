# How Shotcall was built: the workflow, and where IntelliJ IDEA fits

Shotcall was built over two days by one person, with an AI coding agent writing most of the code
and IntelliJ IDEA acting as the independent check on that code. This file explains that loop
honestly: what each tool did, what it caught, and what did not work. Every claim points to a commit
or a picture in this repository.

## The tools

| Tool | Role |
| --- | --- |
| Claude Code (Anthropic) | Coding agent: game rules, content validator, browser UI, tests, the 42 situations |
| IntelliJ IDEA Community 2025.2.6.5 (build IC-252.28539.166) | Gradle import, running the test suite, and the Kotlin inspections the code is held to |
| Gradle 9.9.4, Kotlin Multiplatform 2.5.0 | One engine compiled for the JVM (tests) and for the browser (the game) |
| GitHub Actions | Tests on every push, and the playable build published to GitHub Pages |

No JetBrains AI product (Junie, AI Assistant, JetBrains Air) was used for the original entry. The story
below is about the IDE. The **Tournament Mode** added today, however, was built entirely by **Junie**.

## The loop

1. **Rules first, as testable code.** The session never reads the clock: every call receives the
   current time as an argument, so a whole 75-second run can be replayed to the millisecond in a
   unit test. The agent wrote the engine (`src/commonMain/kotlin/shotcall/game`) against that rule.
2. **Content as data, checked like code.** The 42 situations live in `content/scenarios/*.json`.
   A Gradle task embeds them, and `PackValidator` plus the content tests check what actually ships:
   zones that exist on the map, travel times that match the map, clocks that make sense.
3. **An agent's code is reviewed by a tool that did not write it.** This is where IntelliJ IDEA
   comes in. An AI agent is fast and confident; it is also happy to leave a public type implicit or
   a helper nobody calls. The IDE's inspections do not care who wrote the line.
4. **Fix only what survives triage**, one commit per family of findings, tests green on JVM and
   Node before every push.

## What IntelliJ IDEA did

### A strict inspection profile, checked in

`.idea/inspectionProfiles/Strict.xml` is the default profile plus 78 stricter Kotlin (K2)
inspections: unused symbols, members that can be private, implicit types on public API, redundant
constructs. Spelling and grammar checks are off, because they flood a game full of call signs.
The whole `.idea` folder is committed (commit `5927577`), so anyone who opens the project gets the
same profile in *Code | Inspect Code*.

### The inspection run (11 December 2026)

The inspector ran from the command line against a fresh checkout, with the Gradle import done by
IntelliJ itself (`jvmMain`, `jvmTest` and `js` modules created):

```sh
"<IDEA>/bin/inspect.sh" "$PWD" .idea/inspectionProfiles/Strict.xml /tmp/shotcall-inspections -v2 -format json -d src
```

27 Kotlin files read, **156 findings**. Triage, done by reading each one:

- **55 were false positives in tests** (test functions and fixtures reported as unused).
- **Many were false positives in the browser UI**: private members of DOM classes reported as
  unused although they are used, which `grep` confirmed one by one.
- **The rest were real, and were fixed in commit `d4873a2`** (8 files, 21 lines added, 22 removed):
  the validator's limits were made private to the validator; the public entry points got explicit
  types; an unused helper (`Box.inset`) was deleted; a not-null assertion (`!!`) was removed from
  `Dom.clear`; an assignment was moved out of a `try` block in `Sound`.

### Lesson learned the hard way

The first inspection run reported **zero** Kotlin problems and 96,672 spelling remarks, almost all in
`build/`. The project had been analysed once before its Gradle import, and IntelliJ kept that
empty view of the Kotlin sources in its project cache. Inspecting a fresh copy (without `build/`,
`kotlin-js-store/`, `.kotlin`, `.gradle`) after the import fixed it. The README now says so.

### Tests from the IDE

The project opens in IntelliJ IDEA with the bundled JetBrains Runtime 21 as Gradle JVM (the machine
had no other JDK 21). The Gradle sync took 11.6 seconds, and `jvmTest` from the Gradle tool window
passed **47 tests out of 47**:

![IntelliJ IDEA: Gradle tool window, jvmTest, 47 tests passed](docs/jetbrains/intellij-tests.png)

### What did not work

In the editor, `commonMain` files such as `Deck.kt` show "Unresolved reference" on standard-library
calls, although Gradle compiles them and every test passes. Installing the free Kotlin Multiplatform
plugin did not help (it requires the Android plugin, which IntelliJ IDEA Community does not load).
The cause is still unknown. For now the command-line inspector and the Gradle tool window are the
reliable parts of the IDE on this multiplatform project.

## What the IDE changed in the game

- Smaller public surface: the content validator exposes only what the game needs.
- No hidden crash path in the DOM helpers (`!!` removed).
- A profile anyone can rerun before a pull request, from the IDE or from a terminal.

The AI agent made the game exist in two days. IntelliJ IDEA is what made the result reviewable.

---

## What Junie built: offline tournament mode

Shotcall already ran solo and local duels. A crowded booth also needs a second screen the
audience can follow, and two scoring windows must not overwrite one another. We asked Junie
in IntelliJ IDEA to build the spectator view and solve those problems without a server.

- [SpectatorScreen.kt](src/jsMain/kotlin/shotcall/ui/SpectatorScreen.kt) adds a live leaderboard
  and recent duels at `?spectator=1`, for another window in the same browser profile and origin.
- [Store.kt](src/jsMain/kotlin/shotcall/ui/Store.kt) stores one event per run ID instead of rewriting
  the whole leaderboard. Browser storage events drive the spectator; records rebuild the
  display on reload. No external service is needed.
- [Session.kt](src/commonMain/kotlin/shotcall/game/Session.kt) carries the same run ID through
  completion and result recovery. The scoring window can resume an unsigned solo result,
  while the spectator receives only recorded results.

### What testing changed

Before the change, independent Chrome windows could both show their own new score while a fresh
observer saw only one; that happened twice in our baseline tests. On Junie's review build, five
clean Chrome runs observed both scores live and after reopening the spectator. They also checked
normal pending-result recovery, the player's highlighted row, Skip and attract demo leaving no
scores, and duel results surviving reload.

The independent follow-up review deliberately interrupted pending cleanup after a confirmed write,
then simulated a browser storage quota error on a different run. Those tests exposed two issues:
a recovered form could replace an already-saved tag, and a failed write appeared successful.
The follow-up checks a saved run ID directly, not just the visible ranking, and retains the
unsigned result with a retry message when a score cannot be saved.
[StoreTest.kt](src/jsTest/kotlin/shotcall/ui/StoreTest.kt) covers the stored-ID and failed-write behavior.

### Try it

Serve the build at one local address. Open `?booth=1` for play and `?spectator=1` in a
second window of the same browser profile. Complete a solo run, save a tag, and watch the
spectator change without refreshing. Complete a duel to show the recent-duels feed. This is a
same-browser, same-origin mode, not a networked tournament.
