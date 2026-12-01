# Is PairFree allowed?

PairFree controls the settings of earbuds and headphones from programs other than the maker's own phone app. To do that it speaks the same Bluetooth
protocol the maker's app speaks, which its authors worked out by studying how those devices and apps behave. This page says what that involves, what
PairFree does and does not contain, and why its authors believe it is lawful: reverse engineering for interoperability is recognised in the law of the
places where most of its users and authors live.

**This is not legal advice.** The people who write PairFree are not lawyers, laws differ from country to country, and nothing here is a promise that
a court anywhere would agree. It is the project's reasoning, written down so that anyone can check it. 

## What PairFree is for

- **Interoperability across systems.** Almost every one of these devices has a control app for a phone and nothing for a computer: on Windows or Linux
  the earbuds are left with plain Bluetooth audio, and their noise cancelling, equalizer and touch controls cannot be changed at all. PairFree gives the
  same settings to the Android, Windows and Linux programs, so the earbuds you bought work with the system you use.
- **Many devices, one program.** A person with earbuds from several makers (or a household with several) otherwise needs one app per brand, each with
  its own account, permissions and updates. PairFree is one app with the same screens for all of them.
- **Control of your own devices, with your data staying yours.** PairFree needs no account, has no analytics and, on Android, does not even have the
  internet permission. The devices are yours; their settings should not depend on a company's server or on an app that may be withdrawn.

## What PairFree does, and where

1. A maker's app is read **on the authors' own computers, outside this repository**, to learn how it talks to the device: which command, which
   bytes, which values. Recordings that users make of their own earbuds with the maker's app, and other open-source projects that have already
   documented a protocol, are used the same way (and credited in the [README](../README.md#credits) and [UPSTREAM.md](UPSTREAM.md)).
2. What goes into the repository is the result: **facts about the protocol** (this command number, this byte means that) in
   `docs/<brand>/PROTOCOL.md` and the tables under `data/`, and PairFree's **own code**, written from those facts. Where the code of another open-source
   project is used, it is credited and its licence respected.
3. PairFree's programs then speak that protocol to the earbuds you own and have paired, over the ordinary Bluetooth channels the devices offer.

## What PairFree does not contain or do

- It does **not** contain the maker's app code, libraries, SDKs, firmware images, APKs, or any key or credential that an app uses. The repository's
  rules forbid committing them, and what is read from an app stays outside it.
- Its programs make **no calls to any maker's servers**, and need no account with any maker or with PairFree. (The Windows program checks GitHub for
  updates, only if you allow it.)
- It has no firmware update feature. Firmware update and factory reset traffic is never sent without your explicit confirmation in that moment, and
  restart and power off only from an action you confirm on screen.
- It works with devices you have paired yourself and does not connect to other people's.
- Brand and product names appear only to say which devices it works with. PairFree is independent and is **not affiliated with or endorsed by** any
  of the makers named in the [README](../README.md#is-this-allowed); their names and marks belong to them.
