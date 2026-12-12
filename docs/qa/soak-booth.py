#!/usr/bin/env python3
"""Normal-speed, loopback-only browser checks for the measured booth payload."""

import argparse
from collections import Counter
from hashlib import sha256
from pathlib import Path
from subprocess import PIPE, Popen
from tempfile import TemporaryDirectory
from time import monotonic
from zipfile import BadZipFile, ZipFile
from playwright.sync_api import expect, sync_playwright
import json

repo = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("kit", type=Path, help="measured ZIP or repack with the same files and bytes")
parser.add_argument("--chrome", help="path to Chrome executable; otherwise use Playwright Chromium")
parser.add_argument("--report", type=Path, help="new local JSON result (required unless --verify-only)")
parser.add_argument("--smoke", action="store_true", help="run one abandoned turn rather than the full soak")
parser.add_argument("--verify-only", action="store_true", help="check the archive without launching Chrome")
args = parser.parse_args()
if not args.kit.is_file():
    parser.error("Specify the packaged booth ZIP")
if not args.verify_only and (args.report is None or args.report.exists()):
    parser.error("Specify a new --report file")

kit = args.kit
url = "http://127.0.0.1:8765/"
manifest = json.loads(Path(__file__).with_name("booth-kit-manifest.json").read_text())
expected = manifest["members"]
measured_sha = manifest["measured_kit_sha256"]
actual_sha = sha256(kit.read_bytes()).hexdigest()
js = expected["game/shotcall.js"]["sha256"]
kind = "original_archive" if actual_sha == measured_sha else "verified_repack"
verified = {}
try:
    with ZipFile(kit) as archive:
        members = archive.infolist()
        names = [entry.filename for entry in members]
        if len(names) != len(expected) or set(names) != set(expected):
            parser.error("Archive members don't match the manifest (extra, missing or duplicate path)")
        for entry in members:
            name = entry.filename
            ref = expected[name]
            if entry.is_dir() or entry.file_size != ref["bytes"]:
                parser.error(f"Archive member size/type mismatch: {name}")
            data = archive.read(entry)
            if sha256(data).hexdigest() != ref["sha256"]:
                parser.error(f"Archive member SHA-256 mismatch: {name}")
            verified[name] = data
except (BadZipFile, OSError, RuntimeError) as error:
    parser.error(f"Cannot verify ZIP: {error}")

kit_identity = {
    "kit_sha256": actual_sha,
    "measured_kit_sha256": measured_sha,
    "archive_kind": kind,
    "verified_members": len(verified),
}
if args.verify_only:
    print(json.dumps(kit_identity, indent=2))
    raise SystemExit(0)

# The answer oracle consults public scenario JSON by the prompt visible in the game.
# It never reads or writes localStorage, game internals, or the spectator result.
answers = {}
for path in sorted((repo / "content/scenarios").glob("*.json")):
    for row in json.loads(path.read_text())["scenarios"]:
        answer = row["calls"][row["best"]]
        assert answers.setdefault(row["prompt"], answer) == answer
assert answers, "No source scenarios found"

plan = (
    "solo", "duel", "abandon-solo", "solo", "skip",
    "abandon-duel", "duel", "solo", "abandon-solo", "solo",
    "duel", "abandon-duel", "solo", "abandon-solo", "solo",
    "skip", "abandon-duel", "duel", "abandon-solo", "solo",
)
if args.smoke:
    plan = ("abandon-solo",)

report={**kit_identity,'javascript_sha256':js,'plan':plan,'rounds':[],'network':'all non-loopback page requests blocked; Chrome proxy points to closed loopback port with only implicit localhost bypass; no change to physical Wi-Fi or OS network','clock':'uninstrumented real monotonic wall time; no virtual browser clock'}
emit=lambda key,**data: print(key,json.dumps(data,ensure_ascii=False),flush=True)

