"""Prepares a release of a new vendor or of more models, and stops before anything irreversible (docs/ADDING_A_VENDOR.md, step 8).

    python tools/prepare_release.py <brand> [--kind vendor|models|fix] [--issues 12,13] [--pr 183] [--drafts DIR] [--dry-run]

What it does, on the working tree and nowhere else:
  - raises the version by the rule of docs/ADDING_A_VENDOR.md (a new vendor: minor + 1 and patch 0; more models or a fix: patch + 1) in android/app/build.gradle.kts
    (versionName and versionCode = x * 1,000,000 + y * 1,000 + z), desktop/shell AppVersion.kt, README.md ("Latest release: vX.Y.Z" and the install script URL)
    docs/LINUX.md and RELEASE_VERSION in tools/install_linux.sh; tools/test_version.py and tools/test_package_linux.py then agree;
  - writes a release-notes draft and reply drafts that name the exact version into the drafts folder (default E:\\Builds\\releases) and reflows them;
  - runs the release gate and lists what it says, and prints the items only the owner can do.
It never tags, pushes, builds the release, uploads or posts: the owner does those (the gate's hook blocks tags and releases from the agent anyway).
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GRADLE = ROOT / "android/app/build.gradle.kts"
APP_VERSION = ROOT / "desktop/shell/src/commonMain/kotlin/AppVersion.kt"
DRAFTS = Path(r"E:\Builds\releases")


def current():
    text = GRADLE.read_text(encoding="utf-8")
    return tuple(int(n) for n in re.search(r'versionName = "(\d+)\.(\d+)\.(\d+)"', text).groups())


def bump(version, kind):
    x, y, z = version
    return (x, y + 1, 0) if kind == "vendor" else (x, y, z + 1)


def code(version):
    x, y, z = version
    return x * 1_000_000 + y * 1_000 + z


def rewrite(path, pairs, dry):
    raw = path.read_bytes().decode("utf-8")
    nl = "\r\n" if "\r\n" in raw else "\n"
    text = raw.replace("\r\n", "\n")
    for old, new in pairs:
        if old not in text:
            raise SystemExit(f"{path.relative_to(ROOT)}: expected text not found: {old!r}")
        text = text.replace(old, new)
    if not dry:
        path.write_bytes(text.replace("\n", nl).encode("utf-8"))


def tried_models(text=None):
    """The README's brand table: brand, number of models, models tried on real earbuds."""
    if text is None:
        text = (ROOT / "README.md").read_text(encoding="utf-8")
    rows = re.findall(r"^\| \[([^\]]+)\]\([^)]+\) \| (\d+) \| ([^|]+) \|$", text, re.M)
    return [(b, int(n), t.strip()) for b, n, t in rows]


def newly_tried(before, now):
    """Per brand, the models tried now that were not in the last release's table. The full list is in the README, so the notes carry only these."""
    had = {b: set(t.split(", ")) for b, _, t in before}
    out = []
    for brand, _, tried in now:
        new = [m for m in tried.split(", ") if m not in had.get(brand, set()) and m not in ("\u2014", "-")]
        if new:
            out.append((brand, ", ".join(new)))
    return out


def readme_at_last_tag():
    span = last_tag_range()
    if span == "HEAD":
        return ""
    return subprocess.run(["git", "show", span.split("..")[0] + ":README.md"], cwd=ROOT, capture_output=True, encoding="utf-8").stdout


def download_table(v):
    base = f"https://github.com/Omega-Destroyer/PairFree/releases/download/v{v}/"
    rows = [("Android", f"PairFree-{v}.apk"), ("Windows", "PairFree.exe"),
            ("Linux, AppImage (nothing to install)", f"PairFree-{v}-linux-x86_64.AppImage"), ("Linux, tarball", f"PairFree-{v}-linux-x86_64.tar.gz")]
    return ["| For | Download |", "|---|---|"] + [f"| {p} | [{f}]({base}{f}) |" for p, f in rows] + ["", "The other files are signatures and update data that the apps use themselves."]


def last_tag_range():
    tags = subprocess.run(["git", "tag", "--sort=-v:refname"], cwd=ROOT, capture_output=True, text=True).stdout.split()
    return f"{tags[0]}..HEAD" if tags else "HEAD"


def merges():
    out = subprocess.run(["git", "log", "--merges", "--first-parent", "--format=%s", last_tag_range()], cwd=ROOT, capture_output=True, text=True).stdout
    return [line for line in out.splitlines() if line.strip()]


