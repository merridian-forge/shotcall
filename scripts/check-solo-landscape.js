// Run with playwright-cli run-code --filename scripts/check-solo-landscape.js on a local Shotcall build.
// Time is accelerated only to sample many decisions/reveals; geometry is read from the browser.
async (page) => {
  const expect = (condition, message) => { if (!condition) throw new Error(message); };
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  const sizes = [[568, 320], [667, 375], [740, 360], [844, 390], [920, 500]];
  const inside = (b, w, h) => b && b.x >= -1 && b.y >= -1 && b.x + b.width <= w + 1 && b.y + b.height <= h + 1;
  await page.clock.install();
  for (const [width, height] of sizes) {
    await page.setViewportSize({width, height});
    await page.reload();
    await page.getByRole('button', {name: /Play solo/}).click();
    await page.clock.fastForward(3100);
    const prompts = new Set();
    for (let round = 0; round < 20; round++) {
      const calls = page.locator('main.play button.call:not(:disabled)');
      expect(await calls.count() === 3, `${width}x${height}, round ${round}: all three choices available`);
      const boxes = await Promise.all((await calls.all()).map(call => call.boundingBox()));
      expect(boxes.every(b => inside(b, width, height) && b.height >= 44), `${width}x${height}, round ${round}: all choices visible and at least 44px`);
      const map = await page.locator('.map-frame').boundingBox();
      const prompt = await page.locator('.prompt').boundingBox();
      expect(inside(map, width, height) && map.height >= 100 && inside(prompt, width, height), `${width}x${height}, round ${round}: map and prompt visible`);
      prompts.add(await page.locator('.prompt').innerText());
      await page.keyboard.press('1');
      await page.clock.fastForward(50);
      expect(await page.locator('main.play.is-reveal').count() === 1, 'choice produces reveal');
      const why = await page.locator('.why').boundingBox();
      const revealMap = await page.locator('.map-frame').boundingBox();
      expect(inside(why, width, height) && inside(revealMap, width, height) && revealMap.height >= 80, `${width}x${height}, round ${round}: feedback and map visible`);
      await page.clock.fastForward(3300);
    }
    console.log(`${width}x${height}: 20 decisions/reveals, ${prompts.size} distinct prompts, PASS`);
  }
  expect(!errors.length, errors.join('; '));
}
