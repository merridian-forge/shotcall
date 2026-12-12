// Run with playwright-cli run-code --filename scripts/check-debrief.js on the served build.
async (page) => {
  const failures = [];
  page.on('pageerror', e => failures.push(e.message));
  page.on('console', m => { if (m.type() === 'error') failures.push(m.text()); });
  const check = (v, message) => { if (!v) throw new Error(message); };
  await page.clock.install();
  await page.reload();
  for (const duel of [true, false]) {
    const name = duel ? 'Duel, two players' : 'Play solo';
    if (!duel) await page.setViewportSize({ width: 390, height: 844 });
    await page.getByRole('button', { name: new RegExp(name) }).click();
    await page.clock.fastForward(3100);
    const calls = page.locator('.player-1 .call-text');
    const capture = await calls.allTextContents();
    check(capture.length === 3 && capture.every(Boolean), 'three visible choices');
    await page.clock.runFor(250);
    await page.keyboard.press('1');
    if (duel) {
      await page.clock.runFor(125);
      await page.keyboard.press('9');
    }
    const best = await page.locator('.player-1 .is-best .call-text').textContent();
    const why = await page.locator('.brief .why').textContent();
    await page.clock.fastForward(75000);
    await page.clock.fastForward(1600);
    const summary = page.locator('.round-review summary');
    await summary.focus();
    await page.keyboard.press('Enter');
    const review = page.locator('.review-content');
    check(await review.isVisible(), 'opened debrief by keyboard');
    const previous = page.getByRole('button', { name: 'Previous round' });
    while (await previous.isEnabled()) await previous.click();
    const first = await review.innerText();
    check(first.includes(capture[0]) && first.includes(best) && first.includes(why), first);
    if (duel) check(first.includes(capture[1]) && first.toLowerCase().includes('player 2'), first);
    await page.getByRole('button', { name: 'Next round' }).click();
    check((await review.innerText()).includes('Time ran out'), 'timeout missing');
    check(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), 'horizontal overflow');
    console.log(duel ? 'Duel debrief passed' : 'Mobile solo debrief passed');
    if (duel) await page.getByRole('button', { name: /Front page/ }).click();
  }
  check(!failures.length, failures.join('\n'));
}
