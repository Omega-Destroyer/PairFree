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
#   curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/v0.40.0/tools/install_linux.sh | sh
#
# The same installer, fetched from the upstream repository at the tag of a release: with no PairFree
# next to it (piped from curl, or the installer on its own) it downloads that release's tarball and
# its signature from GitHub's release files, and installs nothing unless the signature verifies
# against the release key of PairFree (the same key and the same signature format as the desktop
# apps' update check: ECDSA P-256 with SHA-256, 64 bytes, r then s; docs/DESKTOP.md section 6).
# It checks with openssl and refuses when the signature is missing or does not match. Without
# openssl it offers to install the package (same prompt and --yes as for libraries); it never skips the check.
#
# Packages are installed with apt-get (Debian, Ubuntu), dnf or yum (Fedora, RHEL), zypper (openSUSE)
# or pacman (Arch), through sudo after a prompt (or with --yes); any other distribution is told which
# libraries are missing and left to install them itself.
#
# Everything runs in main, at the end of the file, so a script cut short in a pipe runs nothing.

PROG=PairFree
UPSTREAM=Omega-Destroyer/PairFree
# The release this installer downloads when PairFree is not next to it (tools/test_package_linux.py
# keeps it equal to the app's version and to the tag in the one-liners of the README and docs/LINUX.md).
RELEASE_VERSION=0.40.0
# The release key's public half (UpdateKeyData.kt in desktop/shell carries the same two numbers; a test
# keeps them equal). PAIRFREE_TEST_KEY_X and PAIRFREE_TEST_KEY_Y replace it: for the tests' own key
# pair only, never set them to install anything.
KEY_X=34747ea98647fccd2f7c4506d8d7d05a41435558dbac98827e97510f77da1f08
KEY_Y=b3435533e730c6074811df97375fbc81679d77f311b6fad15edab10f71cf96bc
MARKER="PairFree's installer for Linux"

SELF=
HERE=
PROGRAM=
ACTION=install
WITH_DEPS=yes
ASSUME_YES=no
SYSTEM=no
PREFIX=
PRINT_LIST=
VERIFY_FILE=
ICON_FILE=
PM=
RUN=
LDD_OUT=
LDD_STATUS=0
LISTED=yes
MISSING_LIBS=
PKGS=
UNMAPPED=
FETCHED=no
UNINSTALLER=
BINDIR=
DATADIR=
APPDIR=
ICONDIR=
DOWNLOADER=
_work=
_tmp=

die() {
    printf 'install.sh: %s\n' "$*" >&2
    exit 1
}

# The temporary files this run made, removed however it ends.
cleanup() {
    if [ -n "${_work:-}" ]; then
        rm -rf "$_work" || true
    fi
    if [ -n "${_tmp:-}" ]; then
        rm -f "$_tmp" || true
    fi
}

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
  ./install.sh --verify FILE           check FILE against FILE.sig and the release key (for tests)

Missing libraries are installed with apt-get (Debian, Ubuntu), dnf or yum (Fedora, RHEL), zypper
(openSUSE) or pacman (Arch), run through sudo after you say yes (or at once with --yes). Other
distributions are told what is missing. The files go to bin/, share/applications and share/icons
under the prefix; sudo is used for them only when the folders are not yours to write.

Without PairFree beside it, the installer downloads that release's PairFree-<version>-linux-x86_64.tar.gz
and its .sig from GitHub's release files and installs nothing unless the signature verifies against
PairFree's release key. The one-liner, pinned to a release:

  curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/v0.40.0/tools/install_linux.sh | sh
EOF
}

os_value() {
    # One value from the os-release file, without sourcing it (it is not ours to execute).
    _osfile=${PAIRFREE_OS_RELEASE:-}
    if [ -z "$_osfile" ]; then
        if [ -r /etc/os-release ]; then
            _osfile=/etc/os-release
        elif [ -r /usr/lib/os-release ]; then
            _osfile=/usr/lib/os-release
        else
            return 0
        fi
    fi
    [ -r "$_osfile" ] || return 0
    sed -n "s/^$1=//p" "$_osfile" | head -n 1 | tr -d '"'
}

