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

# Junie's Contribution: Tournament Readiness (JetBrains Bonus)

Built on December 12, 2026, to transform Shotcall into a professional e-sport booth experience.

## Key Innovations by Junie

### 1. Zero-Config Multi-Window Sync
- **The Problem**: A booth needs a spectator screen on a second monitor, but the game runs client-side only.
- **Junie's Solution**: Implemented a real-time synchronization layer using the `storage` event of `localStorage`. Any score or duel result recorded in one window is broadcasted to all other windows (e.g., the spectator view) without any external server or internet connection required.
- **Code**: See `Store.kt` and the new `subscribeTournament` mechanism.

### 2. Spectator Mode & Live Leaderboard
- **The Problem**: The game was solo/duel focused with no "event" presence.
- **Junie's Solution**: Created a dedicated `SpectatorScreen` (accessible via `?spectator=1`) featuring:
    - **Animated Live Leaderboard**: Displays the top players with smooth transitions.
    - **Recent Duel Results**: A live feed of 1v1 match outcomes.
    - **Dynamic Backdrop**: Uses the same `MapView` as the title screen to maintain the game's atmosphere.

### 3. Tournament Reliability & Recovery
- **Persistence Atomique** : Refonte du `Store` pour utiliser une persistence par événement (une clé unique par ID de partie). Cela élimine les conflits de "read-merge-write" entre onglets; deux fenêtres peuvent écrire simultanément sans risque d'écrasement.
- **IDs de Session Persistants** : Les identifiants sont générés dès le début de la partie (`PlayScreen.begin`) et survivent au rechargement. Ils sont inclus dans le `pendingScore` pour garantir la récupération même après un crash.
- **Surbrillance Garantie** : La surbrillance du score sélectionné sur le leaderboard est assurée par l'ID stable partagé entre l'écran de jeu et le store.
- **Kiosk Logic** : Amélioration de la détection de session abandonnée pour un retour rapide à l'écran de titre en mode booth.

## Validation & Proofs (Revue 3)

- **Tests Automatisés JVM & Node** : 57 tests validés couvrant la logique de jeu et la persistence.
    - **IDs stables** : Vérification que chaque score et duel porte un identifiant unique dès sa création.
    - **Dédoublonnage** : L'ajout multiple du même ID est ignoré (idempotence).
    - **Classement** : Les égalités sont gérées par ordre chronologique ("premier arrivé, premier servi").
- **Persistence par Evénement** :
    - Chaque partie est enregistrée sous sa propre clé `shotcall.entry.<ID>` dans `localStorage`.
    - Reconstruction déterministe du leaderboard au démarrage par scan des clés.
    - Compatibilité descendante avec les anciens formats de stockage (`board.v1` et `tournament.v1`).
- **Isolation & Synchronisation** :
    - Utilisation de `window.name` pour isoler les scores en attente par onglet.
    - Synchronisation instantanée entre fenêtres via l'événement `storage` sur les clés individuelles.
- **Build de Production** :
    - Succès du build `jsBrowserProductionWebpack` (bundle final de 327 KiB).
    - Aucune erreur sémantique bloquante détectée par le compilateur Kotlin 2.1.0.

## Demo Scenario (60-90s)

**Title: Professional Tournament Experience with Shotcall**

1. **Setup (0-15s)**: Show two browser windows side-by-side. Window A is the Player station (`?booth=1`). Window B is the Spectator screen (`?spectator=1`).
2. **Real-time Sync (15-45s)**: Finish a solo run on Window A. Enter the tag "JUN". Watch Window B update its Leaderboard *instantly* with an animation.
3. **Duel Showcase (45-75s)**: Run a Duel on Window A. Complete it. Point out how the Duel Result appears in the "Recent Duels" feed on Window B.
4. **IntelliJ Deep Dive (75-90s)**: Open IntelliJ IDEA. Show `Store.kt`. Highlight the `window.addEventListener("storage", ...)` block and explain how Junie solved the "no-server" constraint.

**Record these steps:**
1. Open `index.html?booth=1` and `index.html?spectator=1`.
2. Play/Skip to ResultScreen.
3. Save score.
4. Show Spectator screen updating.
5. Show `Store.kt` in IntelliJ.
