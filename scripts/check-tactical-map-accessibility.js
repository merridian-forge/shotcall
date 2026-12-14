// Run with Playwright against the production build. Chromium only: inspect the native AX tree.
// Usage: playwright-cli run-code --filename scripts/check-tactical-map-accessibility.js
async (page) => {
  const expect = (condition, message) => { if (!condition) throw new Error(message); };
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  const ax = await page.context().newCDPSession(page);
  await page.clock.install({time: new Date('2026-12-14T02:10:00Z')});
  for (const [mode, width, height] of [['solo', 320, 568], ['duel', 568, 320]]) {
    await page.setViewportSize({width, height});
    await page.reload();
    await page.getByRole('button', {name: mode === 'duel' ? /Duel, two players/ : /Play solo/}).click();
    await page.clock.fastForward(3100);
    const mapAX = async () => {
      const {nodes} = await ax.send('Accessibility.getFullAXTree');
      const maps = nodes.filter(n => !n.ignored && n.role?.value === 'image' && n.name?.value === 'Tactical map');
      expect(maps.length === 1, 'Expected one Tactical map image in the real Chromium AX tree');
      return maps[0].description?.value ?? '';
    };
    const first = await mapAX();
    expect(first.includes('Your team:') && first.includes('Opponents seen:') &&
      first.includes('Opponents last seen:') && first.includes('Corridor times:'), first);
    expect(await page.locator('#tactical-map-facts').getAttribute('aria-live') === null, 'No live-region interruption');
    expect(!await page.locator('#tactical-map-facts').isVisible() &&
      !await page.locator('#tactical-map-corridors').isVisible(), 'Descriptive text does not occupy layout space');
    const targets = await page.locator('.call').evaluateAll(buttons => buttons.map(button => {
      const r = button.getBoundingClientRect();
      return {x:r.x, y:r.y, w:r.width, h:r.height, right:r.right, bottom:r.bottom};
    }));
    expect(targets.length === (mode === 'duel' ? 6 : 3) && targets.every(r =>
      r.w >= 44 && r.h >= 44 && r.x >= 0 && r.y >= 0 && r.right <= width && r.bottom <= height),
      'Existing compact touch targets remain in view and at least 44 px');
    expect(await page.locator('canvas.map').getAttribute('tabindex') === null, 'No extra keyboard tab stop');
    expect(await page.locator('.why').innerText() === '', 'No solution announced while deciding');

    await page.keyboard.press('1');
    if (mode === 'duel') await page.keyboard.press('9');
    expect(await mapAX() === first, 'Reveal animation does not rewrite the map facts');
    expect((await page.locator('.why').innerText()).length > 0, 'Existing reveal explanation still works');
    await page.clock.fastForward(3500);
    const next = await mapAX();
    expect(next.includes('Corridor times:'), 'Map remains described in the next round');
    expect(next !== first, 'A different map round replaces, rather than appends, its facts');

    await page.clock.fastForward(75000);
    await page.clock.fastForward(1600);
    expect(await page.locator('.round-review summary').isVisible(), 'Completed run keeps its debrief');
    expect(await page.locator('#tactical-map-facts').count() === 0, 'No stale facts after match');
    if (mode === 'solo') {
      const skip = page.getByRole('button', {name: /Skip/});
      if (await skip.isVisible()) await skip.click();
      await page.getByRole('button', {name: /Front page/}).click();
    }
    console.log(`${mode} ${width}×${height}: native AX description, live update, unchanged input and debrief`);
  }
  expect(errors.length === 0, errors.join('; '));
};