detect_pm() {
    # PAIRFREE_PM overrides (tests, odd systems); else the package manager the distribution itself
    # names first, then any of the known ones present.
    if [ -n "${PAIRFREE_PM:-}" ]; then
        printf '%s\n' "$PAIRFREE_PM"
        return 0
    fi
    _ids=" $(os_value ID) $(os_value ID_LIKE) "
    _candidates=
    case $_ids in
        *" debian "* | *" ubuntu "*) _candidates=apt-get ;;
        *" fedora "* | *" rhel "* | *" centos "* | *" rocky "* | *" almalinux "*) _candidates="dnf yum" ;;
        *" opensuse "* | *" suse "*) _candidates=zypper ;;
        *" arch "*) _candidates=pacman ;;
    esac
    for _pm in $_candidates apt-get dnf yum zypper pacman; do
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
        zypper)
            case $1 in
                bluez) echo libbluetooth3 ;;
                glib) echo libgio-2_0-0 ;;
                gtk4) echo libgtk-4-1 ;;
                pango) echo libpango-1_0-0 ;;
                cairo) echo libcairo2 ;;
                gstreamer) echo libgstreamer-1_0-0 ;;
                gst-base) echo libgstvideo-1_0-0 ;;
                vulkan) echo libvulkan1 ;;
                libstdc++) echo libstdc++6 ;;
                libgcc) echo libgcc_s1 ;;
            esac
            ;;
        pacman)
            case $1 in
                bluez) echo bluez-libs ;;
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
        zypper) zypper --non-interactive search --match-exact "$1" >/dev/null 2>&1 ;;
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
    if [ -n "${PAIRFREE_ANSWER:-}" ]; then
        # The tests answer the prompt this way; it only answers, it never skips a check.
        _answer=$PAIRFREE_ANSWER
    elif [ -t 0 ]; then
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
        apt-get) printf 'apt-get install -y %s' "$1" ;;
        dnf | yum) printf '%s install -y %s' "$PM" "$1" ;;
        zypper) printf 'zypper --non-interactive install %s' "$1" ;;
        pacman) printf 'pacman -S --noconfirm --needed %s' "$1" ;;
        *) return 1 ;;
    esac
}

check_libraries() {
    # Fills MISSING_LIBS (the missing libraries, and the libraries too old for the program as
    # "name(VERSION)"), PKGS (their packages) and UNMAPPED (the rest). LISTED is no when ldd could
    # not say (not installed, or not glibc's, as on musl).
    MISSING_LIBS=
    PKGS=
    UNMAPPED=
    LDD_STATUS=0
    LISTED=yes
    if ! command -v ldd >/dev/null 2>&1; then
        LISTED=no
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
    _libs=$(printf '%s\n' "$LDD_OUT" | sed -n 's/^[[:space:]]*\([^[:space:]]*\)[[:space:]]*=> not found.*/\1/p')
    # A library that is there but too old: "libstdc++.so.6: version `GLIBCXX_3.4.30' not found".
    _vers=$(printf '%s\n' "$LDD_OUT" | sed -n 's/^.*[ /]\([^ /:]*\): version .\([A-Za-z_]*[0-9.]*\). not found.*$/\1(\2)/p')
    if [ -z "$_libs" ] && [ -z "$_vers" ]; then
        if [ "$LDD_STATUS" -ne 0 ]; then
            LISTED=no
            warn "the libraries of $PROG could not be listed with ldd (this is not a glibc system, or ldd failed):"
            warn "$LDD_OUT"
        fi
        return 0
    fi
    MISSING_LIBS=$(printf '%s\n%s\n' "$_libs" "$_vers" | sed '/^$/d' | sort -u | tr '\n' ' ')
    MISSING_LIBS=${MISSING_LIBS% }
    map_sonames "$MISSING_LIBS"
}

map_sonames() {
    # $1: space-separated library names (a "(VERSION)" after a name is ignored); fills PKGS (their
    # packages) and UNMAPPED (the rest).
    PKGS=
    UNMAPPED=
    _pkgs=
    for _soname in $1; do
        _so=${_soname%%(*}
        _pkg=$(package_for "$(component_of "$_so")")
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
    if [ "$PM" = apt-get ]; then
        _cmd="DEBIAN_FRONTEND=noninteractive $_cmd"
    fi
    note "Installing with $PM (through sudo unless you are root): $PKGS"
    if [ "$(id -u)" -eq 0 ]; then
        sh -c "$_cmd"
    elif command -v sudo >/dev/null 2>&1; then
        sudo sh -c "$_cmd"
    else
        warn "root is needed and sudo is not here. Run it yourself later: $(pm_command "$PKGS")"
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
        zypper:tone) printf ' [sudo zypper install pulseaudio-utils]' ;;
        zypper:pactl) printf ' [sudo zypper install pulseaudio-utils]' ;;
        zypper:dialog) printf ' [sudo zypper install zenity]' ;;
        zypper:bluez) printf ' [sudo zypper install bluez]' ;;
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
        printf '  not found (optional): paplay, pw-play or aplay, for the tests'"'"' tones%s\n' "$(opt_hint tone)"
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

