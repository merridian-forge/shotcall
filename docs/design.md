# Shotcall: game design

Shotcall is a booth game about game sense. A tactical situation appears on the map, the clock runs, and the
player makes the captain's call. Reading the round matters, aim does not.

## One session

- A session lasts **75 seconds**. Situations come one after another until the clock runs out.
- Each situation shows the map, both teams, the objective, the round clock and three calls.
- The player has **6 seconds** per situation. No answer counts as a wrong call.
- Once the call is made, the right one plays out on the map while its reason is shown: the way the team
  walks, with the seconds it costs, or a ring around the zones it keeps. A pack describes this with `play`.
- After the answer the right call is marked and one line explains why. A right call moves on after 1.6 s;
  a wrong call or a timeout keeps the reason on screen for 3.2 s, long enough to read it and too long for
  guessing to pay.
- Walking times are written on every corridor of the map, and the arm, disarm and fuse times sit under it,
  so every call can be worked out from what is on screen.

## Scoring

| Event | Effect |
| --- | --- |
| Right call | 100 points × streak multiplier |
| Speed bonus | up to +50, linear from 0 s to 6 s, also multiplied |
| Streak | multiplier goes 1, 2, 3, 4, 5 and stays at 5 |
| Wrong call or timeout | no points, multiplier back to 1 |

A player who reads each situation in about three seconds and never misses sees 16 of them and scores
8,750. Answering at random as fast as possible scores under a third of that; a test keeps it that way.

## Modes

- **Solo.** One player against the daily leaderboard.
- **Duel.** Two players on one screen get the same situations at the same time. The situation closes when both
  have called or the six seconds are over. The faster right call takes the speed bonus. Built for a visitor
  against a pro player on the booth.

## The round being read

The situations use a neutral five-against-five objective format, with original names:

- The attacking side must arm the **relay** on one of two pads, **North** or **South**. A relay takes 4 s to arm
  and goes off 40 s later.
- The defending side wins by holding until the round clock (100 s) runs out, or by disarming the relay (7 s).
- Players carry **credits** between rounds. Losing a full loadout hurts the next round, which is why saving
  is sometimes the right call.
- Tools are generic: **smoke** blocks sight, **flash** blinds, **scan** reveals an area.

## The map: Foundry

Foundry is drawn as flat geometric zones. Zone ids are stable, they are used by the scenario files.

| Id | Name | Side |
| --- | --- | --- |
| `att-spawn` | Loading dock | attackers |
| `mid` | Crane hall | neutral |
| `north-lane` | Catwalk | approach to North |
| `north-pad` | North pad | objective |
| `north-back` | Furnace | behind North |
| `south-lane` | Tunnel | approach to South |
| `south-pad` | South pad | objective |
| `south-back` | Coolant room | behind South |
| `link` | Control room | connects both pads on the defending side |
| `def-spawn` | Office | defenders |

Rotation times between zones are part of the map data, because most calls come down to "can we get there in time".

## What makes a call right

Every situation has exactly one best call and it must be defensible with numbers on the screen:

1. **Time.** Can the action finish before the round clock or the relay timer?
2. **Numbers.** Who has more players, and where are they?
3. **Economy.** Is the round still winnable, or is saving the loadouts worth more?
4. **Information.** What do we know, and what does the other team know?

Each scenario stores its reasoning in one sentence. If the reasoning needs more than one sentence, the situation
is too ambiguous for a six-second decision and is rewritten.

## Content packs

Situations live in data files (`content/scenarios/*.json`), validated against `content/scenario.schema.json`.
The public game ships with original, hand-written situations. A separate local tool can build extra packs from
licensed match data for a booth; those packs are loaded from disk and are never part of this repository.

## Booth requirements

- Readable from two metres: large type, high contrast, one focal point per screen.
- Playable with a mouse, a touch screen or three keys: `1` `2` `3`, and `8` `9` `0` for the second player.
  Keys are read by position, so they sit in the same place on every keyboard layout.
- No account and no network. Fonts, sounds and situations ship with the game, and the leaderboard is kept
  on the machine.
- After 20 s without input on the front page the game plays by itself until somebody touches it. The result
  screens go back to the front page after 40 s.
- A run cannot be paused. Leaving the tab ends it without a score.
- Tags on the board are three letters or digits, arcade style.

### After the buzzer

The results page keeps the calls from this run in memory. Open **Review your calls** to revisit
the first miss, then move through the rounds in either direction. A duel shows each seat's actual
choice and response time next to the correct call and the tactical explanation. A full six-second
timeout counts as a miss. If the run cuts a decision short, only calls already made count.
The debrief is discarded when the player leaves the result screen. The leaderboard stores only totals.


### Tournament integration notes

The debrief compares the exact choices shown during the live run. Reload can recover an unsigned
solo score, but not the round history, and the recovered result says so explicitly. The spectator
does not receive unsigned runs or debrief history.

Input arriving after the displayed turn expires cannot answer a later, unseen turn, and an
in-progress reveal ends on the session buzzer. The existing score policy is unchanged: if the
session buzzer cuts off a decision, absent calls do not count as attempts, including when the
decision deadline coincides exactly with the buzzer. Only accepted inputs reset the booth timer.
