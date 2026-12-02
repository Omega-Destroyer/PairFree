#!/bin/sh
# PairFree's installer for Linux: checks the libraries the program needs, offers to install the
# missing ones with the distribution's own package manager, and puts PairFree in ~/.local with its
# icon and a menu entry. Run it from the folder the release was unpacked into.
#
#   ./install.sh              check the libraries, then install into ~/.local
#   ./install.sh --check      only check: reports what is missing, changes nothing (exit 1 if so)
#   ./install.sh --no-deps    only install the files; never touch packages
#   ./install.sh --system     install into /usr/local instead (sudo for the files)
#   ./install.sh --prefix DIR install into DIR instead of ~/.local
#   ./install.sh --uninstall  remove the files this script installed
#   ./install.sh --yes        do not ask before installing the missing libraries
#   ./install.sh --help       this text
#
#   curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/main/tools/install_linux.sh | sh
#
# The same installer, fetched from the upstream repository: with no PairFree next to it (piped from
# curl, or the installer on its own) it downloads the latest release from GitHub first, verifies the
# checksum GitHub publishes for it when there is one, and carries on with the arguments it was given.
#
# Packages are installed with apt-get (Debian, Ubuntu), dnf or yum (Fedora, RHEL) or pacman (Arch);
# any other distribution is told which libraries are missing and left to install them itself.
set -eu

PROG=PairFree
UPSTREAM=Omega-Destroyer/PairFree
RAW_URL=https://raw.githubusercontent.com/$UPSTREAM/main/tools/install_linux.sh
API_URL=https://api.github.com/repos/$UPSTREAM/releases/latest
HERE=$(dirname "$0")
HERE=$(CDPATH= cd "$HERE" && pwd)
PROGRAM=$HERE/$PROG
ACTION=install
WITH_DEPS=yes
ASSUME_YES=no
PREFIX=
PRINT_LIST=
ICON_FILE=
PM=
RUN=
LDD_OUT=
LDD_STATUS=0
MISSING_LIBS=
PKGS=
UNMAPPED=

die() {
    printf 'install.sh: %s\n' "$*" >&2
    exit 1
}

# The temporary folders this run made, removed however it ends.
cleanup() {
    if [ -n "${_work:-}" ]; then
        rm -rf "$_work" || true
    fi
    if [ -n "${_tmp:-}" ]; then
        rm -f "$_tmp" || true
    fi
}
trap cleanup EXIT

note() {
    printf '%s\n' "$*"
}

warn() {
    printf 'install.sh: %s\n' "$*" >&2
}

usage() {
    cat <<'EOF'
PairFree's installer for Linux.

  ./install.sh              check the libraries, then install PairFree into ~/.local
  ./install.sh --check      only check: says what is missing, changes nothing (exit 1 if so)
  ./install.sh --no-deps    install the files only, never touch packages
  ./install.sh --system     install into /usr/local instead of ~/.local (sudo for the files)
  ./install.sh --prefix DIR install into DIR instead of ~/.local
  ./install.sh --uninstall  remove the files this script installed
  ./install.sh --yes        say yes to installing the missing libraries
  ./install.sh --help       this text
  ./install.sh --print-packages LIST   print the packages these library names map to (for tests)

Package names are known for apt-get (Debian, Ubuntu), dnf and yum (Fedora, RHEL) and pacman (Arch).
The files go to bin/, share/applications and share/icons under the prefix; no root is needed for ~/.local.

One-liner, from the upstream repository (downloads the latest release when PairFree is not here):

  curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/main/tools/install_linux.sh | sh
EOF
}

os_value() {
    # One value from /etc/os-release, without sourcing the file (it is not ours to execute).
    [ -r /etc/os-release ] || return 0
    sed -n "s/^$1=//p" /etc/os-release | head -n 1 | tr -d '"'
}

detect_pm() {
    # The package manager the distribution itself names first, then any of the known ones present.
    _ids=" $(os_value ID) $(os_value ID_LIKE) "
    _candidates=
    case $_ids in
        *" debian "* | *" ubuntu "*) _candidates=apt-get ;;
        *" fedora "* | *" rhel "* | *" centos "* | *" rocky "* | *" almalinux "*) _candidates="dnf yum" ;;
        *" arch "*) _candidates=pacman ;;
    esac
    for _pm in $_candidates apt-get dnf yum pacman; do
        if command -v "$_pm" >/dev/null 2>&1; then
            printf '%s\n' "$_pm"
            return 0
        fi
    done
    return 0
}

