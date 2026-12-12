#!/usr/bin/env python3
"""Serve the unpacked Shotcall build on this machine only; no dependencies."""

from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import sys


class BoothHandler(SimpleHTTPRequestHandler):
    def end_headers(self):
        # If an operator replaces the kit, the next page load sees that build.
        self.send_header("Cache-Control", "no-store")
        super().end_headers()


def main():
    game = Path(__file__).resolve().parent / "game"
    if not (game / "index.html").is_file():
        print("Unzip the complete Shotcall booth kit before running the launcher.", file=sys.stderr)
        return 2

    address = ("127.0.0.1", 8765)
    try:
        server = ThreadingHTTPServer(address, partial(BoothHandler, directory=game))
    except OSError as error:
        print(f"Can't start the booth on port {address[1]}: {error}", file=sys.stderr)
        return 1
    url = f"http://{address[0]}:{address[1]}/?booth=1"
    with server:
        print(f"Open {url} in your browser. Press Ctrl+C here to stop.", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
