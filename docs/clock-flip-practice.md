# Clock Flip route practice

From the normal game home page, choose **Try one free call**. The first decision remains the
same: the Coolant room to South pad takes 3 seconds, the disarm takes 7, and changing
12 seconds to 8 flips the best call. After a response, two tracks compare the same
route against both deadlines on one scale: 2 seconds left originally, 2 seconds
short after the change. The margins are stated in text, not just color. Arithmetic
and labeled route steps give the source of the comparison. **Next situation** is optional; the normal Solo and Duel launch paths
do not require practice.

The preview visits four independently authored cases in a stable order:

| Original → changed clock | Map walk + objective | Changed clock fits the route? |
| --- | --- | --- |
| 12 → 8 s | 3 s + 7 s disarm | No |
| 6 → 14 s | 3 s + 7 s disarm | Yes |
| 8 → 16 s | 6 s + 4 s arm | Yes |
| 9 → 23 s | 8 s + 7 s disarm | Yes |

Read each timed leg and the objective in “Read the route.” The values come from the same
map graph and rules as play. Extra commentary is available under **Why the call changes**.
These scenarios establish whether an uncontested objective fits, not whether a fight or
retake is guaranteed. The next situation moves focus to the new question; the progress is
available to assistive technology. Replay starts fresh, without touching saved data.

The practice can be completed in a browser with keys or touch. It remains optional, unscored,
and preserves the normal booth hand-off. On short screens you may need to scroll to the
post-answer route and additional situations; the initial choices and first proof are visible
in the tested 320×568 portrait frame. This is scripted browser evidence, not a human learning study,
physical handset proof, or a claim that the densest in-game landscape map has been redesigned.

To verify the four exact comparisons and their reveal/keyboard behavior, run
`scripts/check-clock-comparison.js` in Chromium against the production build.
It also checks compact portrait, compact landscape, desktop, replay, storage and overflow.

## First-call wording check

The title uses “Try one free call” before introducing the Clock Flip name. Every
practice card states the changed time alongside the walk and objective costs; the
answer and comparison still appear only after a choice. On a short landscape
screen this untimed preview can scroll, just as before. The separate timed Solo
and Duel launch paths retain their existing layouts and rules.

Run `scripts/check-coach-preview.js` against the production build to verify the
cold 320×568 keyboard path, visible clue, feedback, focus return and idle hand-off.
Automated timing measures browser response, not how long someone needs to
understand a call.
