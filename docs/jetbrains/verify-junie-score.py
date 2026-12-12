#!/usr/bin/env python3
"""Replay Shotcall's concurrency and score-recovery checks on a local production build."""
import argparse
import asyncio
from datetime import datetime, timezone
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
from urllib.parse import urlsplit
from zipfile import ZipFile

from playwright.async_api import async_playwright, expect


def load_answers(source):
    result = {}
    for file in sorted((source / "content/scenarios").glob("*.json")):
        for situation in json.loads(file.read_text())["scenarios"]:
            answer = situation["calls"][situation["best"]]
            assert result.setdefault(situation["prompt"], answer) == answer
    assert result, "The repository's scenario content is needed to choose a real correct answer"
    return result


async def run(base, stage, attempts, answers, chrome):
    async with async_playwright() as pw:
        browser = await pw.chromium.launch(executable_path=chrome)
        lost = 0

        async def new_context():
            ctx = await browser.new_context(service_workers="block")
            errors = []

            async def restrict(route):
                if urlsplit(route.request.url).netloc == urlsplit(base).netloc:
                    await route.continue_()
                else:
                    errors.append("Unexpected off-loopback request")
                    await route.abort()

            await ctx.route("**/*", restrict)

            async def open_page(route="?booth=1"):
                page = await ctx.new_page()
                page.on("pageerror", lambda error: errors.append(str(error)))
                await page.clock.install(time=datetime(2026, 12, 12, 12, tzinfo=timezone.utc))
                response = await page.goto(base + route)
                assert response and response.ok
                return page

            return ctx, open_page, errors

        async def press(button):
            # Drive the actual DOM handler without raising the other player tab.
            await expect(button).to_be_enabled()
            await button.dispatch_event("click")

        async def finish(page):
            await press(page.get_by_role("button", name="Play solo"))
            await page.clock.fast_forward(3_100)
            await expect(page.locator(".call").first).to_be_enabled()
            prompt = (await page.locator(".prompt").inner_text()).strip()
            await press(page.locator(".call").filter(has_text=answers[prompt]))
            await expect(page.locator(".call.is-picked.is-best")).to_have_count(1)
            await page.clock.fast_forward(76_000)
            await page.clock.run_for(1_000)
            await expect(page.get_by_role("heading", name="Sign the board")).to_be_visible()

        async def sign(page, tag):
            for letter in tag:
                await press(page.get_by_role("button", name=letter, exact=True))

        async def submit(page):
            await press(page.get_by_role("button", name="Save score"))

        def rows(page, tag):
            return page.locator(".board-list li").filter(has=page.get_by_text(tag, exact=True))

        def highlighted(page, tag):
            return page.locator(".board-list li.is-you").filter(has=page.get_by_text(tag, exact=True))

        async def expect_pair(observer):
            for tag in ("QA1", "QB2"):
                await expect(rows(observer, tag)).to_have_count(1, timeout=1_800)

        for _ in range(attempts):
            context, open_page, errors = await new_context()
            a, b = await open_page(), await open_page()
            live = await open_page("?spectator=1") if stage != "baseline" else None
            await asyncio.gather(finish(a), finish(b))
            await asyncio.gather(sign(a, "QA1"), sign(b, "QB2"))
            await asyncio.gather(submit(a), submit(b))
            for page, tag in ((a, "QA1"), (b, "QB2")):
                await expect(highlighted(page, tag)).to_have_count(1)
            if live is not None:
                await expect_pair(live)
            fresh = await open_page("?spectator=1" if live else "?booth=1")
            try:
                await expect_pair(fresh)
            except AssertionError:
                if stage != "baseline":
                    raise
                count = await rows(fresh, "QA1").count() + await rows(fresh, "QB2").count()
                assert count == 1, "Expected exactly one missing score for the legacy race"
                lost += 1
            assert not errors, errors
            await context.close()
        print(f"Concurrent same-origin solo saves: {attempts - lost}/{attempts} fresh observers saw both.")
        if stage == "baseline":
            print(f"Legacy lost-update observations: {lost}/{attempts} (a zero-failure repeat is inconclusive).")
            await browser.close()
            return

        context, open_page, errors = await new_context()
        viewer = await open_page("?spectator=1")
        player = await open_page()
        await finish(player)
        await sign(player, "CR8")
        # Fault injection is limited to this disposable page: retain a stale pending record
        # while allowing the real durable save through.
        await player.evaluate("""() => {
            const remove = Storage.prototype.removeItem;
            Storage.prototype.removeItem = function(key) {
                if (key.startsWith('shotcall.pending.')) throw Error('QA: cleanup interrupted');
                return remove.call(this, key);
            };
        }""")
        await submit(player)
        await expect(rows(viewer, "CR8")).to_have_count(1)
        await player.reload()
        if stage == "junie":
            await expect(player.get_by_role("heading", name="Sign the board")).to_be_visible()
            await sign(player, "NE9")
            await submit(player)
            after = await open_page("?spectator=1")
            await expect(rows(after, "CR8")).to_have_count(0)
            await expect(rows(after, "NE9")).to_have_count(1)
            print("RED—Interrupted cleanup: same run was offered again and replaced CR8 with NE9.")
        else:
            await expect(player.get_by_role("heading", name="Shotcall")).to_be_visible()
            after = await open_page("?spectator=1")
            await expect(rows(after, "CR8")).to_have_count(1)
            print("GREEN—Interrupted cleanup: no new signing form and original CR8 remains.")

        player = await open_page()
        await finish(player)
        await sign(player, "NF1")
        # Stage a single durable-entry error. The pending-score key remains writable.
        await player.evaluate("""() => {
            const write = Storage.prototype.setItem;
            Storage.prototype.setItem = function(key, payload) {
                if (key.startsWith('shotcall.entry.')) throw new DOMException('QA quota', 'QuotaExceededError');
                return write.call(this, key, payload);
            };
        }""")
        await submit(player)
        await expect(rows(viewer, "NF1")).to_have_count(0)
        if stage == "junie":
            await expect(highlighted(player, "NF1")).to_have_count(1)
            await player.reload()
            await expect(player.get_by_role("heading", name="Shotcall")).to_be_visible()
            print("RED—Write failure: player saw NF1 as saved; spectator did not; pending was lost.")
        else:
            await expect(player.get_by_role("status")).to_contain_text("Could not save this score")
            await expect(highlighted(player, "NF1")).to_have_count(0)
            await player.reload()
            await expect(player.get_by_role("heading", name="Sign the board")).to_be_visible()
            await sign(player, "NF1")
            await submit(player)
            await expect(rows(viewer, "NF1")).to_have_count(1)
            fresh = await open_page("?spectator=1")
            await expect(rows(fresh, "NF1")).to_have_count(1)
            print("GREEN—Write failure: clear notice, no ghost, recovered score saved once on retry.")
        assert not errors, errors
        print(f"No page errors or off-loopback requests in Chrome {browser.version}.")
        await context.close()
        await browser.close()


