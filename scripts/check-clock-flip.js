// Run with playwright-cli run-code --filename scripts/check-clock-flip.js against a local build.
async (page) => {
  const expect = (condition, message) => { if (!condition) throw new Error(message); };
  const pageErrors = [];
  page.on('pageerror', e => pageErrors.push(e.message));
  await page.clock.install();
  await page.reload();
  for (const duel of [true, false]) {
    const viewport = duel ? { width: 1280, height: 720 } : { width: 320, height: 568 };
    await page.setViewportSize(viewport);
    await page.getByRole('button', { name: duel ? /Duel, two players/ : /Play solo/ }).click();
    await page.clock.fastForward(3100);
    await page.keyboard.press('1');
    if (duel) await page.keyboard.press('9');
    await page.clock.fastForward(75000);
    await page.clock.fastForward(1600);
    const panel = page.locator('.clock-flip');
    const summary = panel.locator('summary');
    expect(await summary.isVisible(), 'Clock Flip is present after the real timed game');
    const stores = () => page.evaluate(() => JSON.stringify(localStorage));
    const before = await stores();
    await summary.focus();
    await page.keyboard.press('Enter');
    let body = await panel.innerText();
    expect(/From your run|Training round/i.test(body) && /Original clock.*Changed clock/is.test(body), body);
    expect(!body.includes(' s needed'), 'No answer leaked before the choice');
    expect(await panel.locator('.flip-comparison').count() === 0, 'No comparison leaked before the choice');
    const buttons = panel.getByRole('button');
    expect(await buttons.count() === 2, 'two native choice buttons');
    await page.keyboard.press('Tab');
    await page.keyboard.press('Enter');
    body = await panel.innerText();
    expect(/Good call|Reconsider the clock/.test(body), body);
    expect(/\d+ s travel \+ \d+ s to (arm|disarm) = \d+ s needed/.test(body), body);
    const results = await panel.locator('.flip-clock-row').allTextContents();
    expect(results.length === 2 && /Original clock.*(left|short)/.test(results[0]) &&
      /Changed clock.*(left|short)/.test(results[1]), 'Completed run compares both deadlines');
    expect(await buttons.first().getAttribute('aria-pressed') === 'true', 'keyboard choice announced');
    await buttons.last().click();
    expect(await buttons.last().getAttribute('aria-pressed') === 'true', 'pointer choice announced');
    expect(await buttons.first().getAttribute('aria-pressed') === 'false', 'previous choice cleared');
    expect(await stores() === before, 'untimed challenge did not modify any local storage');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), 'no horizontal overflow');
    expect(await page.locator('.round-review summary').isVisible(), 'old review remains accessible');
    console.log(duel ? 'Duel Clock Flip passed' : '320px solo Clock Flip passed');
    if (duel) await page.getByRole('button', { name: /Front page/ }).click();
  }
  expect(!pageErrors.length, pageErrors.join('; '));
}
