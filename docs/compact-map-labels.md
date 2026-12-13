# Compact tactical-map annotations

Some phone frames left the playing field about 73 CSS pixels high. On the prior public build, the Furnace label could leave the canvas and Office and Control room could overlap. The timed map now places each name and travel-time badge within the field without reducing its 10 px type. Moved travel badges retain a thin leader to the original corridor; actors and relay remain separate. This does not resize the map or any answer button.

The smaller-canvas layout is cached by display dimensions, a font-width signature, and the relay state and zone. It reserves both the marker and the visible ARMED/RELAY tag before placing static labels. The full-size map, idle demo and separate Arena keep their existing drawing path. No rule, clock, score, or stored data was changed.

## Browser proof

In a real Chromium and Firefox, begin a Duel from the title and use scripted browser clocks to visit each of the 42 authored situations. Capture the actual Canvas text calls and compare measured glyph bounds, while confirming each screen still draws ten room names and fifteen travel values, includes any visible objective tag in the measurements, and confirms that all six native answer buttons stay above the fold at a minimum 44 CSS px.

- At 568×320, the previous public distribution had 59 clipped glyph boxes in Chromium and 60 in Firefox, and 305 pairwise overlapping glyph boxes in each browser across the scenario set. The candidate had zero such clipped boxes and zero overlapping glyph pairs in both.
- At 320×568, both changed from 84 clipped boxes / 259 overlapping glyph pairs to zero / zero.
- At 390×844 and 1280×720 the measured map sizes and pairwise metrics remain unchanged. The desktop does not use this compact path.

Measures count repeated draws of the same label across distinct situations, not unique labels or people. Browser instrumentation does not prove a physical phone viewing distance or novice comprehension; thin leaders are a placement aid and do not change path times. Local use starts at the same normal Play button; the underlying screenshots and scripts are retained for independent review.
