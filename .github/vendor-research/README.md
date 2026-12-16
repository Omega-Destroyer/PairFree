# Research your own vendor for PairFree

Waiting for your earbuds' vendor to come up in the [poll](https://github.com/Omega-Destroyer/PairFree/discussions/118) is one way, but to skip the line **you can do the research for your vendor yourself**, with an AI model, and hand the result in. Working out the protocol is the slow part of adding a vendor, so this can speed things up a lot.

You don't need the earbuds, you don't write code, and the same instructions work with any capable AI tool. The maintainers still build and test the support from your files, so it isn't instant, but it removes the long step.

This is one job per vendor, so use the most capable model you have access to, with its reasoning or "effort" setting on **high**. Not the maximum: that's overkill for this job and only costs more. A weaker model or a lower setting makes more mistakes, and a wrong byte ends up on someone's earbuds. Expect it to run for a long time.

## What you need

- An AI tool that can run commands and read and write files on your computer, such as a coding agent (Claude Code, Codex CLI, Gemini CLI, Cursor, OpenCode, and similar). A plain chat window cannot do this job.
- [Git](https://git-scm.com), [Python 3](https://python.org) and [jadx](https://github.com/skylot/jadx/releases) (the model can help you install the rest).
- The vendor's Android app, as a file (below).

## Steps

1. **Make a working folder** and clone PairFree into it:
   ```
   mkdir research-acme && cd research-acme
   git clone https://github.com/Omega-Destroyer/PairFree
   mkdir app work
   ```
2. **Get the vendor's app** into `app/` (all of its files if it comes in parts). Options:
   - **From your own Android phone (best).** Install the app from the Play Store, turn on USB debugging, and with `adb`: `adb shell pm path <package>` lists the files; `adb pull <path> app/` for each. This gives every part exactly as the vendor shipped it.
   - **[APKMirror](https://www.apkmirror.com)**, **[APKPure](https://apkpure.com)**: download the latest version. These often give a bundle (`.apkm`, `.xapk`) which is a zip file; the model will unpack it.
   - **[Aurora Store](https://auroraoss.com)** (an open Play Store client) on your phone, then pull with `adb` as above.
   - Do not install or run an APK from a website you don't trust; for research it only needs to be read, not installed.
   - The package name is in the Play Store link (`...details?id=com.acme.buds`).
3. **Give the model its instructions.** Copy [`INSTRUCTIONS.md`](INSTRUCTIONS.md) into the working folder under the name your tool reads (`CLAUDE.md` for Claude Code, `AGENTS.md` for Codex and many others), or paste it as the first message. Start the tool in the working folder, and tell it the vendor and package: *"Research Acme Buds (com.acme.buds) as the instructions say."*
4. **Let it work.** It reads the app (speakers the app supports are included: PairFree doesn't control speakers yet, but they may come later), compares what it finds with the protocols PairFree already supports, and writes a `submission/` folder with nine files and checks it with PairFree's `check_research.py`. It will not send anything to earbuds, contact the vendor, or submit anything. It stops and tells you when done.
5. **Look at the result before you share it.** Open `submission/FINDINGS.md` and `OPEN.md`. Check that the folder holds no APK, no code copied from the app, no keys or passwords, and nothing personal. The instructions make the model check this, but it is your name on it, so look.
6. **Hand it in** (pick one):
   - **Pull request (preferred).** Fork PairFree on GitHub, copy all nine files into `data/<vendor>/research/` of your fork (the checker also reads the four markdown files from `docs/<vendor>/` if you put them there), make sure `python PairFree/tools/check_research.py data/<vendor>/research` prints no error, change nothing else, and open a pull request titled `Research: <Vendor> (<app name> <version>)`.
   - **Issue.** Open an issue titled `Vendor research: <Vendor> (<app name> <version>)`, paste `FINDINGS.md` in it and attach the other eight files (or one `.zip` of `submission/`). If GitHub refuses `.json`, rename it to `.json.txt`.
   - Say in either that you did the research yourself, so you are credited in `CONTRIBUTORS.md`.

## If you own the earbuds

After the files are done, you can help further: install PairFree, open **Device → Record from the official app**, use the vendor's own app while it records, and attach the recording. A recording settles what the app's code leaves open. Don't send anything to the earbuds from scripts.

## Good to know

- Reading an app to learn how it communicates is what PairFree does for every vendor; see [docs/LEGAL.md](../../docs/LEGAL.md) (not legal advice). Nothing from the vendor, no code, no APK and no keys, is ever submitted or published.
- The research is only as good as the app. A vendor whose app keeps its model table on a server will have gaps; `OPEN.md` says which.
- You may be asked questions about your findings. Keep `work/` until the support is merged.
