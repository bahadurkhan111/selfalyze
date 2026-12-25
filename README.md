# Selfalyze

A chess analysis app for Android where you analyze first and Stockfish second.

You go through your game on one screen, write what you were thinking, play the lines you saw and judge the position yourself. Stockfish reads the game in the background but shows nothing. When you're ready, you say where the game turned and hold the seal to open it. Your notes stay in blue, what you and Stockfish agree on turns green, and the rest is corrected in red.

## What it does

- **Ribbon:** slide through the game. Tall bars are your long thinks. After you open the engine, it becomes Stockfish's graph.
- **Your lines:** any move you play on the board is written down as a line. Stockfish later walks each line and shows the first move where it breaks.
- **Your own bar:** you drag the evaluation bar before the engine moves it.
- **Pass, Fade, Freeze:** see the threat, dim the pieces outside the fight, or calculate while the board stays still.
- **Three layers:** what the move cost, then the better move, then why.
- **Notebook:** the positions you got wrong come back after 1, 3, 9, 21 and 60 days.
- **In and out:** import from Chess.com or Lichess, paste a PGN, and share a PGN with your notes and lines that a Lichess study can read.

Everything stays on the phone. The only thing it downloads is your public games.

## Building

Every push builds an APK on GitHub: open **Actions**, pick the newest run and download **selfalyze-apk**. The build compiles Stockfish 17.1 from its official source for 64-bit ARM phones.

To build on a computer, put a Stockfish binary for Android at `app/src/main/jniLibs/arm64-v8a/libstockfish.so`, then run `./gradlew assembleRelease`. The app still opens without it, but the engine won't answer.

The APK is signed with a temporary debug key, so a newer build may ask you to uninstall the old one first. That removes your games. Add a release key before you rely on it.

## Licences

Selfalyze is free software under the GNU General Public License, version 3 (see `LICENSE`), because it ships Stockfish and the MPChess pieces. Anyone who gets the app must be able to get this source code too.

- Stockfish 17.1, the Stockfish developers, GPL version 3
- MPChess pieces, Maxime Chupin, GPL version 3 or later
- Notionists drawings, Zoish, CC0
- Schibsted Grotesk, The Schibsted Grotesk Project Authors, SIL Open Font License 1.1 (see `app/OFL.txt`)
- Opening names, Lichess, CC0
