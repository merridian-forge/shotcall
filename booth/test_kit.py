#!/usr/bin/env python3
"""Exercise the unpacked kit and its actual loopback HTTP entry point."""

from argparse import ArgumentParser
from html.parser import HTMLParser
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.parse import urljoin, urlsplit
from urllib.request import build_opener, ProxyHandler
from zipfile import ZipFile


ROOT_URL = "http://127.0.0.1:8765/"


class EntryAssets(HTMLParser):
    def __init__(self):
        super().__init__()
        self.paths = set()

    def handle_starttag(self, tag, attrs):
        info = dict(attrs)
        if tag == "script" and "src" in info:
            self.paths.add(info["src"])
        if tag == "link" and info.get("rel") in ("stylesheet", "icon"):
            self.paths.add(info["href"])


def smoke(archive: Path):
    with TemporaryDirectory() as work:
        with ZipFile(archive) as kit:
            if kit.testzip() is not None:
                raise RuntimeError("Archive CRC check failed.")
            kit.extractall(work)
        launch = subprocess.Popen(
            [sys.executable, str(Path(work) / "launch.py")],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        try:
            if ROOT_URL not in launch.stdout.readline():
                raise RuntimeError("Booth did not start: " + launch.stderr.read())
            opener = build_opener(ProxyHandler({}))

            def get(url):
                target = urlsplit(url)
                if (target.scheme, target.netloc) != ("http", "127.0.0.1:8765"):
                    raise RuntimeError(f"Not a local booth asset: {url}")
                with opener.open(url, timeout=5) as response:
                    if response.status != 200 or response.headers.get("Cache-Control") != "no-store":
                        raise RuntimeError(f"Unexpected response for {url}")
                    return response.read()

            index = get(ROOT_URL + "?booth=1")
            assets = EntryAssets()
            assets.feed(index.decode("utf-8"))
            if not {"shotcall.js", "styles.css", "shotcall.svg"} <= assets.paths:
                raise RuntimeError("Expected production script and stylesheet were not linked.")
            fetched = {"index.html"}
            for path in sorted(assets.paths):
                url = urljoin(ROOT_URL, path)
                payload = get(url)
                fetched.add(path)
                if path.endswith(".css"):
                    for match in re.findall(r"url\(\s*['\"]?([^'\")]+)['\"]?\s*\)", payload.decode("utf-8")):
                        get(urljoin(url, match.strip()))
                        fetched.add(match.strip())
            print(f"PASS: loopback returned 200/no-store for all {len(fetched)} linked resources.")
        finally:
            launch.terminate()
            launch.communicate(timeout=5)


if __name__ == "__main__":
    cli = ArgumentParser(description=__doc__)
    cli.add_argument("archive", type=Path)
    smoke(cli.parse_args().archive)