component_of() {
    # Which need of PairFree a missing library belongs to; empty when it is not one we know.
    case $1 in
        libbluetooth.so*) echo bluez ;;
        libgio-2.0.so* | libgobject-2.0.so* | libglib-2.0.so* | libgmodule-2.0.so*) echo glib ;;
        libgtk-4.so*) echo gtk4 ;;
        libpango*.so* | libpangocairo*.so*) echo pango ;;
        libcairo*.so*) echo cairo ;;
        libgstreamer-1.0.so*) echo gstreamer ;;
        libgst*.so*) echo gst-base ;;
        libvulkan.so*) echo vulkan ;;
        libstdc++.so*) echo libstdc++ ;;
        libgcc_s.so*) echo libgcc ;;
        *) echo "" ;;
    esac
}

package_for() {
    # The package that provides one need, for the detected package manager.
    case $PM in
        apt-get)
            case $1 in
                bluez) echo libbluetooth3 ;;
                glib) echo libglib2.0-0 ;;
                gtk4) echo libgtk-4-1 ;;
                pango) echo libpango-1.0-0 ;;
                cairo) echo libcairo2 ;;
                gstreamer) echo libgstreamer1.0-0 ;;
                gst-base) echo libgstreamer-plugins-base1.0-0 ;;
                vulkan) echo libvulkan1 ;;
                libstdc++) echo libstdc++6 ;;
                libgcc) echo libgcc-s1 ;;
            esac
            ;;
        dnf | yum)
            case $1 in
                bluez) echo bluez-libs ;;
                glib) echo glib2 ;;
                gtk4) echo gtk4 ;;
                pango) echo pango ;;
                cairo) echo cairo ;;
                gstreamer) echo gstreamer1 ;;
                gst-base) echo gstreamer1-plugins-base-libs ;;
                vulkan) echo vulkan-loader ;;
                libstdc++) echo libstdc++ ;;
                libgcc) echo libgcc ;;
            esac
            ;;
        pacman)
            case $1 in
                bluez) echo bluez ;;
                glib) echo glib2 ;;
                gtk4) echo gtk4 ;;
                pango) echo pango ;;
                cairo) echo cairo ;;
                gstreamer) echo gstreamer ;;
                gst-base) echo gst-plugins-base-libs ;;
                vulkan) echo vulkan-icd-loader ;;
                libstdc++) echo gcc-libs ;;
                libgcc) echo gcc-libs ;;
            esac
            ;;
    esac
}

pkg_available() {
    # Whether the package manager knows the package, so a wrong name never aborts the whole install.
    case $PM in
        apt-get) apt-cache show --no-all-versions "$1" >/dev/null 2>&1 ;;
        pacman) pacman -Si "$1" >/dev/null 2>&1 ;;
        *) return 0 ;;
    esac
}

have_any() {
    for _c in "$@"; do
        if command -v "$_c" >/dev/null 2>&1; then
            return 0
        fi
    done
    return 1
}

confirm() {
    if [ "$ASSUME_YES" = yes ]; then
        return 0
    fi
    if [ -t 0 ]; then
        printf '%s [y/N] ' "$1"
        read -r _answer || _answer=
    elif [ -r /dev/tty ]; then
        # Piped from curl, stdin holds the script: ask on the terminal instead.
        printf '%s [y/N] ' "$1" > /dev/tty || return 1
        read -r _answer < /dev/tty || _answer=
    else
        return 1
    fi
    case $_answer in
        y | Y | yes | YES | o | O | oui | OUI) return 0 ;;
        *) return 1 ;;
    esac
}

pm_command() {
    # The full command line that installs the packages, without sudo.
    case $PM in
        apt-get) printf 'DEBIAN_FRONTEND=noninteractive apt-get install -y %s' "$1" ;;
        dnf | yum) printf '%s install -y %s' "$PM" "$1" ;;
        pacman) printf 'pacman -S --noconfirm --needed %s' "$1" ;;
        *) return 1 ;;
    esac
}

