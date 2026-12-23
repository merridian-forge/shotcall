#!/usr/bin/env python3
"""Actual Chrome and wall-clock pause acceptance. Use a fresh loopback origin."""
from pathlib import Path
from functools import partial
from http.server import SimpleHTTPRequestHandler,ThreadingHTTPServer
from threading import Thread
from time import monotonic
from playwright.sync_api import sync_playwright,expect
import argparse,json,hashlib
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser()
p.add_argument('--build',type=Path,default=root/'build/dist/js/productionExecutable')
p.add_argument('--chrome',required=True)
p.add_argument('--proof',type=Path,required=True)
a=p.parse_args();a.proof.mkdir(parents=True,exist_ok=True)
answers={row['prompt']:row['calls'][row['best']] for f in (root/'content/scenarios').glob('*.json') for row in json.loads(f.read_text())['scenarios']}
class Quiet(SimpleHTTPRequestHandler):
 def log_message(self,*_):pass
report={}
with ThreadingHTTPServer(('127.0.0.1',0),partial(Quiet,directory=str(a.build.resolve()))) as serve:
 url=f'http://127.0.0.1:{serve.server_port}/';th=Thread(target=serve.serve_forever,daemon=True);th.start()
 try:
  with sync_playwright() as pw:
   br=pw.chromium.launch(executable_path=a.chrome,headless=True,chromium_sandbox=True,args=['--disable-background-networking'])
   ctx=br.new_context(viewport={'width':1440,'height':900},reduced_motion='reduce',service_workers='block')
   errors=[];blocked=[]
   def route(r):
    if r.request.url.startswith(url):r.continue_()
    else:blocked.append(r.request.url);r.abort_()
   ctx.route('**/*',route)
   def page(suffix):
    q=ctx.new_page();q.on('pageerror',lambda e:errors.append(str(e)));q.goto(url+suffix);return q
   spec=page('?spectator=1');game=page('?booth=1')
   live=spec.locator('.live-score-display');status=spec.locator('.live-arena-state');p1=spec.locator('.live-player-1');p2=spec.locator('.live-player-2')
   def pause():return game.get_by_role('button',name='Pause booth run',exact=True)
   def resume():return game.get_by_role('button',name='Resume booth run',exact=True)
   def snapshot():
    return {'hud':game.locator('.hud-time').inner_text(),'clock_fill':game.locator('.hud-clock .fill').get_attribute('style'),
            'decision_fills':[x.get_attribute('style') for x in game.locator('.bar.decision .fill').all()],
            'prompt':game.locator('.prompt').text_content(),'why':game.locator('.why').text_content(),
            'scores':game.locator('.hud-score').all_text_contents(),'status':status.inner_text(),
            'live_scores':[p1.inner_text(),p2.inner_text()], 'spectator_time':spec.locator('.live-clock-value').inner_text()}
   def pause_and_wait(seconds,expected_summary,shot):
    pause().click();st=monotonic();expect(resume()).to_be_visible(timeout=2500)
    expect(status).to_contain_text('PAUSED',timeout=3000);expect(status).to_contain_text(expected_summary)
    expect(game.locator('.operator-pause-curtain')).to_be_visible()
    expect(game.locator('.call:enabled')).to_have_count(0)
    b=snapshot();game.keyboard.press('8');game.locator('.player-2 .call').first.dispatch_event('click')
    game.wait_for_timeout(int(seconds*1000));assert snapshot()==b,(b,snapshot())
    assert spec.locator('.duel-card').count()==0
    game.screenshot(path=str(a.proof/f'{shot}-game.png'),full_page=True);spec.screenshot(path=str(a.proof/f'{shot}-spectator.png'),full_page=True)
    resume().click();en=monotonic();expect(pause()).to_be_visible()
    expect(status).not_to_contain_text('PAUSED',timeout=3000)
    return en-st,b
   game.get_by_role('button',name='Duel, two players').click()
   # This intentionally fails on the previous validated candidate, before further tests.
   expect(pause()).to_be_visible(timeout=1200)
   countdown_pause,cd=pause_and_wait(3.3,'Starting','countdown')
   expect(game.locator('.player-1 .call:enabled')).to_have_count(3,timeout=5000)
   active=monotonic();prompt=game.locator('.prompt').inner_text().strip();best=answers[prompt]
   game.locator('.player-1 .call:enabled').filter(has_text=best).click()
   expect(status).to_contain_text('1/2 ready');expect(p1).to_have_text('0');expect(p2).to_have_text('0')
   decision_pause,locked=pause_and_wait(16.2,'1/2 ready','locked-decision')
   expect(game.locator('.player-1 .call:enabled')).to_have_count(0)
   expect(game.locator('.player-2 .call:enabled')).to_have_count(3)
   assert game.locator('.prompt').inner_text().strip()==prompt
   assert game.locator('.hud-score').all_text_contents()==locked['scores']
   game.locator('.player-2 .call:enabled').filter(has_not_text=best).first.click()
   first=game.locator('.hud-score').all_text_contents();expect(p1).to_have_text(first[0]);expect(p2).to_have_text(first[1]);assert first[0]!='0' and first[1]=='0'
   reveal_pause,revealed=pause_and_wait(4.0,'Round complete','reveal')
   n=1
   while not game.locator('main.result').count() and monotonic()-active<112:
    opts=game.locator('.player-1 .call:enabled')
    if opts.count()==3:
     prompt=game.locator('.prompt').inner_text().strip();best=answers[prompt]
     opts.filter(has_text=best).dispatch_event('click');game.locator('.player-2 .call:enabled').filter(has_not_text=best).first.dispatch_event('click');n+=1
    game.wait_for_timeout(125)
   expect(game.locator('main.result')).to_be_visible(timeout=6000)
   final=game.locator('.duel-score').all_text_contents()
   expect(spec.locator('.duel-card')).to_have_count(1);expect(spec.locator('.p1-score')).to_have_text(final[0]);expect(spec.locator('.p2-score')).to_have_text(final[1]);expect(live).to_be_hidden()
   wall=monotonic()-active;active_seconds=wall-decision_pause-reveal_pause
   assert 74<=active_seconds<=83,(wall,active_seconds)
   game.screenshot(path=str(a.proof/'final-game.png'),full_page=True);spec.screenshot(path=str(a.proof/'final-spectator.png'),full_page=True)
   game.get_by_role('button',name='Front page').click()
   game.get_by_role('button',name='Play solo').click();expect(pause()).to_be_visible();pause().click()
   expect(status).to_contain_text('PAUSED');expect(game.locator('.operator-pause-curtain')).to_be_visible()
   game.keyboard.press('Escape');expect(live).to_be_hidden(timeout=4000);expect(spec.locator('.duel-card')).to_have_count(1)
   expect(game.get_by_role('button',name='Play solo')).to_be_visible()
   # Ordinary mode retains no operator controls and does not broadcast.
   game.goto(url);game.get_by_role('button',name='Play solo').click()
   expect(pause()).to_have_count(0);expect(game.locator('.player-1 .call:enabled')).to_have_count(3,timeout=5000);expect(live).to_be_hidden()
   game.keyboard.press('Escape')
   # Responsive mobile and landscape actual booth; measure geometry while paused.
   for w,h in [(390,844),(568,320)]:
    game.set_viewport_size({'width':w,'height':h});game.goto(url+'?booth=1');game.get_by_role('button',name='Duel, two players').click()
    expect(pause()).to_be_visible();pause().click();expect(resume()).to_be_visible()
    assert resume().evaluate('e=>e.getBoundingClientRect().width>=44 && e.getBoundingClientRect().height>=44')
    assert game.evaluate('document.documentElement.scrollWidth <= window.innerWidth')
    game.screenshot(path=str(a.proof/f'paused-{w}x{h}.png'),full_page=True)
    game.keyboard.press('Escape');expect(live).to_be_hidden()
   assert not errors,errors;assert not blocked,blocked
   report={'build_sha256':hashlib.sha256((a.build/'shotcall.js').read_bytes()).hexdigest(),'browser':br.version,'countdown_pause_seconds':countdown_pause,'decision_pause_seconds':decision_pause,'reveal_pause_seconds':reveal_pause,'locked_snapshot':locked,'revealed_snapshot':revealed,'first_score':first,'final_scores':final,'wall_seconds':wall,'active_seconds':active_seconds,'scripted_rounds':n,'abandon_pause_no_record':True,'normal_mode_unchanged':True,'mobile_landscape_no_overflow':True,'page_errors':errors,'off_origin_requests':blocked,'scope':'scripted real wall-clock Chrome, not physical booth'}
   br.close()
 finally:serve.shutdown();th.join()
(a.proof/'operator-pause-report.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
