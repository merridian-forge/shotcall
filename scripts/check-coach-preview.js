// Run in a disposable Playwright CLI browser session serving the production build.
async (page) => {
  const expect = (condition, message) => { if (!condition) throw new Error(message); };
  await page.setViewportSize({ width: 320, height: 568 });
  await page.clock.install();
  await page.reload();
  const opener = page.getByRole('button', { name: 'Try one free call' });
  const button = await opener.boundingBox();
  expect(button && button.y + button.height <= 568 && button.height >= 44, 'practice is reachable above the fold');
  const storage = () => page.evaluate(() => JSON.stringify(localStorage));
  const before = await storage();
  await opener.focus();
  await page.keyboard.press('Enter');
  const coach = page.locator('main.coach');
  const panel = coach.locator('.clock-flip');
  expect(await coach.getByRole('heading', { name: 'Clock Flip' }).evaluate(el => el === document.activeElement), 'heading focus');
  const options = panel.getByRole('button');
  expect(await options.count() === 2, 'two native choices');
  expect((await panel.innerText()).includes('8 s left · walk 3 s + disarm 7 s'), 'reasoning evidence visible before choosing');
  expect(!(await panel.innerText()).includes('s needed'), 'answer not revealed yet');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Space');
  expect((await panel.innerText()).includes('Reconsider the clock'), 'wrong answer is explained');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  expect((await panel.innerText()).includes('3 s travel + 7 s to disarm = 10 s needed'), 'correct budget rendered');
  const result = await panel.locator('.flip-budget').boundingBox();
  expect(result && result.y + result.height <= 568, 'reasoning proof fits on the phone');
  expect(await storage() === before, 'practice does not write storage');
  await page.keyboard.press('Escape');
  expect(await opener.evaluate(el => el === document.activeElement), 'opener focus restored');
  await opener.click();
  await page.clock.fastForward(41000);
  expect(await opener.isVisible(), 'coach cannot hold an unattended booth');
  console.log('Cold-start practice: title, native keyboard, proof, no writes, focus return and booth idle all passed.');
}