check_libraries() {
    # Fills MISSING_LIBS (the missing sonames), PKGS (their packages) and UNMAPPED (the rest).
    MISSING_LIBS=
    PKGS=
    UNMAPPED=
    LDD_STATUS=0
    if ! command -v ldd >/dev/null 2>&1; then
        warn "ldd is not available here, so the libraries cannot be checked."
        return 0
    fi
    LDD_OUT=$(ldd "$PROGRAM" 2>&1) || LDD_STATUS=$?
    if printf '%s\n' "$LDD_OUT" | grep -q 'GLIBC_[0-9][0-9.]*.*not found'; then
        _need=$(printf '%s\n' "$LDD_OUT" | grep -o 'GLIBC_[0-9][0-9.]*' |
            awk -F_ '{split($2, a, "."); n = a[1] * 1000 + a[2]; if (n > max) {max = n; best = $2}} END {print best}')
        _have=$(ldd --version 2>/dev/null | head -n 1 | awk '{print $NF}' | grep -o '^[0-9][0-9.]*' || true)
        if [ -n "${_have:-}" ]; then
            die "$PROG needs glibc $_need or newer and this system has $_have. No package can fix that: use a distribution with a newer glibc, or build PairFree from source (docs/LINUX.md)."
        fi
        die "$PROG needs glibc $_need or newer and this system is older. Use a distribution with a newer glibc, or build PairFree from source (docs/LINUX.md)."
    fi
    if [ "$LDD_STATUS" -ne 0 ] && ! printf '%s\n' "$LDD_OUT" | grep -q 'not found'; then
        die "the libraries of $PROG could not be listed:
$LDD_OUT"
    fi
    MISSING_LIBS=$(printf '%s\n' "$LDD_OUT" | sed -n 's/^[[:space:]]*\([^[:space:]]*\)[[:space:]]*=> not found.*/\1/p' | tr '\n' ' ')
    MISSING_LIBS=${MISSING_LIBS% }
    [ -n "$MISSING_LIBS" ] || return 0
    map_sonames "$MISSING_LIBS"
}

map_sonames() {
    # $1: space-separated library names; fills PKGS (their packages) and UNMAPPED (the rest).
    PKGS=
    UNMAPPED=
    _pkgs=
    for _soname in $1; do
        _pkg=$(package_for "$(component_of "$_soname")")
        if [ -n "$_pkg" ]; then
            _pkgs="$_pkgs $_pkg"
        else
            UNMAPPED="$UNMAPPED $_soname"
        fi
    done
    if [ -n "$_pkgs" ]; then
        _found=
        for _p in $_pkgs; do
            if pkg_available "$_p"; then
                _found="$_found $_p"
            fi
        done
        # With an empty package index nothing looks available: try the names as they are.
        [ -n "$_found" ] || _found=$_pkgs
        PKGS=$(printf '%s\n' $_found | sort -u | tr '\n' ' ')
        PKGS=${PKGS% }
    fi
}

install_missing_packages() {
    _cmd=$(pm_command "$PKGS") || return 1
    note "Installing with $PM: $PKGS"
    if [ "$(id -u)" -eq 0 ]; then
        sh -c "$_cmd"
    elif command -v sudo >/dev/null 2>&1; then
        sudo sh -c "$_cmd"
    else
        warn "root is needed and sudo is not here. Run it yourself later: sudo $_cmd"
        return 1
    fi
}

opt_hint() {
    # The package to install for one optional helper, for the detected package manager.
    [ -n "$PM" ] || return 0
    case $PM:$1 in
        apt-get:tone) printf ' [sudo apt-get install pulseaudio-utils]' ;;
        apt-get:pactl) printf ' [sudo apt-get install pulseaudio-utils]' ;;
        apt-get:dialog) printf ' [sudo apt-get install zenity]' ;;
        apt-get:bluez) printf ' [sudo apt-get install bluez]' ;;
        dnf:tone | yum:tone) printf ' [sudo %s install pulseaudio-utils]' "$PM" ;;
        dnf:pactl | yum:pactl) printf ' [sudo %s install pulseaudio-utils]' "$PM" ;;
        dnf:dialog | yum:dialog) printf ' [sudo %s install zenity]' "$PM" ;;
        dnf:bluez | yum:bluez) printf ' [sudo %s install bluez]' "$PM" ;;
        pacman:tone) printf ' [sudo pacman -S libpulse]' ;;
        pacman:pactl) printf ' [sudo pacman -S libpulse]' ;;
        pacman:dialog) printf ' [sudo pacman -S zenity]' ;;
        pacman:bluez) printf ' [sudo pacman -S bluez]' ;;
    esac
}

