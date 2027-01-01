// Plays a whole duel between two isolated browser profiles joined by WebRTC, as two phones would be.
// Serve build/dist/js/productionExecutable on BASE first, then:
//   PLAYWRIGHT_DIR=<dir with node_modules/playwright> JSQR_DIR=<dir with node_modules/jsqr> CHROME=/usr/bin/google-chrome node scripts/check-phone-duel.mjs
// ENGINE_A / ENGINE_B pick each phone's browser engine (chromium, webkit or firefox; default chromium),
// DEVICE_A / DEVICE_B a Playwright device profile (default: a 390x844 touch screen).
// WebKit is the engine of Safari on iPhone, so ENGINE_B=webkit stands for an iPhone guest.
// Each QR code is decoded with jsQR and must carry exactly the link the page offers.
import { createRequire } from 'module';
const require = createRequire((process.env.PLAYWRIGHT_DIR || process.cwd()) + '/node_modules/');
const playwright = require('playwright');
const jsQR = createRequire((process.env.JSQR_DIR || process.cwd()) + '/node_modules/')('jsqr');
const base = process.env.BASE || 'http://127.0.0.1:8765/';
const engines = {};
async function engine(name) {
  if (!engines[name]) engines[name] = await playwright[name].launch(name === 'chromium' ? { executablePath: process.env.CHROME, args: ['--no-sandbox'] } : {});
  return engines[name];
}
function profile(device, engineName) {
  if (!device) return { viewport: { width: 390, height: 844 }, hasTouch: true };
  const { defaultBrowserType, ...p } = playwright.devices[device];
  if (engineName === 'firefox') delete p.isMobile;
  return p;
}
const fail = m => { console.error('FAIL:', m); process.exitCode = 1; };
const engineA = process.env.ENGINE_A || 'chromium', engineB = process.env.ENGINE_B || 'chromium';
const phoneA = await (await engine(engineA)).newContext(profile(process.env.DEVICE_A, engineA));
const phoneB = await (await engine(engineB)).newContext(profile(process.env.DEVICE_B, engineB));
console.log('phone A', engineA, process.env.DEVICE_A || '390x844', '| phone B', engineB, process.env.DEVICE_B || '390x844');
const errors = [];
const watch = (p, n) => {
  p.on('pageerror', e => errors.push(n + ': ' + e.message));
  p.on('console', m => {
    // Playwright's own screenshots add <style>body {}</style> to the page, which WebKit's CSP refuses
    // (the game has no inline style). That one message comes from the check, not from the game.
    if (m.type() === 'error' && !/^Refused to apply a stylesheet because its hash, its nonce, or 'unsafe-inline'/.test(m.text())) errors.push(n + ': ' + m.text());
    else if (/^(csp|rtc) /.test(m.text())) console.log(n + ' ' + m.text());
  });
};
// With DEBUG_RTC=1 each page reports CSP violations and its WebRTC candidates and states.
const debugRtc = () => {
  new MutationObserver(list => list.forEach(r => r.addedNodes.forEach(n => { if (n.nodeName === 'STYLE') console.log('csp style element added', (n.textContent || '').slice(0, 120)); }))).observe(document, { childList: true, subtree: true });
  document.addEventListener('securitypolicyviolation', e => console.log('csp', e.violatedDirective, e.blockedURI, e.sourceFile, e.lineNumber, (e.sample || '').slice(0, 80)));
  const Base = window.RTCPeerConnection;
  if (!Base) return;
  window.RTCPeerConnection = function (...args) {
    const pc = new Base(...args);
    pc.addEventListener('icecandidate', e => e.candidate && console.log('rtc candidate', e.candidate.candidate));
    pc.addEventListener('iceconnectionstatechange', () => console.log('rtc ice', pc.iceConnectionState));
    pc.addEventListener('connectionstatechange', () => console.log('rtc connection', pc.connectionState));
    const remote = pc.setRemoteDescription.bind(pc);
    pc.setRemoteDescription = d => { console.log('rtc remote', JSON.stringify(d && d.sdp).slice(0, 600)); return remote(d).catch(err => { console.log('rtc remote failed', err.message); throw err; }); };
    return pc;
  };
  window.RTCPeerConnection.prototype = Base.prototype;
};
if (process.env.DEBUG_RTC) { await phoneA.addInitScript(debugRtc); await phoneB.addInitScript(debugRtc); }
async function qr(page) {
  const c = page.locator('canvas.pair-qr');
  await c.waitFor({ timeout: 15000 });
  const { w, h, data, link } = await c.evaluate(el => { const g = el.getContext('2d'); const d = g.getImageData(0, 0, el.width, el.height); return { w: el.width, h: el.height, data: Array.from(d.data), link: el.dataset.link, modules: el.dataset.modules }; });
  const decoded = jsQR(Uint8ClampedArray.from(data), w, h);
  if (!decoded || decoded.data !== link) throw new Error('QR does not decode to its link');
  return link;
}
// A pairing whose ICE checks fail shows "could not be reached" on both phones; the players scan again.
// The check does the same, up to three times, and reports each failed attempt.
let host, guest;
for (let attempt = 1; ; attempt++) {
  host = await phoneA.newPage(); watch(host, 'host');
  await host.goto(base);
  await host.getByRole('button', { name: /Duel on two phones/ }).click();
  const join = await qr(host);
  console.log('join link', join.length, 'chars');
  await host.screenshot({ path: 'build/phone-duel-pair-host.png' });
  guest = await phoneB.newPage(); watch(guest, 'guest');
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
  try {
    await host.locator('main.play.phone-duel').waitFor({ timeout: 15000 });
    await guest.locator('main.play.phone-duel').waitFor({ timeout: 15000 });
    console.log('paired on attempt', attempt);
    break;
  } catch (e) {
    const said = (await host.locator('main').first().innerText().catch(() => '')).replace(/\s+/g, ' ');
    console.log('pairing attempt', attempt, 'did not connect; host says:', said.slice(0, 160));
    if (attempt === 3) throw e;
    await host.close(); await guest.close();
  }
}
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
    // The round may close between the check and the tap: a late tap is simply lost, as on a phone.
    await guest.locator('.calls button.call').nth(rounds % 3).tap({ timeout: 2000 }).catch(() => {});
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
if (rounds < 10) fail('only ' + rounds + ' rounds answered by both phones');
if (!/duel complete/i.test(hostText) || !/duel complete/i.test(guestText)) fail('a phone did not reach the duel result');
// Both result screens list the first phone's score first.
const scores = t => (t.replace(/\s+/g, ' ').match(/\d[\d,]*(?= \d+ of \d+ right calls)/gi) || []).map(x => x.replace(/,/g, ''));
const hs = scores(hostText), gs = scores(guestText);
if (hs.length !== 2 || gs.length !== 2 || hs[0] !== gs[0] || hs[1] !== gs[1]) fail('scores differ between phones: ' + hs + ' / ' + gs);
// Rematch from the guest phone: both phones must start a new run on the same connection.
await guest.getByRole('button', { name: /Rematch/ }).click();
await host.locator('main.play.phone-duel').waitFor({ timeout: 8000 });
await guest.locator('main.play.phone-duel').waitFor({ timeout: 8000 });
await host.waitForTimeout(5000);
const p1 = await host.locator('.prompt').textContent(), p2 = await guest.locator('.prompt').textContent();
console.log('rematch same situation on both:', p1 === p2 && !!p1, p1);
if (!(p1 === p2 && p1)) fail('rematch did not start the same situation on both phones');
await host.screenshot({ path: 'build/phone-duel-rematch-host.png' });
// The host quits: the guest must be told, not left waiting.
await host.keyboard.press('Escape');
await guest.locator('.overlay-figure', { hasText: 'Rival left' }).waitFor({ timeout: 8000 });
console.log('guest saw: Rival left');
console.log('errors', JSON.stringify(errors));
for (const b of Object.values(engines)) await b.close();
if (errors.length) fail('page errors');