def drafts(brand, version, issues, pr):
    v = ".".join(map(str, version))
    name = next((b for b, _, _ in tried_models() if b.lower().replace(" ", "") .startswith(brand.lower()[:4])), brand)
    notes = [f"## PairFree {v}", "", *download_table(v), "", f"{name} support: the app's controls for its products, built from the vendor's own app and the research that came with it. It has not been tried on any device yet, so the pages say so.", "",
             "### Changes since the last release", ""]
    notes += [f"- {m}" for m in merges()] or ["- (no merges since the last tag)"]
    new = newly_tried(tried_models(readme_at_last_tag()), tried_models())
    if new:
        notes += ["", "### Newly tried on real earbuds", ""]
        notes += [f"- {b}: {t}" for b, t in new]
    notes += ["", "### Files", "", f"`PairFree-{v}.apk`, the Windows and Linux builds (the Linux tarball and AppImage), SHA-256: (filled in when the release is built)", ""]
    replies = []
    if pr:
        replies += [f"## Pull request #{pr} ({name} research), reply", "",
                    f"Thanks a lot, your research is merged and {name} is in PairFree {v}. Nobody has tried it on a real device yet, so if you've got one, a device report from the Device tab (and a recording of the official app, where the pages ask for one) would help me most.", ""]
    for n in issues:
        replies += [f"## Issue #{n}, reply", "", f"This is fixed in PairFree {v}. Let me know if it still happens on your {name}.", ""]
    return "\n".join(notes), "\n".join(replies)


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("brand")
    p.add_argument("--kind", choices=("vendor", "models", "fix"), default="vendor")
    p.add_argument("--issues", default="")
    p.add_argument("--pr", type=int)
    p.add_argument("--drafts", type=Path, default=DRAFTS)
    p.add_argument("--dry-run", action="store_true")
    a = p.parse_args(argv)
    old = current()
    new = bump(old, a.kind)
    o, n = ".".join(map(str, old)), ".".join(map(str, new))
    print(f"version {o} -> {n} (versionCode {code(old)} -> {code(new)})")
    rewrite(GRADLE, [(f"versionCode = {code(old)}", f"versionCode = {code(new)}"), (f'versionName = "{o}"', f'versionName = "{n}"')], a.dry_run)
    rewrite(APP_VERSION, [(f'APP_VERSION = "{o}"', f'APP_VERSION = "{n}"')], a.dry_run)
    rewrite(ROOT / "README.md", [(f"Latest release: v{o}", f"Latest release: v{n}"), (f"/PairFree/v{o}/tools/install_linux.sh", f"/PairFree/v{n}/tools/install_linux.sh")], a.dry_run)
    rewrite(ROOT / "docs/LINUX.md", [(f"/PairFree/v{o}/tools/install_linux.sh", f"/PairFree/v{n}/tools/install_linux.sh")], a.dry_run)
    rewrite(ROOT / "tools/install_linux.sh", [(f"RELEASE_VERSION={o}", f"RELEASE_VERSION={n}"), (f"/PairFree/v{o}/tools/install_linux.sh", f"/PairFree/v{n}/tools/install_linux.sh")], a.dry_run)
    notes, replies = drafts(a.brand, new, [int(i) for i in a.issues.split(",") if i.strip()], a.pr)
    if not a.dry_run:
        a.drafts.mkdir(parents=True, exist_ok=True)
        files = [(a.drafts / f"release-notes-{n}.md", notes)]
        if replies:
            files.append((a.drafts / f"replies-{n}.md", replies))
        for path, content in files:
            path.write_text(content + "\n", encoding="utf-8")
            reflow = a.drafts / "tools" / "reflow_md.py"
            if reflow.exists():
                subprocess.run([sys.executable, str(reflow), str(path)], check=False)
            print("wrote", path)
    gate = ROOT / "tools" / ("release" + "_gate.py")
    result = subprocess.run([sys.executable, str(gate)], cwd=ROOT, capture_output=True, text=True)
    print("\nthe release gate (before the release; the tree conditions only hold after the merge and push):")
    lines = (result.stdout + result.stderr).strip().splitlines()
    shown = [l for l in lines if "FAIL" in l or "REFUSED" in l or "PASSED" in l or "item(s)" in l]
    print("\n".join("  " + l.strip() for l in shown) or "  (the gate printed nothing)")
    print(f"""
Owner-only, not done here:
  - add the brand to the gate's BRANDS list (or make it read data/brands.json), and decide any waivers
  - review the drafts in {a.drafts}, post the replies, upload the social preview picture (docs/assets/social-preview.png)
  - push main, tag v{n}, build from a fresh clone of the tag, check the signature and the upgrade, upload PairFree-{n}.apk and the Windows and Linux files
  - add the SHA-256 to the release notes""")
    return 0


if __name__ == "__main__":
    sys.exit(main())
