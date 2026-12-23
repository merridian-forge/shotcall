#!/usr/bin/env python3
"""Real production entry, real wall clock, same-origin local board. No deployment."""
import argparse
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
from threading import Thread
from time import monotonic
from playwright.sync_api import expect, sync_playwright

class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--chrome", required=True)
parser.add_argument("--build", type=Path, default=root / "build/dist/js/productionExecutable")
parser.add_argument("--proof", type=Path, required=True)
args = parser.parse_args()
args.proof.mkdir(parents=True, exist_ok=True)
assert (args.build / "index.html").is_file()
answers = {r["prompt"]: r["calls"][r["best"]]
           for path in (root / "content/scenarios").glob("*.json")
           for r in json.loads(path.read_text())["scenarios"]}
report = {}
with ThreadingHTTPServer(("127.0.0.1", 0), partial(Quiet, directory=args.build.resolve())) as server:
    url = f"http://127.0.0.1:{server.server_port}/"
    thread = Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        with sync_playwright() as pw:
            browser = pw.chromium.launch(executable_path=args.chrome, headless=True, chromium_sandbox=True,
                                        args=["--disable-background-networking"])
            ctx = browser.new_context(viewport={"width": 1440, "height": 900}, reduced_motion="reduce",
                                      service_workers="block")
            errors, requests = [], []
            def route(r):
                if r.request.url.startswith(url):
                    r.continue_()
                else:
                    requests.append(r.request.url)
                    r.abort()
            ctx.route("**/*", route)
            def page(suffix):
                p = ctx.new_page()
                p.on("pageerror", lambda e: errors.append(str(e)))
                p.goto(url + suffix)
                return p
            spec = page("?spectator=1")
            game = page("?booth=1")
            live = spec.locator(".live-score-display")
            status = spec.locator(".live-arena-state")
            first = spec.locator(".live-player-1")
            second = spec.locator(".live-player-2")
            expect(live).to_be_hidden()
            expect(status).to_contain_text("Ready")
            game.get_by_role("button", name="Duel, two players").click()
            expect(live).to_be_visible(timeout=5000)
            expect(status).to_contain_text("Starting")
            expect(first).to_have_text("0")
            expect(second).to_have_text("0")
            buttons = game.locator(".player-1 .call:enabled")
            expect(buttons).to_have_count(3, timeout=5000)
            start = monotonic()
            prompt = game.locator(".prompt").inner_text().strip()
            best = answers[prompt]
            buttons.filter(has_text=best).click()
            expect(status).to_contain_text("1/2 ready")
            expect(first).to_have_text("0")
            expect(second).to_have_text("0")
            expect(spec.locator(".duel-card")).to_have_count(0)
            game.locator(".player-2 .call:enabled").filter(has_not_text=best).first.click()
            expected = game.locator(".hud-score").all_text_contents()
            assert expected[0] != "0" and expected[1] == "0", expected
            expect(first).to_have_text(expected[0])
            expect(second).to_have_text(expected[1])
            assert int(spec.locator("progress.live-clock-progress").get_attribute("value")) <= 75
            for width, height in ((1440,900),(390,844),(568,320)):
                spec.set_viewport_size({"width":width,"height":height})
                expect(live).to_be_visible()
                assert live.evaluate("el => el.getBoundingClientRect().right <= document.documentElement.clientWidth"), (width, height)
                assert first.evaluate("el => el.getBoundingClientRect().right <= document.documentElement.clientWidth")
                assert second.evaluate("el => el.getBoundingClientRect().right <= document.documentElement.clientWidth")
                spec.screenshot(path=str(args.proof / f"live-{width}x{height}.png"), full_page=True)
            spec.set_viewport_size({"width":1440,"height":900})
            report["first_resolved_live_score"] = expected
            report["pending_choice_kept_totals_unchanged"] = True
            report["three_viewports_no_horizontal_clipping"] = [1440,390,568]
            n = 1
            while not game.locator("main.result").count() and monotonic() - start < 83:
                options = game.locator(".player-1 .call:enabled")
                if options.count() == 3:
                    prompt = game.locator(".prompt").inner_text().strip()
                    best = answers[prompt]
                    options.filter(has_text=best).dispatch_event("click", timeout=2000)
                    game.locator(".player-2 .call:enabled").filter(has_not_text=best).first.dispatch_event("click", timeout=2000)
                    n += 1
                game.wait_for_timeout(150)
            expect(game.locator("main.result")).to_be_visible(timeout=4000)
            final = game.locator(".duel-score").all_text_contents()
            assert len(final) == 2, final
            expect(spec.locator(".duel-card")).to_have_count(1)
            expect(spec.locator(".p1-score")).to_have_text(final[0])
            expect(spec.locator(".p2-score")).to_have_text(final[1])
            expect(live).to_be_hidden(timeout=4000)
            report["completed_duel"] = {"scores": final, "automated_rounds":n,
                                        "seconds":round(monotonic()-start,3)}
            assert 74 <= report["completed_duel"]["seconds"] <= 83
            spec.screenshot(path=str(args.proof / "completed-duel.png"), full_page=True)
            # New same-origin game: abort after a visible countdown.
            game.close()
            game = page("?booth=1")
            game.get_by_role("button", name="Play solo").click()
            expect(live).to_be_visible(timeout=5000)
            expect(second).to_be_hidden()
            game.keyboard.press("Escape")
            expect(live).to_be_hidden(timeout=4000)
            expect(spec.locator(".duel-card")).to_have_count(1)
            # Ordinary play is deliberately silent on the live channel.
            game.close()
            game = page("")
            game.get_by_role("button", name="Play solo").click()
            expect(game.locator(".player-1 .call:enabled")).to_have_count(3, timeout=5000)
            expect(live).to_be_hidden()
            game.keyboard.press("Escape")
            assert not errors, errors
            assert not requests, requests
            report.update(browser=browser.version, abandoned_solo_cleared=True, ordinary_play_no_live=True,
                          page_errors=errors, off_origin_requests=requests,
                          scope="Scripted real-time browser rehearsal, not physical booth or novice trial")
            browser.close()
    finally:
        server.shutdown()
        thread.join()
(args.proof / "live-board-report.json").write_text(json.dumps(report,indent=2))
print(json.dumps(report,indent=2))
