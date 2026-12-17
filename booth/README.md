# Shotcall: offline booth kit

A portable copy of the game for one booth computer with Python 3 and a modern browser.
Neither a game server account nor an internet connection is needed, even for the first page load.

1. Unzip the kit, open a terminal in the extracted folder, and run `python3 launch.py`
   (`py -3 launch.py` on Windows).
2. Open **http://127.0.0.1:8765/?booth=1** in the browser. Confirm that the title
   says **Booth mode**. Press **F** for full screen if the browser allows it.
3. Press **Enter** for solo or **D** for two-player duel. The game returns to the
   title after 12 seconds without an accepted choice in booth mode; it doesn't
   save a score for that abandoned run.
4. Choose **Open spectator board (new tab)** on the game's front page. Move the
   tab to the second screen. You can also open **http://127.0.0.1:8765/?spectator=1**
   in the same browser profile. Saved solo scores and completed duels update
   automatically. It does not show a duel in progress or link separate computers.
5. To stop the local server, press **Ctrl+C** in the terminal.

The launcher listens only on this computer. Use the same browser profile and
the same address and port between events if you want to keep its local scores. The
online site and the offline kit do not share scores; private browser mode can
erase scores when closed.

## Judge or operator check

Disconnect Wi-Fi before opening the URL. Start solo and leave it alone;
the home screen should return about 12 seconds after the countdown. Start
a new run, answer a few choices, then check that the normal results screen
allows a tag or Skip. If nobody responds to the unsigned result for 40 seconds,
the booth returns to the front page and discards that unsigned result. A reload
before the automatic return still allows recovery. Start a duel and confirm that the left and right keys
control different scores. On the spectator screen, confirm that a saved solo
score and a completed duel appear without refreshing. Reload the spectator
screen to check they are still there. Repeat with the next visitor without reloading.
If you see a storage warning, allow local browser storage or use a regular
browser window. The player's result remains available to retry or skip.

## Build a new kit from source

From the repository root, run `./gradlew jvmTest jsNodeTest jsBrowserDistribution`,
then `python3 booth/package.py build/shotcall-booth.zip`. Use a new output
filename for the next build; the packager won't overwrite an existing kit.
