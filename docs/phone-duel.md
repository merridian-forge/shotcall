# Duel on two phones: design and checks

## What a player does

1. Phone A: front page, **Duel on two phones**. It shows a code.
2. Phone B: ordinary camera app on that code. Shotcall opens ready to join and shows a code of its own.
3. Phone A: camera app on phone B's code, then back to the Shotcall tab. The duel counts down on both phones.

![First phone, step 1](phone-duel/pair-first-phone.png) ![Second phone during a round](phone-duel/duel-second-phone.png)

## How it works

- **Transport.** A WebRTC data channel, ordered and reliable, directly between the two browsers.
  There is no game server, no room code, no account and no analytics.
- **Signalling by camera.** `shotcall.net.Handshake` keeps only what a data channel needs from each
  session description (ICE username and password, DTLS SHA-256 fingerprint, UDP candidates) and
  writes it back into a complete description on the other side. A code is about 160 characters.
  The answer link, opened by phone A's camera in a new tab, hands the code to the waiting tab
  through `BroadcastChannel` and `localStorage` in that same browser, then the address is cleared.
  A pair id in both codes stops an answer from pairing with a different duel.
- **One referee.** `DuelHost` (phone A) owns the only session that decides: it applies phone B's presses
  when they arrive and sends every accepted call, and a tick each time its session changes phase.
  `DuelMirror` (phone B) never advances on its own clock; it replays those messages in order, so both
  phones show the same calls, verdicts and scores. Phone B's clock display is estimated between reports.
- **Limits.** Both phones must reach each other: same Wi-Fi or one phone's hotspot. `stun.l.google.com`
  is offered for phones on different networks. A Wi-Fi that isolates clients blocks the duel; the
  hotspot is the fallback. Phone A's camera must open the link in the browser that holds the game tab.

## Checks

| Check | Result |
| --- | --- |
| `HandshakeTest` (JVM + Node): Chrome-shaped offer survives encode and rebuild, TCP candidate dropped, broken or foreign codes refused | pass |
| `PhoneDuelTest.theGuestReplaysExactlyTheHostsDuel`: 40 full duels, random presses from both phones, guest presses delayed 10 to 300 ms, wire read at random pace; scores, reviews and phase identical | pass |
| [`scripts/check-phone-duel.mjs`](../scripts/check-phone-duel.mjs): two isolated Chrome profiles at 390 × 844 with touch, real WebRTC, both QR codes decoded by jsQR to the exact link | 22 rounds answered on both, identical HUD and result on both, Rematch restarts both on the same connection, quitting on one shows **Rival left** on the other, no page or console error |

Not yet checked: two physical phones (Android Chrome and iOS Safari) on a venue Wi-Fi and on a hotspot.
That is the next step before the booth, with this protocol:

1. Phone hotspot on phone A, phone B joined to it. Pair, play one full run, Rematch, play again.
2. Same on an ordinary Wi-Fi. Then with phone A on Wi-Fi and phone B on mobile data.
3. For each: pairing time from the first code to the countdown, and whether the two final scores match.