# Whether this user can create or write under DIR: DIR itself when it exists, else the nearest
# existing parent (mkdir -p needs that one).
writable_below() {
    _d=$1
    while [ ! -e "$_d" ]; do
        _up=$(dirname "$_d")
        if [ "$_up" = "$_d" ]; then
            break
        fi
        _d=$_up
    done
    [ -d "$_d" ] && [ -w "$_d" ] && [ -x "$_d" ]
}

# Sets RUN to sudo when one of the folders is not this user's to write and the user is not root;
# dies when sudo is needed and is not there.
choose_runner() {
    RUN=
    if [ "$(id -u)" -eq 0 ]; then
        return 0
    fi
    for _dir in "$@"; do
        if ! writable_below "$_dir"; then
            if command -v sudo >/dev/null 2>&1; then
                RUN=sudo
                note "$_dir is not yours to write: the files go through sudo."
                return 0
            fi
            die "cannot write to $_dir (no permission and no sudo). Use --prefix with a folder of yours."
        fi
    done
    return 0
}

as_root() {
    if [ -n "$RUN" ]; then
        sudo "$@"
    else
        "$@"
    fi
}

# A path as the text of a desktop entry's Exec key, in quotes: backslash, quote, backtick and $
# are escaped as the Desktop Entry Specification wants (the backslash twice, once more for the
# key's own string escaping), and % is doubled so it is not a field code.
exec_escape() {
    printf '%s' "$1" | sed -e 's/\\/\\\\\\\\/g' -e 's/"/\\"/g' -e 's/`/\\`/g' -e 's/\$/\\$/g' -e 's/%/%%/g'
}

install_files() {
    choose_runner "$BINDIR" "$APPDIR" "$ICONDIR"
    as_root mkdir -p "$BINDIR" "$APPDIR" "$ICONDIR" || die "cannot create the folders under $DATADIR"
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
    EXEC_PATH=$(exec_escape "$BINDIR/$PROG")
    export EXEC_PATH
    if [ -f "$HERE/pairfree.desktop" ]; then
        awk '
            BEGIN {done = 0; e = ENVIRON["EXEC_PATH"]}
            /^Exec=/ {print "Exec=\"" e "\""; done = 1; next}
            {print}
            END {if (!done) print "Exec=\"" e "\""}
        ' "$HERE/pairfree.desktop" > "$_tmp"
    else
        cat > "$_tmp" <<EOF
[Desktop Entry]
Type=Application
Name=PairFree
Comment=Settings for earbuds and headphones of many brands
Exec="$EXEC_PATH"
Icon=pairfree
Terminal=false
Categories=AudioVideo;Audio;Settings;
Keywords=earbuds;headphones;bluetooth;equalizer;noise cancelling;
EOF
    fi
    as_root install -m 644 "$_tmp" "$APPDIR/pairfree.desktop"
    rm -f "$_tmp"
    _tmp=
    # A copy of this installer beside the program, so that it can be removed again whatever the
    # prefix, without downloading anything.
    UNINSTALLER=
    _src=
    if [ -f "$HERE/install.sh" ]; then
        _src=$HERE/install.sh
    elif [ -f "$SELF" ] && grep -q "$MARKER" "$SELF" 2>/dev/null; then
        _src=$SELF
    fi
    if [ -n "$_src" ]; then
        as_root install -m 755 "$_src" "$BINDIR/pairfree-uninstall"
        UNINSTALLER=$BINDIR/pairfree-uninstall
    fi
    refresh_caches
}

refresh_caches() {
    if command -v update-desktop-database >/dev/null 2>&1; then
        update-desktop-database "$APPDIR" 2>/dev/null || true
    fi
    if command -v gtk-update-icon-cache >/dev/null 2>&1; then
        gtk-update-icon-cache -f -t "$DATADIR/icons/hicolor" 2>/dev/null || true
    fi
}