with TemporaryDirectory(prefix='shotcall-endurance-') as work:
 for name, data in verified.items():
  output = Path(work) / name
  output.parent.mkdir(parents=True, exist_ok=True)
  output.write_bytes(data)
 launcher=Popen(['python3',str(Path(work)/'launch.py')],stdout=PIPE,stderr=PIPE,text=True)
 try:
  assert url in launcher.stdout.readline()
  with sync_playwright() as pw:
   br=pw.chromium.launch(executable_path=args.chrome,args=['--disable-background-networking','--proxy-server=http://127.0.0.1:9'])
   ctx=br.new_context(service_workers='block',viewport={'width':1440,'height':900})
   blocked,errors,nav=[],[],[]
   def route(req):
    if req.request.url.startswith(url): req.continue_()
    else: blocked.append(req.request.url); req.abort()
   ctx.route('**/*',route)
   def new(route_name):
    page=ctx.new_page()
    page.on('pageerror',lambda err:errors.append(str(err)))
    page.on('framenavigated',lambda frame:nav.append(frame.url) if frame==page.main_frame else None)
    page.goto(url+route_name)
    return page
   spec=new('?spectator=1')
   p=new('?booth=1')
   cdp=ctx.new_cdp_session(p)
   cdp.send('Performance.enable')
   expect(p.get_by_text('Booth mode',exact=False)).to_be_visible()
   expect(spec.locator('main.spectator')).to_be_visible()
   start=monotonic()
   emit('BEGIN',browser=br.version,**kit_identity,js_sha256=js,plan=plan)
   expected_scores={}
   expected_duels=Counter()

   def scores(page):
    li=page.locator('main.spectator .board-body .board-list li')
    tags=li.locator('.tag').all_text_contents()
    points=li.locator('.points').all_text_contents()
    assert len(set(tags))==len(tags),(tags,points)
    return dict(zip(tags,points))
   def duels(page):
    card=page.locator('main.spectator .duels-body .duel-card')
    return Counter(zip(card.locator('.p1-score').all_text_contents(),card.locator('.p2-score').all_text_contents(),card.locator('.duel-winner').all_text_contents()))
   def check_view(page):
    assert scores(page)==expected_scores,(scores(page),expected_scores)
    assert duels(page)==expected_duels,(duels(page),expected_duels)
    assert not errors and not blocked,(errors,blocked)
   def browser_metrics():
    d={x['name']:x['value'] for x in cdp.send('Performance.getMetrics')['metrics']}
    return {k:d.get(k) for k in ('JSHeapUsedSize','Nodes','Documents','JSEventListeners')}

   for i,kind in enumerate(plan,1):
    duel=kind.endswith('duel')
    t0=monotonic(); row={'round':i,'mode':kind}
    p.get_by_role('button',name='Duel, two players' if duel else 'Play solo').click()
    expect(p.locator('.call').first).to_be_enabled(timeout=8000)
    active=monotonic(); row['countdown_s']=round(active-t0,3)
    if kind.startswith('abandon'):
     expect(p.get_by_role('heading',name='Shotcall')).to_be_visible(timeout=14000)
     row['idle_s']=round(monotonic()-active,3)
     assert 10.9<=row['idle_s']<=13.8,row
    else:
     n=0
     for_loop=monotonic()
     while monotonic()-for_loop < 82 and not p.locator('main.result').count():
      first=p.locator('.player-1 .call:enabled')
      if first.count()==3:
       prompt=p.locator('.prompt').inner_text().strip()
       best=answers[prompt]
       first.filter(has_text=best).dispatch_event('click',timeout=2000)
       if duel:
        p.locator('.player-2 .call:enabled').filter(has_not_text=best).first.dispatch_event('click',timeout=2000)
       n+=1
       if n==1: row['first_accepted_s']=round(monotonic()-active,3)
       p.wait_for_timeout(225)
      else:
       p.wait_for_timeout(140)
      if p.get_by_role('heading',name='Shotcall').is_visible(): raise AssertionError(('unexpected idle',i,kind,n))
     expect(p.locator('main.result')).to_be_visible(timeout=2000)
     row['played_s']=round(monotonic()-active,3)
     row['automated_decisions']=n
     assert 74<=row['played_s']<=78 and n>=8,row
     if duel:
      left,right=p.locator('.duel-score').all_text_contents()
      lv,rv=(int(''.join(filter(str.isdecimal,s))) for s in (left,right))
      win='Player 1 wins' if lv>rv else 'Player 2 wins' if rv>lv else 'Draw'
      row['duel']=[left,right,win]
      expected_duels[(left,right,win)]+=1
      expect(spec.locator('.duel-card')).to_have_count(sum(expected_duels.values()))
     elif kind=='skip':
      p.get_by_role('button',name='Skip').click()
     else:
      tag=f'S{i:02d}'
      pts=p.locator('.result-score').inner_text()
      row['tag'],row['score']=tag,pts
      for ch in tag:p.get_by_role('button',name=ch,exact=True).click()
      p.get_by_role('button',name='Save score').click()
      expect(spec.get_by_text(tag,exact=True)).to_have_count(1)
      expected_scores[tag]=pts
     p.get_by_role('button',name='Front page').click()
     expect(p.get_by_role('heading',name='Shotcall')).to_be_visible()
    check_view(spec)
    assert len(nav)==2,nav
    row['turn_and_handoff_s']=round(monotonic()-t0,3)
    row['spectator_scores']=len(expected_scores)
    row['spectator_duels']=sum(expected_duels.values())
    row['elapsed_s']=round(monotonic()-start,3)
    row['renderer_metrics']=browser_metrics()
    report['rounds'].append(row)
    args.report.write_text(json.dumps(report,indent=2))
    emit('PASS',**row)
   assert len(nav)==2,nav
   check_view(new('?spectator=1'))
   report.update({'browser':br.version,'duration_s':round(monotonic()-start,3),'passes':len(report['rounds']),'player_or_live_spectator_reloads':0,'durable_solos':expected_scores,'durable_duels_count':sum(expected_duels.values()),'blocked_requests':blocked,'page_errors':errors,'fresh_spectator_exact_match':True})
   args.report.write_text(json.dumps(report,indent=2))
   emit('END',passes=report['passes'],duration_s=report['duration_s'],score_total=len(expected_scores),duel_total=sum(expected_duels.values()),reloads=0,page_errors=len(errors),network_requests_attempted=len(blocked))
   br.close()
 finally:
  launcher.terminate(); launcher.communicate(timeout=5)