report_optional() {
    # What PairFree can use but does not start without.
    printf 'Optional helpers (PairFree starts without them):\n'
    _any=no
    if ! have_any paplay pw-play aplay; then
        printf '  not found (optional): paplay, pw-play or aplay, for the tests tones%s\n' "$(opt_hint tone)"
        _any=yes
    fi
    if ! have_any pactl; then
        printf '  not found (optional): pactl, which the hearing and seal tests use to set the volume%s\n' "$(opt_hint pactl)"
        _any=yes
    fi
    if ! have_any zenity kdialog; then
        printf '  not found (optional): zenity or kdialog, for importing and exporting equalizer profiles%s\n' "$(opt_hint dialog)"
        _any=yes
    fi
    if ! have_any bluetoothctl; then
        printf '  not found (optional): bluetoothctl, BlueZ command-line tools%s\n' "$(opt_hint bluez)"
        _any=yes
    fi
    [ "$_any" = yes ] || printf '  optional helpers: all found\n'
}

as_root() {
    if [ -n "$RUN" ]; then
        sudo "$@"
    else
        "$@"
    fi
}

install_files() {
    RUN=
    if ! mkdir -p "$BINDIR" "$APPDIR" "$ICONDIR" 2>/dev/null; then
        if [ "$(id -u)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then
            RUN=sudo
            sudo mkdir -p "$BINDIR" "$APPDIR" "$ICONDIR" ||
                die "cannot create the folders under $DATADIR"
        else
            die "cannot create the folders under $DATADIR (no permission and no sudo)"
        fi
    fi
    as_root install -m 755 "$PROGRAM" "$BINDIR/$PROG"
    ICON_FILE=
    if [ -f "$HERE/pairfree.png" ]; then
        as_root install -m 644 "$HERE/pairfree.png" "$ICONDIR/pairfree.png"
        ICON_FILE=$ICONDIR/pairfree.png
    else
        warn "pairfree.png is missing next to this script, so the menu entry has no icon."
    fi
    # The menu entry that ships, with Exec rewritten to where PairFree now is.
    _tmp=$(mktemp)
    if [ -f "$HERE/pairfree.desktop" ]; then
        awk -v exec="$BINDIR/$PROG" '
            BEGIN {done = 0}
            /^Exec=/ {print "Exec=\"" exec "\""; done = 1; next}
            {print}
            END {if (!done) print "Exec=\"" exec "\""}
        ' "$HERE/pairfree.desktop" > "$_tmp"
    else
        cat > "$_tmp" <<EOF
[Desktop Entry]
Type=Application
Name=PairFree
Comment=Settings for earbuds and headphones of many brands
Exec="$BINDIR/$PROG"
Icon=pairfree
Terminal=false
Categories=AudioVideo;Audio;Settings;
Keywords=earbuds;headphones;bluetooth;equalizer;noise cancelling;
EOF
    fi
    as_root install -m 644 "$_tmp" "$APPDIR/pairfree.desktop"
    rm -f "$_tmp"
    _tmp=
    if command -v update-desktop-database >/dev/null 2>&1; then
        update-desktop-database "$APPDIR" 2>/dev/null || true
    fi
    if command -v gtk-update-icon-cache >/dev/null 2>&1; then
        gtk-update-icon-cache -f -t "$DATADIR/icons/hicolor" 2>/dev/null || true
    fi
}

do_uninstall() {
    RUN=
    if [ "$(id -u)" -ne 0 ] && ! rm -f "$BINDIR/$PROG" "$APPDIR/pairfree.desktop" "$ICONDIR/pairfree.png" 2>/dev/null; then
        if command -v sudo >/dev/null 2>&1; then
            RUN=sudo
        else
            die "cannot remove the files under $DATADIR (no permission and no sudo)"
        fi
    fi
    as_root rm -f "$BINDIR/$PROG" "$APPDIR/pairfree.desktop" "$ICONDIR/pairfree.png"
    as_root rmdir "$ICONDIR" "$DATADIR/icons/hicolor/256x256" "$DATADIR/icons/hicolor" 2>/dev/null || true
    if command -v update-desktop-database >/dev/null 2>&1; then
        update-desktop-database "$APPDIR" 2>/dev/null || true
    fi
    if command -v gtk-update-icon-cache >/dev/null 2>&1; then
        gtk-update-icon-cache -f -t "$DATADIR/icons/hicolor" 2>/dev/null || true
    fi
    note "PairFree is removed from $BINDIR. Your settings in ~/.config/pairfree are left alone."
}

fetch_release() {
    # No PairFree here (a script piped from curl, or the installer on its own): download the latest
    # release from the upstream repository and carry on with the files it holds.
    if command -v curl >/dev/null 2>&1; then
        DOWNLOADER=curl
    elif command -v wget >/dev/null 2>&1; then
        DOWNLOADER=wget
    else
        die "PairFree is not here and neither curl nor wget is. Download PairFree-<version>-linux-x86_64.tar.gz from https://github.com/$UPSTREAM/releases and run the install.sh it holds."
    fi
    note "PairFree is not next to this script; fetching the latest release from https://github.com/$UPSTREAM/releases"
    if [ "$DOWNLOADER" = curl ]; then
        _api=$(curl -fsSL "$API_URL") ||
            die "the release information could not be read from GitHub. Get the file yourself: https://github.com/$UPSTREAM/releases"
    else
        _api=$(wget -qO- "$API_URL") ||
            die "the release information could not be read from GitHub. Get the file yourself: https://github.com/$UPSTREAM/releases"
    fi
    _tag=$(printf '%s\n' "$_api" | sed -n 's/.*"tag_name": *"\([^"]*\)".*/\1/p' | head -n 1)
    if [ -z "$_tag" ] && command -v curl >/dev/null 2>&1; then
        # No tag in the answer, as when the API's rate limit is spent: the redirect still names it.
        _tag=$(curl -fsSI "https://github.com/$UPSTREAM/releases/latest" 2>/dev/null |
            sed -n 's/^[Ll]ocation:.*\/tag\/\([^[:space:]]*\).*/\1/p' | tr -d '\r' | head -n 1)
    fi
    [ -n "$_tag" ] || die "the latest release could not be found. Get it yourself: https://github.com/$UPSTREAM/releases"
    _asset=PairFree-${_tag#v}-linux-x86_64.tar.gz
    _work=$(mktemp -d) || die "no temporary folder could be created."
    note "Downloading $_asset"
    if [ "$DOWNLOADER" = curl ]; then
        curl -fL -o "$_work/$_asset" "https://github.com/$UPSTREAM/releases/download/$_tag/$_asset" ||
            die "the download failed: https://github.com/$UPSTREAM/releases"
    else
        wget -q -O "$_work/$_asset" "https://github.com/$UPSTREAM/releases/download/$_tag/$_asset" ||
            die "the download failed: https://github.com/$UPSTREAM/releases"
    fi
    # The checksum GitHub publishes with the asset, when it publishes one.
    _digest=$(printf '%s\n' "$_api" | awk -v n="\"name\": \"$_asset\"" \
        'index($0, n) {seen = 1; next} seen && /"digest": "sha256:/ {gsub(/.*"digest": "sha256:/, ""); gsub(/".*/, ""); print; exit}')
    if [ -n "$_digest" ] && command -v sha256sum >/dev/null 2>&1; then
        if printf '%s  %s\n' "$_digest" "$_work/$_asset" | sha256sum -c - >/dev/null 2>&1; then
            note "The checksum matches the one GitHub publishes."
        else
            die "the downloaded file does not match the checksum GitHub publishes for it."
        fi
    fi
    command -v tar >/dev/null 2>&1 || die "tar is needed to unpack the release."
    tar -xzf "$_work/$_asset" -C "$_work" || die "the release file could not be unpacked."
    HERE=$(find "$_work" -mindepth 1 -maxdepth 1 -type d -print | head -n 1)
    [ -n "$HERE" ] || die "the release file did not hold a folder."
    PROGRAM=$HERE/$PROG
    [ -f "$PROGRAM" ] || die "$PROG is missing from the release file."
    # Carry on here, with this script's own logic, over the files that were just unpacked.
    PAIRFREE_FETCHED=yes
}

# Will this run need PairFree's files? --help, --uninstall and --print-packages do not, so they are
# answered without downloading anything; the arguments are still untouched at this point.
NEED_PROGRAM=yes
for _arg in "$@"; do
    case $_arg in
        -h | --help | --uninstall | --print-packages) NEED_PROGRAM=no ;;
    esac
done
if [ "$NEED_PROGRAM" = yes ] && [ ! -f "$PROGRAM" ]; then
    fetch_release
fi

while [ $# -gt 0 ]; do
    case $1 in
        -h | --help)
            usage
            exit 0
            ;;
        -y | --yes) ASSUME_YES=yes ;;
        --no-deps) WITH_DEPS=no ;;
        --check) ACTION=check ;;
        --uninstall) ACTION=uninstall ;;
        --system) PREFIX=/usr/local ;;
        --prefix)
            shift
            [ $# -gt 0 ] || die "--prefix needs a folder"
            PREFIX=$1
            ;;
        --prefix=*) PREFIX=${1#--prefix=} ;;
        --print-packages)
            shift
            [ $# -gt 0 ] || die "--print-packages needs a list of library names"
            PRINT_LIST=$1
            ;;
        *) die "unknown option: $1 (try --help)" ;;
    esac
    shift
