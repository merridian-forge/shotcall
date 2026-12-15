// Run with playwright-cli run-code --filename scripts/check-clock-comparison.js against production.
async page => {
  const expect = (condition, message) => { if (!condition) throw new Error(message); };
  const pageErrors = [];
  page.on('pageerror', error => pageErrors.push(error.message));
  const results = [];
  const cards = [
    { before: 12, after: 8, needed: 10 },
    { before: 6, after: 14, needed: 10 },
    { before: 8, after: 16, needed: 10 },
    { before: 9, after: 23, needed: 15 },
  ];
  const margin = (clock, needed) => clock > needed
    ? `${clock - needed} s left` : `${needed - clock} s short`;
  const storage = () => page.evaluate(() => JSON.stringify(localStorage));
  for (const [width, height] of [[320, 568], [568, 320], [1280, 720]]) {
    await page.setViewportSize({ width, height });
    await page.reload();
    const before = await storage();
    await page.getByRole('button', { name: 'Try one free call' }).click();
    const panel = page.locator('main.coach .clock-flip');
    const proof = panel.locator('.flip-comparison');
    for (const [i, card] of cards.entries()) {
      expect(await proof.count() === 0, 'No clock comparison disclosed before choosing');
      expect(!(await panel.innerText()).includes('Best call now'), 'No answer disclosed before choosing');
      const choices = panel.getByRole('group', { name: 'Choose a call for the changed clock' }).getByRole('button');
      expect(await choices.count() === 2, 'The same two choices remain');
      expect((await choices.first().boundingBox()).height >= 44, 'Choice remains a 44px touch target');
      if (i === 0) { await choices.first().focus(); await page.keyboard.press('Space'); }
      else await choices.last().click();
      expect(await proof.count() === 1, 'Expected one after-choice comparison on the same timeline scale');
      const rows = proof.locator('.flip-clock-row');
      expect(await rows.count() === 2, 'Both clock results should be visible without expanding help');
      const deadline = await rows.locator('.flip-deadline').evaluateAll(nodes => nodes.map(n => parseFloat(n.style.left)));
      const routeEnd = await rows.locator('.flip-action').evaluateAll(nodes =>
        nodes.map(n => parseFloat(n.style.left) + parseFloat(n.style.width)));
      const scale = Math.max(card.before, card.after, card.needed) + 2;
      for (const [row, clock] of [card.before, card.after].entries()) {
        const label = row === 0 ? 'Original clock' : 'Changed clock';
        const text = await rows.nth(row).innerText();
        expect(text.includes(label) && text.includes(`${clock} s`) && text.includes(margin(clock, card.needed)), text);
        expect(Math.abs(deadline[row] - 100 * clock / scale) < 0.02, 'Deadline marker uses shared scale');
        expect(Math.abs(routeEnd[row] - 100 * card.needed / scale) < 0.02, 'Same objective end on both tracks');
      }
      expect(await proof.locator('.flip-track[aria-hidden=true]').count() === 2, 'Decorative tracks are not spoken twice');
      expect(await proof.evaluate(e => e.scrollWidth <= e.clientWidth + 1), 'Comparison has no horizontal clipping');
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), 'No page overflow');
      await panel.getByRole('button', { name: i < 3 ? 'Next situation' : 'Replay practice' }).click();
      expect(await panel.getByRole('heading', { name: 'Would you change your call?' })
        .evaluate(e => e === document.activeElement), 'Next question receives focus');
    }
    expect(await proof.count() === 0, 'Replay clears both comparisons');
    expect(await storage() === before, 'Practice makes no storage writes');
    results.push(`${width}×${height}: four exact original/changed proofs`);
  }
  expect(!pageErrors.length, pageErrors.join('; '));
  return results;
}
