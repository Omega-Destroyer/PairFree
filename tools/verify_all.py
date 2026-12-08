"""Runs every check a vendor integration needs and prints one table (docs/ADDING_A_VENDOR.md, step 6).

    python tools/verify_all.py [--root DIR] [--only python,android,windows,linux] [--skip linux] [--stop]

Steps (each with its own log in <root>/build-logs/):
  python    python -m unittest discover -s tools   (includes every generator's freshness test and the wiring test)
  android   :protocol:test :core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
  windows   :app:compileKotlinMingwX64 :shell:mingwX64Test :ui:mingwX64Test   (the icon step is not run: it fails in worktrees)
  linux     :linux:linuxX64Test :ui:linuxX64Test :shell:linuxX64Test in the pairfree/linux-review:f44 Docker image

The Gradle builds must run on a local drive (Gradle 9 refuses the NAS): a worktree on E: or the E: mirror. Exit code 0 only when every step passed;
nothing is skipped silently: a step that cannot run is reported as such and counts as a failure.
"""
import argparse
import os
import re
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA_HOME_DEFAULT = r"C:\Program Files\Android\Android Studio\jbr"
DOCKER_IMAGE = "pairfree/linux-review:f44"


def decode(raw: bytes) -> str:
    """A log as text: Gradle writes UTF-16 when PowerShell redirects its output."""
    if raw[:2] in (b"\xff\xfe", b"\xfe\xff"):
        return raw.decode("utf-16", errors="replace")
    return raw.decode("utf-8", errors="replace")


def summarize(text: str, limit: int = 8):
    """The outcome of a Gradle or unittest log: 'ok' or the first failing lines."""
    lines = [l.strip() for l in text.splitlines()]
    build_failed = any(l.startswith("BUILD FAILED") for l in lines)
    if any(l.startswith("BUILD SUCCESSFUL") for l in lines) and not build_failed:
        return True, []
    if re.search(r"^OK( \(|$)", text, re.M) and "FAILED" not in text and "Ran " in text:
        return True, []
    failed = [l for l in lines if l.startswith("e: ") or " FAILED" in l or l.startswith("FAIL:") or l.startswith("ERROR:") or "What went wrong" in l]
    wrong = []
    if "What went wrong:" in text:
        i = text.index("What went wrong:")
        wrong = [l.strip() for l in text[i:i + 600].splitlines()[1:4] if l.strip()]
    return False, (failed + wrong)[:limit] or (["BUILD FAILED"] if build_failed else ["no BUILD SUCCESSFUL in the log"])


def run(name, command, cwd, root, env=None, timeout=3600):
    log = root / "build-logs" / f"{name}.log"
    log.parent.mkdir(exist_ok=True)
    started = time.time()
    try:
        with open(log, "wb") as out:
            proc = subprocess.run(command, cwd=cwd, env=env, stdout=out, stderr=subprocess.STDOUT, timeout=timeout)
        code = proc.returncode
    except FileNotFoundError as e:
        return {"name": name, "ok": False, "seconds": 0, "log": log, "why": [f"cannot run: {e}"]}
    except subprocess.TimeoutExpired:
        return {"name": name, "ok": False, "seconds": timeout, "log": log, "why": [f"timed out after {timeout} s"]}
    ok, why = summarize(decode(log.read_bytes()))
    return {"name": name, "ok": ok and code == 0, "seconds": round(time.time() - started), "log": log, "why": why if not (ok and code == 0) else []}


def steps(root: Path):
    java = os.environ.get("JAVA_HOME") or (JAVA_HOME_DEFAULT if Path(JAVA_HOME_DEFAULT).exists() else None)
    env = dict(os.environ)
    if java:
        env["JAVA_HOME"] = java
    gradle = "gradlew.bat" if os.name == "nt" else "./gradlew"
    common = ["--no-daemon", "--console=plain", "--continue"]
    android = root / "android"
    return {
        "python": ([sys.executable, "-m", "unittest", "discover", "-s", "tools"], root, env),
        "android": ([str(android / gradle), *common, ":protocol:test", ":core:test", ":app:testDebugUnitTest", ":app:assembleDebug", ":app:lintDebug"], android, env),
        "windows": ([str(android / gradle), *common, "-p", "../desktop", ":app:compileKotlinMingwX64", ":shell:mingwX64Test", ":ui:mingwX64Test"], android, env),
        "linux": (["docker", "run", "--rm", "-v", f"{root}:/src", "-w", "/src/android", DOCKER_IMAGE, "sh", "-c",
                   "command -v openssl >/dev/null || dnf -y -q install openssl >/dev/null; ./gradlew --no-daemon --console=plain --continue -p ../desktop :linux:linuxX64Test :ui:linuxX64Test :shell:linuxX64Test -x compileIcon"], root, env),
    }


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--root", type=Path, default=ROOT)
    p.add_argument("--only")
    p.add_argument("--skip")
    p.add_argument("--stop", action="store_true", help="stop at the first failing step")
    args = p.parse_args(argv)
    root = args.root.resolve()
    if root.drive.upper() in ("X:", "") or str(root).startswith("\\\\"):
        print(f"{root} is on the NAS: Gradle 9 refuses to build there. Run this in a worktree or the mirror on a local drive.", file=sys.stderr)
        return 2
    lock = root / "build-logs" / "verify_all.lock"
    lock.parent.mkdir(exist_ok=True)
    if lock.exists():
        try:
            pid = int(lock.read_text().strip())
            alive = subprocess.run(["tasklist", "/FI", f"PID eq {pid}"], capture_output=True, text=True).stdout if os.name == "nt" else ""
            running = str(pid) in alive if os.name == "nt" else Path(f"/proc/{pid}").exists()
        except (ValueError, OSError):
            running = False
        if running:
            print(f"another verify_all (process {pid}) is running on {root}; two runs write the same logs and build folders. Wait for it.", file=sys.stderr)
            return 2
    lock.write_text(str(os.getpid()))
    try:
        return _run_steps(args, root)
    finally:
        try:
            lock.unlink()
        except OSError:
            pass


def _run_steps(args, root):
    plan = steps(root)
    chosen = [s for s in plan if (not args.only or s in args.only.split(",")) and s not in (args.skip.split(",") if args.skip else [])]
    results = []
    for name in chosen:
        command, cwd, env = plan[name]
        print(f"... {name}", flush=True)
        result = run(name, command, cwd, root, env)
        results.append(result)
        print(f"    {'ok' if result['ok'] else 'FAILED'} in {result['seconds']} s", flush=True)
        if not result["ok"] and args.stop:
            break
    print("\n" + "step".ljust(10) + "result".ljust(10) + "seconds".ljust(10) + "log")
    for r in results:
        print(r["name"].ljust(10) + ("ok" if r["ok"] else "FAILED").ljust(10) + str(r["seconds"]).ljust(10) + str(r["log"]))
    for r in results:
        for line in r["why"]:
            print(f"  [{r['name']}] {line[:220]}")
    return 0 if results and all(r["ok"] for r in results) else 1


if __name__ == "__main__":
    sys.exit(main())