class Server(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("build", type=Path, help="trusted local production directory or exact booth ZIP")
    parser.add_argument("--stage", choices=("baseline", "junie", "hardened"), required=True)
    parser.add_argument("--source", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--chrome")
    parser.add_argument("--attempts", type=int, default=5)
    args = parser.parse_args()
    if args.attempts < 1:
        parser.error("--attempts must be at least one")
    with TemporaryDirectory(prefix="shotcall-junie-") as work:
        source = args.build.resolve()
        if source.is_file():
            print("Archive SHA-256:", sha256(source.read_bytes()).hexdigest())
            with ZipFile(source) as archive:
                root = "" if "index.html" in archive.namelist() else "game/"
                # Copy only trusted, fixed production asset families; reject paths escaping the temp directory.
                source = Path(work)
                for name in archive.namelist():
                    if not name.startswith(root) or name.endswith("/"):
                        continue
                    relative = Path(name[len(root):])
                    if relative.name not in {"index.html", "shotcall.js", "styles.css", "shotcall.svg"} and relative.parts[0] != "fonts":
                        continue
                    assert not relative.is_absolute() and ".." not in relative.parts
                    path = source / relative
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_bytes(archive.read(name))
        assert (source / "index.html").is_file(), "Build must contain index.html at its root"
        with ThreadingHTTPServer(("127.0.0.1", 0), partial(Server, directory=source)) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                asyncio.run(run(
                    f"http://127.0.0.1:{server.server_port}/", args.stage, args.attempts,
                    load_answers(args.source), args.chrome,
                ))
            finally:
                server.shutdown()
                thread.join()


if __name__ == "__main__":
    main()