do_uninstall() {
    # Needs root when the files sit in folders this user cannot write (the folders that exist).
    RUN=
    if [ "$(id -u)" -ne 0 ]; then
        for _dir in "$BINDIR" "$APPDIR" "$ICONDIR"; do
            if [ -d "$_dir" ] && ! writable_below "$_dir"; then
                if command -v sudo >/dev/null 2>&1; then
                    RUN=sudo
                    note "$_dir is not yours to write: the files are removed through sudo."
                    break
                fi
                die "cannot remove the files under $DATADIR (no permission and no sudo)"
            fi
        done
    fi
    as_root rm -f "$BINDIR/$PROG" "$BINDIR/pairfree-uninstall" "$APPDIR/pairfree.desktop" "$ICONDIR/pairfree.png"
    as_root rmdir "$ICONDIR" "$DATADIR/icons/hicolor/256x256" "$DATADIR/icons/hicolor" 2>/dev/null || true
    refresh_caches
    note "PairFree is removed from $BINDIR. Your settings in ~/.config/pairfree are left alone."
}

# The release key as a DER public key file, made with openssl from the two coordinates.
write_public_key() {
    _x=${PAIRFREE_TEST_KEY_X:-$KEY_X}
    _y=${PAIRFREE_TEST_KEY_Y:-$KEY_Y}
    cat > "$1.conf" <<EOF
asn1=SEQUENCE:spki
[spki]
alg=SEQUENCE:alg
key=FORMAT:HEX,BITSTRING:04$_x$_y
[alg]
oid1=OID:id-ecPublicKey
oid2=OID:prime256v1
EOF
    openssl asn1parse -genconf "$1.conf" -noout -out "$1" >/dev/null 2>&1
}

ensure_openssl() {
    # The signature check needs openssl and is never skipped: when it is missing, offer to install
    # its package the way the missing libraries are installed; otherwise refuse with the command.
    command -v openssl >/dev/null 2>&1 && return 0
    [ -n "${PM:-}" ] || PM=$(detect_pm)
    warn "openssl is needed to check the release's signature and is not installed."
    if [ -z "$PM" ]; then
        warn "no known package manager here. Install the package that provides openssl (usually called openssl), then run this again."
        return 1
    fi
    _saved_pkgs=${PKGS:-}
    PKGS=openssl
    _line="sudo $(pm_command openssl)"
    if [ "$(id -u)" -eq 0 ]; then
        _line=$(pm_command openssl)
    fi
    if [ "$ASSUME_YES" != yes ] && [ -z "${PAIRFREE_ANSWER:-}" ] && [ ! -t 0 ] && ! (: </dev/tty) 2>/dev/null; then
        warn "nothing was installed, and this is not a terminal to ask on. Run: $_line   (then run this again, or add --yes to let the installer do it)"
        PKGS=$_saved_pkgs
        return 1
    fi
    if confirm "Install openssl with $PM? This runs $_line"; then
        install_missing_packages || true
    else
        warn "openssl was not installed. Run: $_line   (then run this again)"
    fi
    PKGS=$_saved_pkgs
    if command -v openssl >/dev/null 2>&1; then
        return 0
    fi
    warn "openssl is still not available, so the signature cannot be checked."
    return 1
}

# Checks FILE against FILE.sig (what tools/release_signing.py writes: 64 bytes, r then s, ECDSA
# P-256 over the SHA-256 of the file) and the release key. Returns 0 only when it verifies; says
# why on stderr otherwise. Never skipped: without openssl it offers to install it, else it fails.
verify_signature() {
    _file=$1
    _sig=$2
    ensure_openssl || return 1
    [ -f "$_sig" ] || {
        warn "the signature $_sig is missing."
        return 1
    }
    [ -f "$_file" ] || {
        warn "$_file is missing."
        return 1
    }
    _size=$(wc -c < "$_sig" | tr -d ' ')
    [ "$_size" = 64 ] || {
        warn "the signature is $_size bytes, not 64."
        return 1
    }
    _vdir=$(mktemp -d) || return 1
    _hex=$(od -An -v -tx1 "$_sig" | tr -d ' \n')
    _r=$(printf '%s' "$_hex" | cut -c1-64)
    _s=$(printf '%s' "$_hex" | cut -c65-128)
    cat > "$_vdir/sig.conf" <<EOF
asn1=SEQUENCE:rs
[rs]
r=INTEGER:0x$_r
s=INTEGER:0x$_s
EOF
    if ! openssl asn1parse -genconf "$_vdir/sig.conf" -noout -out "$_vdir/sig.der" >/dev/null 2>&1 ||
        ! write_public_key "$_vdir/key.der"; then
        rm -rf "$_vdir"
        warn "the signature or the key could not be read."
        return 1
    fi
    if openssl dgst -sha256 -verify "$_vdir/key.der" -keyform DER -signature "$_vdir/sig.der" "$_file" >/dev/null 2>&1; then
        rm -rf "$_vdir"
        return 0
    fi
    rm -rf "$_vdir"
    warn "the signature does not match the file."
    return 1
}

