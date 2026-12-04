"""One-off: removes the arms of the legacy `optionLabel` that data/<brand>/rows.json now answers (docs/ROWS_CLEANUP.md, phase 2).

    python tools/strip_option_arms.py

Keeps the Jabra arm (its words come from the generated JabraLabels) and the final `else -> option`. Run LegacyWordsGoldenTest afterwards: it says what the
removal changed. Removed with the legacy tables in phase 3.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PATH = ROOT / "android/app/src/main/kotlin/io/github/omegadestroyer/pairfree/ui/SettingRows.kt"
KEEP = ('key.startsWith("jb_") -> when {',)


def main():
    raw = PATH.read_bytes().decode("utf-8")
    crlf = "\r\n" in raw
    text = raw.replace("\r\n", "\n")
    head = "internal fun Context.optionLabel("
    a = text.index(head)
    start = text.index("\n", a) + 1
    end = text.index("\n    else -> option\n}", start) + 1
    lines = text[start:end].splitlines(True)
    arms = []
    for line in lines:
        if re.match(r"^    (?!\}|\)|else )\S", line) and (" -> " in line or line.rstrip().endswith("->")):
            arms.append([line])
        elif arms:
            arms[-1].append(line)
        else:
            raise SystemExit("text before the first arm: " + line)
    kept = [arm for arm in arms if arm[0].strip() in KEEP]
    print(f"{len(arms)} arms, {len(kept)} kept, {len(arms) - len(kept)} removed")
    text = text[:start] + "".join("".join(arm) for arm in kept) + text[end:]
    PATH.write_bytes((text.replace("\n", "\r\n") if crlf else text).encode("utf-8"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