done

if [ -n "$PRINT_LIST" ]; then
    PM=$(detect_pm)
    map_sonames "$PRINT_LIST"
    if [ -n "$PKGS" ]; then
        printf '%s\n' "$PKGS"
    fi
    exit 0
fi

if [ -z "$PREFIX" ]; then
    [ -n "${HOME:-}" ] || die "--prefix is needed when HOME is not set"
    BINDIR=$HOME/.local/bin
    DATADIR=${XDG_DATA_HOME:-$HOME/.local/share}
else
    BINDIR=$PREFIX/bin
    DATADIR=$PREFIX/share
fi
APPDIR=$DATADIR/applications
ICONDIR=$DATADIR/icons/hicolor/256x256/apps

if [ "$ACTION" = uninstall ]; then
    do_uninstall
    exit 0
fi

[ -f "$PROGRAM" ] ||
    die "$PROG was not found next to this script ($HERE). Run this from the folder the release was unpacked into."
case $(uname -m) in
    x86_64 | amd64) ;;
    *)
        die "the Linux release is a 64-bit x86 program and this machine is $(uname -m). Build PairFree from source instead: docs/LINUX.md."
        ;;
esac

DISTRO=$(os_value PRETTY_NAME)
[ -n "$DISTRO" ] || DISTRO=$(os_value NAME)
[ -n "$DISTRO" ] || DISTRO="unknown distribution"
PM=$(detect_pm)
if [ -n "$PM" ]; then
    note "$DISTRO ($PM)"
