#!/usr/bin/env python3
"""Exercise the real booth clock, score save, Clock Flip and idle return in local Chromium."""

import argparse
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
from threading import Thread
from time import monotonic

from playwright.sync_api import expect, sync_playwright


class QuietServer(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


def run(url, answers, chrome):
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=chrome)
        page = browser.new_page(viewport={"width": 1280, "height": 720}, reduced_motion="no-preference")
        issues = []
        page.on("pageerror", lambda error: issues.append(str(error)))
        page.on("request", lambda request: issues.append(request.url) if not request.url.startswith(url) else None)
        page.goto(url + "?booth=1")
        page.get_by_role("button", name="Play solo").click()
        options = page.locator(".player-1 .call:enabled")
        expect(options).to_have_count(3, timeout=5000)
        start = monotonic()
        count = 0
        last = ""
        sign = page.get_by_role("heading", name="Sign the board")
        while not sign.is_visible() and monotonic() - start < 80:
            if options.count() == 3:
                prompt = page.locator(".prompt").inner_text().strip()
                if prompt in answers and prompt != last:
                    options.filter(has_text=answers[prompt]).click(timeout=1500)
                    last = prompt
                    count += 1
            page.wait_for_timeout(70)
        expect(sign).to_be_visible(timeout=5000)
        elapsed = monotonic() - start
        assert 74 < elapsed < 79 and count >= 18, (elapsed, count)

        for char in "JRY":
            page.get_by_role("button", name=char, exact=True).click()
        page.get_by_role("button", name="Save score").click()
        expect(page.get_by_text("JRY", exact=True)).to_be_visible()
        saved_state = page.evaluate("JSON.stringify(localStorage)")

        panel = page.locator(".clock-flip")
        panel.locator("summary").click()
        expect(panel).to_contain_text("From your run")
        panel.get_by_role("button").last.click()
        expect(panel).to_contain_text("s needed")
        stripe = panel.locator(".flip-action")
        animation = "el => getComputedStyle(el).animationName"
        assert stripe.evaluate(animation) == "flip-reveal"
        page.emulate_media(reduced_motion="reduce")
        assert stripe.evaluate(animation) == "none"
        assert page.evaluate("JSON.stringify(localStorage)") == saved_state
        print(f"PASS real-time booth: {elapsed:.3f}s from visible options; {count} scripted correct calls; score saved before Clock Flip; used played round; reduced motion verified", flush=True)

        idle_start = monotonic()
        expect(page.get_by_role("button", name="Play solo")).to_be_visible(timeout=44000)
        idle_elapsed = monotonic() - idle_start
        assert 37.5 < idle_elapsed < 42.5, idle_elapsed
        assert not issues, issues
        print(f"PASS unattended return with Clock Flip open: {idle_elapsed:.3f}s; no off-loopback requests or JS errors; Chromium {browser.version}", flush=True)
        browser.close()


def main():
    root = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--chrome", help="Path to a compatible Chrome executable (optional)")
    parser.add_argument("--build", type=Path, default=root / "build/dist/js/productionExecutable")
    args = parser.parse_args()
    build = args.build.resolve()
    if not (build / "index.html").is_file():
        parser.error(f"No production index.html in {build}; run ./gradlew jsBrowserDistribution first")
    answers = {
        row["prompt"]: row["calls"][row["best"]]
        for path in (root / "content/scenarios").glob("*.json")
        for row in json.loads(path.read_text(encoding="utf-8"))["scenarios"]
    }

    with ThreadingHTTPServer(("127.0.0.1", 0), partial(QuietServer, directory=build)) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            run(f"http://127.0.0.1:{server.server_port}/", answers, args.chrome)
        finally:
            server.shutdown()
            thread.join()


if __name__ == "__main__":
    main()
