# Arena board: give the audience a clear result

Open the game in one tab and the same base URL with `?spectator=1` in another tab in the **same browser profile**. Complete a Duel on the play tab. The board updates without refresh; it labels both seats and shows the winner in words, not only in color. An abandoned run does not create a result, and a signed Solo score updates the separate leaderboard. This historical report covers the completed-result board; the later live-score candidate described in [Live scoreboard protocol](live-arena-night-proof.md) is a separate, local stand-mode feature. It still does not display current player positions or choices. Different website origins or devices do not share results.

## What changed

The earlier two-column view could clip a Duel card at narrow widths. The top result now has a clear place, separate from the solo board, and both seats keep their own labels at all tested widths. The decorative map is a static background: it redraws on viewport resize, not every frame, and the result pane adds no animation. Only a genuinely new completed duel updates the polite screen-reader status message.

## Verification method

Compare the game-to-board flow in two ordinary local browser tabs using the previous release `85b2ef9` and this candidate. In the scripted geometry test a legal two-player round plus an accelerated browser clock produces the same result through the actual game entry; this is not a timing or human-usability test. Check both score values, the explicit winner, separate seat labels, and no clipped featured result at 320×568, 390×844, 568×320, 1280×720 and 1920×1080 with Chromium and Firefox. At 1280×720 the main result score styles measure 76.8 CSS pixels (previously 35 on the tested Chromium build). On the tested 320-wide viewport the previous Duel card reached about x=477 pixels and was clipped; the new card fits.

Canvas instrumentation saw no additional paints after the initial render over a 320 ms hold, compared with about 19–20 animation-frame calls on the previous build. This measures the decorative spectator canvas, not browser-wide CPU, power, or physical display legibility. Check the game/board on a real booth display with first-time visitors before claiming a tested viewing distance. The board shows scores from this browser only.

The separate local storage-event fixture checks each winner direction, a tie with no highlighted winner, and a same-origin record deletion/clear initiated in another tab. The board updates from the actual remaining data rather than keeping a stale winner; revisiting a prior result does not announce a new match. A board on a different local origin does not receive those events. This is not a reset command in the product.

Computed foreground contrast over all three declared featured-card gradient stops: winning score ≥10.58:1, other score ≥11.81:1, Player 1 label ≥7.16:1, Player 2 label ≥8.51:1, muted VS ≥5.15:1. These color-pair calculations are not a full accessibility audit. The compact landscape result, not the entire history, fits above the fold at 568×320; longer history remains scrollable.