else
    note "$DISTRO (no known package manager)"
fi

check_libraries
if [ -n "$MISSING_LIBS" ]; then
    warn "missing libraries: $MISSING_LIBS"
    if [ -n "$PM" ] && [ -n "$UNMAPPED" ]; then
        warn "no package name is known for:$UNMAPPED"
    fi
fi

if [ -n "$MISSING_LIBS" ] && [ "$ACTION" = install ] && [ "$WITH_DEPS" = yes ]; then
    if [ -z "$PKGS" ]; then
        warn "install the packages that provide these libraries yourself: $MISSING_LIBS"
    elif confirm "Install the missing packages with $PM ($PKGS)?"; then
        if ! install_missing_packages; then
            warn "the packages could not be installed."
            if [ "$PM" = apt-get ]; then
                warn "if the names were not found, try first: sudo apt-get update"
            fi
        fi
        check_libraries
        if [ -n "$MISSING_LIBS" ]; then
            warn "still missing after the install: $MISSING_LIBS"
        fi
    else
        note "Not installed. To do it later: sudo $(pm_command "$PKGS")"
    fi
fi

if [ "$ACTION" = check ]; then
    report_optional
    if [ -n "$MISSING_LIBS" ]; then
        exit 1
    fi
    note "All the libraries PairFree needs are there."
    exit 0
fi

report_optional

install_files

note ""
note "PairFree is installed:"
note "  program:    $BINDIR/$PROG"
note "  menu entry: $APPDIR/pairfree.desktop"
if [ -n "$ICON_FILE" ]; then
    note "  icon:       $ICON_FILE"
fi
note "Find it in the applications menu, or run: $PROG"
case ":$PATH:" in
    *":$BINDIR:"*) ;;
    *) note "To run it from a terminal: export PATH=\"$BINDIR:\$PATH\"" ;;
esac
if [ "${PAIRFREE_FETCHED:-}" = yes ]; then
    note "Remove it with: curl -fsSL $RAW_URL | sh -s -- --uninstall"
else
    note "Remove it with: $0 --uninstall"
fi
if [ -n "$MISSING_LIBS" ]; then
    warn "$PROG will not start until these libraries are installed: $MISSING_LIBS"
fi