download() {
    # download URL FILE; HTTPS only.
    if [ "$DOWNLOADER" = curl ]; then
        curl -fsSL --proto '=https' --tlsv1.2 -o "$2" "$1"
    else
        wget -q --https-only -O "$2" "$1"
    fi
}

fetch_release() {
    # No PairFree here (a script piped from curl, or the installer on its own): download this
    # version's tarball and its signature from the upstream repository's release files, install
    # nothing unless the signature verifies, and carry on over the files that were unpacked.
    if command -v curl >/dev/null 2>&1; then
        DOWNLOADER=curl
    elif command -v wget >/dev/null 2>&1; then
        DOWNLOADER=wget
    else
        die "PairFree is not here and neither curl nor wget is. Download PairFree-<version>-linux-x86_64.tar.gz from https://github.com/$UPSTREAM/releases and run the install.sh it holds."
    fi
    command -v tar >/dev/null 2>&1 || die "tar is needed to unpack the release."
    ensure_openssl || die "the release's signature cannot be checked without openssl, so nothing was downloaded or installed."
    _asset=PairFree-$RELEASE_VERSION-linux-x86_64.tar.gz
    _base=https://github.com/$UPSTREAM/releases/download/v$RELEASE_VERSION
    note "PairFree is not next to this script; fetching release v$RELEASE_VERSION from https://github.com/$UPSTREAM/releases"
    _work=$(mktemp -d) || die "no temporary folder could be created."
    note "Downloading $_asset"
    if ! download "$_base/$_asset" "$_work/$_asset"; then
        die "the download failed: $_base/$_asset"
    fi
    note "Downloading $_asset.sig"
    if ! download "$_base/$_asset.sig" "$_work/$_asset.sig"; then
        die "the release has no signature file ($_asset.sig could not be downloaded), so nothing was installed."
    fi
    if ! verify_signature "$_work/$_asset" "$_work/$_asset.sig"; then
        die "the signature of $_asset could not be verified against PairFree's release key, so nothing was installed."
    fi
    note "The signature matches PairFree's release key."
    mkdir "$_work/unpacked" || die "no temporary folder could be created."
    tar -xzf "$_work/$_asset" -C "$_work/unpacked" || die "the release file could not be unpacked."
    HERE=$(find "$_work/unpacked" -mindepth 1 -maxdepth 1 -type d -print | head -n 1)
    [ -n "$HERE" ] || die "the release file did not hold a folder."
    PROGRAM=$HERE/$PROG
    [ -f "$PROGRAM" ] || die "$PROG is missing from the release file."
    FETCHED=yes
}

# Where this script is, when it is a file of its own (not a script piped into sh, whose $0 is only
# the shell's name); then HERE, and PROGRAM when PairFree is there. A file called PairFree in the
# current directory means nothing to a piped script.
locate_here() {
    HERE=
    PROGRAM=
    if [ -f "$SELF" ] && [ -r "$SELF" ] && grep -q "$MARKER" "$SELF" 2>/dev/null; then
        _dir=$(dirname "$SELF")
        HERE=$(CDPATH= cd "$_dir" && pwd) || HERE=
    fi
    if [ -n "$HERE" ] && [ -f "$HERE/$PROG" ]; then
        PROGRAM=$HERE/$PROG
    fi
}

set_prefix() {
    # The uninstaller copy beside the program knows its own prefix.
    case $(basename "$SELF") in
        pairfree-uninstall)
            if [ -z "$PREFIX" ] && [ "$SYSTEM" = no ] && [ -n "$HERE" ]; then
                case $HERE in
                    */bin)
                        if [ "$HERE" != "${HOME:-/nonexistent}/.local/bin" ]; then
                            PREFIX=${HERE%/bin}
                        fi
                        ;;
                esac
            fi
            ;;
    esac
    if [ -z "$PREFIX" ]; then
        [ -n "${HOME:-}" ] || die "--prefix is needed when HOME is not set"
        BINDIR=$HOME/.local/bin
        DATADIR=${XDG_DATA_HOME:-$HOME/.local/share}
    else
        BINDIR=$PREFIX/bin
        DATADIR=$PREFIX/share
    fi
    case $BINDIR$DATADIR in
        *"
