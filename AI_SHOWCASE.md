# Shotcall: a verified JetBrains workflow

The first Shotcall build used Claude Code for implementation and IntelliJ IDEA
for code review. Junie later implemented the offline tournament feature; an
independent follow-up then fixed two storage edge cases. The evidence below
separates those contributions.

## The tools

| Tool | Role |
| --- | --- |
| Claude Code (Anthropic) | Original game rules, content validator, browser UI, tests, and scenarios |
| IntelliJ IDEA Community 2025.2.6.5 (build IC-252.28539.166) | Gradle import, running tests, and Kotlin inspections |
| JetBrains Junie in IntelliJ IDEA | Offline spectator board, per-run score storage, and unsigned-score recovery |
| Gradle 9.9.4, Kotlin Multiplatform 2.5.0 | One engine compiled for JVM tests and the browser |
| GitHub Actions | Tests on pull requests and main; deployment from main |

Junie, JetBrains Air and JetBrains AI Assistant were not used for the original
prototype. This case study does not attribute the original game to Junie or
claim that Junie performed the independent regression work.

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

The IntelliJ inspections gave the prototype a repeatable review gate.

---

## What Junie built: offline tournament mode

**The task:** Let a booth operator show a live scoreboard on a second monitor,
with no server and no Internet dependency. Preserve a local solo or duel result
even if another window also saves. We asked Junie in IntelliJ IDEA to implement
the spectator view and the storage changes. This is a task summary, not a quoted
prompt or a reconstruction of a private session.

### From symptom to a reviewable change

The [pre-Junie booth build](https://github.com/merridian-forge/shotcall/commit/0db12cb51e0cd372fec864ba521dea8d29a2396d)
stored the whole leaderboard as one value. In two observed Chrome runs, both
players saw their own new score, but a newly opened observer saw only one:
one window's write had replaced the other window's update.

The [imported Junie review](https://github.com/merridian-forge/shotcall/commit/e1bff9b5cb1fac9d9952b539f9fdfebe06d1655a)
shows the actual implementation. It assigns a stable ID to each run, writes an
independent record for each score or duel, and updates the spectator via browser
storage events. A fresh viewer rebuilds the board from those records. It also
recovers an unsigned solo score after reload. The same browser profile and
origin are required; this is not multi-machine networking.

| Check | Before or on the initial review | After |
| --- | --- | --- |
| Two solo saves from separate windows | Both local rows appeared, but one score disappeared from a fresh observer in two baseline observations. | On the Junie review build, both scores appeared live and after reopening the spectator in five repeated Chrome runs. |
| Interrupted pending cleanup after a confirmed save | On the Junie review build, reloading reopened the signing form. Signing again as a different tag replaced the original tag. | The original tag remains; reload does not offer a second signature. |
| Browser quota error while saving a score | On the Junie review build, the player saw a highlighted score, but the live and fresh spectator had no entry, and the unsigned result was lost. | The player sees a retry message, no score is published, and the unsigned result can be recovered and saved once. |

A [recorded five-attempt replay](docs/jetbrains/junie-score-replay.txt) reproduced
the difference: a fresh observer kept both scores in 0/5 legacy attempts and 5/5
attempts on each of the Junie review and independently hardened builds. These
are scripted observations, not an estimate of how often the race would occur
at a booth.

The bottom two rows were found and fixed during **independent follow-up review**,
not by Junie. The [hardening diff](https://github.com/merridian-forge/shotcall/commit/732f2249aecfc52a9cab2e98ec10d98915237788)
shows the durable-ID check and explicit failed-write path. The
[stored-ID and failed-write unit tests](src/jsTest/kotlin/shotcall/ui/StoreTest.kt)
cover a saved score outside the visible ranking and rejection of an unsaved
ghost score. The [release CI](https://github.com/merridian-forge/shotcall/actions/runs/49008895906)
and [subsequent endurance report](docs/booth-endurance.md) are separate evidence,
not measurements of Junie's speed or work share.

### Reproduce or watch it work

The [revision guide and evidence record](docs/jetbrains/junie-workflow-evidence.md)
links the historical artifacts and shows how to replay the checks in a disposable
Chrome profile. The quota and interrupted-cleanup cases are deliberate local
fault simulations; no production scoreboard or real player's data is touched.

To see the shipped behavior, open [play](https://merridian-forge.github.io/shotcall/?booth=1)
and the [spectator view](https://merridian-forge.github.io/shotcall/?spectator=1)
in two windows of the same regular browser profile. Finish a solo run and
save a tag; the other window updates without refreshing. Complete a duel to
see its result on the spectator display.
