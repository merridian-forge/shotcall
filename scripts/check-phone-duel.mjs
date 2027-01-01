// Plays a whole duel between two isolated browser profiles joined by WebRTC, as two phones would be.
// Serve build/dist/js/productionExecutable on BASE first, then:
//   PLAYWRIGHT_DIR=<dir with node_modules/playwright> JSQR_DIR=<dir with node_modules/jsqr> CHROME=/usr/bin/google-chrome node scripts/check-phone-duel.mjs
// Each QR code is decoded with jsQR and must carry exactly the link the page offers.
import { createRequire } from 'module';
const require = createRequire((process.env.PLAYWRIGHT_DIR || process.cwd()) + '/node_modules/');
const { chromium } = require('playwright');
const jsQR = createRequire((process.env.JSQR_DIR || process.cwd()) + '/node_modules/')('jsqr');
const base = process.env.BASE || 'http://127.0.0.1:8765/';
const browser = await chromium.launch({ executablePath: process.env.CHROME, args: ['--no-sandbox'] });
const phoneA = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true });
const phoneB = await browser.newContext({ viewport: { width: 390, height: 844 }, hasTouch: true });
const errors = [];
const watch = (p, n) => { p.on('pageerror', e => errors.push(n + ': ' + e.message)); p.on('console', m => { if (m.type() === 'error') errors.push(n + ': ' + m.text()); }); };
async function qr(page) {
  const c = page.locator('canvas.pair-qr');
  await c.waitFor({ timeout: 15000 });
  const { w, h, data, link } = await c.evaluate(el => { const g = el.getContext('2d'); const d = g.getImageData(0, 0, el.width, el.height); return { w: el.width, h: el.height, data: Array.from(d.data), link: el.dataset.link, modules: el.dataset.modules }; });
  const decoded = jsQR(Uint8ClampedArray.from(data), w, h);
  if (!decoded || decoded.data !== link) throw new Error('QR does not decode to its link');
  return link;
}
const host = await phoneA.newPage(); watch(host, 'host');
await host.goto(base);
await host.getByRole('button', { name: /Duel on two phones/ }).click();
const join = await qr(host);
console.log('join link', join.length, 'chars');
await host.screenshot({ path: 'build/phone-duel-pair-host.png' });
const guest = await phoneB.newPage(); watch(guest, 'guest');
// The camera may open the code in a tab that already shows the game: only the hash changes.
await guest.goto(base);
await guest.goto(join);
const answer = await qr(guest);
console.log('answer link', answer.length, 'chars');
await guest.screenshot({ path: 'build/phone-duel-pair-guest.png' });
// The first phone's camera opens the answer in a new tab of the same browser.
const relay = await phoneA.newPage(); watch(relay, 'relay');
await relay.goto(answer);
console.log('relay says:', await relay.locator('.pair-title').textContent());
await relay.close();
await host.bringToFront();
await host.locator('main.play.phone-duel').waitFor({ timeout: 15000 });
await guest.locator('main.play.phone-duel').waitFor({ timeout: 15000 });
console.log('both phones in the duel');
const picks = [];
let rounds = 0;
const deadline = Date.now() + 120000;
while (Date.now() < deadline) {
  if (await host.locator('main.play').count() === 0 || await guest.locator('main.play').count() === 0) break;
  const hp = await host.locator('.prompt').textContent().catch(() => '');
  const gp = await guest.locator('.prompt').textContent().catch(() => '');
  const enabled = await guest.locator('.calls button.call:not([disabled])').count();
  if (hp && hp === gp && enabled === 3 && !picks.includes(hp)) {
    picks.push(hp); rounds++;
    await guest.locator('.calls button.call').nth(rounds % 3).tap();
    await host.waitForTimeout(150);
    await host.keyboard.press(String(1 + (rounds + 1) % 3));
    if (rounds === 3) { await host.waitForTimeout(500); await host.screenshot({ path: 'build/phone-duel-duel-host.png' }); await guest.screenshot({ path: 'build/phone-duel-duel-guest.png' }); }
  }
  const hs = await host.locator('.hud-score').allTextContents().catch(() => []);
  const gs = await guest.locator('.hud-score').allTextContents().catch(() => []);
  if (hs.length) globalThis.last = { hs, gs };
  await host.waitForTimeout(100);
}
console.log('rounds answered by both', rounds, 'last HUD', JSON.stringify(globalThis.last));
await host.waitForTimeout(2500);
console.log('host screen:', (await host.locator('main').first().getAttribute('class')), '| guest screen:', (await guest.locator('main').first().getAttribute('class')));
const hostText = await host.locator('main').first().innerText(); const guestText = await guest.locator('main').first().innerText();
console.log('HOST RESULT:', hostText.replace(/\s+/g, ' ').slice(0, 300));
console.log('GUEST RESULT:', guestText.replace(/\s+/g, ' ').slice(0, 300));
// Rematch from the guest phone: both phones must start a new run on the same connection.
await guest.getByRole('button', { name: /Rematch/ }).click();
await host.locator('main.play.phone-duel').waitFor({ timeout: 8000 });
await guest.locator('main.play.phone-duel').waitFor({ timeout: 8000 });
await host.waitForTimeout(5000);
const p1 = await host.locator('.prompt').textContent(), p2 = await guest.locator('.prompt').textContent();
console.log('rematch same situation on both:', p1 === p2 && !!p1, p1);
await host.screenshot({ path: 'build/phone-duel-rematch-host.png' });
// The host quits: the guest must be told, not left waiting.
await host.keyboard.press('Escape');
await guest.locator('.overlay-figure', { hasText: 'Rival left' }).waitFor({ timeout: 8000 });
console.log('guest saw: Rival left');
console.log('errors', JSON.stringify(errors));
await browser.close();
