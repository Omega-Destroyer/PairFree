# Security policy

PairFree talks directly to Bluetooth devices. The Android app has no internet
permission, and the desktop programs contact only GitHub, for the update check,
and only if you allowed it. A security problem here is therefore mostly one of the app, the desktop programs or the
tools: a crash or memory exhaustion from a malformed device reply, a report that
leaks a device address or a person's name, a release artefact that can be
replaced, or a permission the app should not need.

## Reporting a vulnerability

Please do not open a public issue for a security problem.

Use GitHub's private vulnerability reporting:
<https://github.com/Omega-Destroyer/PairFree/security/advisories/new>

Include, as far as you can:

- the version (`0.23.0`, a commit, or `main`),
- the platform (Android version and phone, or the desktop system),
- the device brand and model, if the problem needs a Bluetooth device,
- what an attacker can do, and the steps that reproduce it,
- any log or report, with Bluetooth addresses and serial numbers masked.

You will get an acknowledgement, and credit in the fix's release notes unless you
ask otherwise.

## Supported versions

The latest release and `main` receive fixes. Older releases are not maintained.

## Out of scope

- Vulnerabilities in a vendor's own app, firmware or cloud service.
- Problems that need physical access to the phone or computer.
- Bluetooth range denial of service, or a device that simply answers badly
  (PairFree must not crash; a reproducible crash is still worth reporting).
- A device address or name that you yourself put in a report. A report or log
  that PairFree creates and that still shows an unmasked address, serial number
  or name is in scope.

## Secrets

The repository holds no signing key, vendor key or credential. The Android
release key and the desktop update key live outside it, and the desktop program
checks an update's signature before replacing itself.