"*) die "a folder name with a line break in it cannot be used." ;;
    esac
    APPDIR=$DATADIR/applications
    ICONDIR=$DATADIR/icons/hicolor/256x256/apps
}

main() {
    set -eu
    SELF=$0
    trap cleanup EXIT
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
            --system)
                SYSTEM=yes
                PREFIX=/usr/local
                ;;
            --prefix)
                shift
                [ $# -gt 0 ] || die "--prefix needs a folder"
                PREFIX=$1
                SYSTEM=no
                ;;
            --prefix=*)
                PREFIX=${1#--prefix=}
                SYSTEM=no
                ;;
            --print-packages)
                shift
                [ $# -gt 0 ] || die "--print-packages needs a list of library names"
                PRINT_LIST=$1
                ;;
            --verify)
                shift
                [ $# -gt 0 ] || die "--verify needs a file"
                VERIFY_FILE=$1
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
    if [ -n "$VERIFY_FILE" ]; then
        if verify_signature "$VERIFY_FILE" "$VERIFY_FILE.sig"; then
            note "The signature matches PairFree's release key."
            exit 0
        fi
        exit 1
    fi

    locate_here
    set_prefix

    if [ "$ACTION" = uninstall ]; then
        do_uninstall
        exit 0
    fi

    if [ -z "$PROGRAM" ]; then
        if [ "$ACTION" = check ]; then
            die "--check looks at the program of an unpacked release and none is next to this script; nothing was downloaded. Unpack PairFree-<version>-linux-x86_64.tar.gz and run its install.sh --check."
        fi
        fetch_release
    fi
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

    if [ "$ACTION" = install ] && [ "$WITH_DEPS" = no ]; then
        note "Libraries not checked (--no-deps)."
    else
        check_libraries
        if [ -n "$MISSING_LIBS" ]; then
            warn "missing libraries: $MISSING_LIBS"
            if [ -n "$PM" ] && [ -n "$UNMAPPED" ]; then
                warn "no package name is known for:$UNMAPPED"
            fi
        fi
    fi

    if [ -n "$MISSING_LIBS" ] && [ "$ACTION" = install ]; then
        if [ -z "$PKGS" ]; then
            warn "install the packages that provide these libraries yourself: $MISSING_LIBS"
        elif confirm "Install the missing packages with $PM ($PKGS)? This runs sudo $(pm_command "$PKGS")"; then
            _installed=yes
            install_missing_packages || _installed=no
            check_libraries
            # zypper exits with 106 after a successful install when it skipped a repository.
            if [ "$_installed" = no ] && [ -n "$MISSING_LIBS" ]; then
                warn "the packages could not be installed."
                if [ "$PM" = apt-get ]; then
                    warn "if the names were not found, try first: sudo apt-get update"
                fi
            fi
            if [ -n "$MISSING_LIBS" ]; then
                warn "still missing after the install: $MISSING_LIBS"
            fi
        else
            note "Not installed. To do it later: sudo $(pm_command "$PKGS")"
        fi
    fi

    if [ "$ACTION" = check ]; then
        report_optional
        if [ "$LISTED" = no ]; then
            note "The libraries could not be checked on this system (see above)."
            exit 2
        fi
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
    if [ -n "$UNINSTALLER" ]; then
        note "Remove it with: $UNINSTALLER --uninstall"
    fi
    _again=
    if [ "$SYSTEM" = yes ]; then
        _again=" --system"
    elif [ -n "$PREFIX" ]; then
        _again=" --prefix $PREFIX"
    fi
    if [ "$FETCHED" = no ] && [ -f "$SELF" ]; then
        note "Or: sh $SELF --uninstall$_again"
    elif [ -z "$UNINSTALLER" ]; then
        note "Remove it by running this installer again with: --uninstall$_again"
    fi
    if [ -n "$MISSING_LIBS" ]; then
        warn "$PROG will not start until these libraries are installed: $MISSING_LIBS"
    fi
}

main "$@"
