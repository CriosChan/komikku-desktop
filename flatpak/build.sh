#!/usr/bin/env bash
# Builds a Flatpak bundle (build/flatpak/komikku-desktop-<arch>.flatpak) from the Compose distributable
# (app + jlinked Java runtime). Only needs `flatpak` and the GNOME runtime, no flatpak-builder nor SDK:
#
#   flatpak install --user flathub org.gnome.Platform//51
#   flatpak/build.sh                 # builds, then: flatpak install --user build/flatpak/komikku-desktop-*.flatpak
#   flatpak/build.sh --install       # builds and installs for the current user
#   flatpak/build.sh --skip-gradle   # reuses the last distributable
#
# The bundle is built for the machine's architecture (x86_64 or aarch64), like the other packages.
set -euo pipefail

APP_ID=app.komikku.KomikkuDesktop
RUNTIME=org.gnome.Platform
RUNTIME_VERSION=${RUNTIME_VERSION:-51}

ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT=$ROOT/build/flatpak
ARCH=$(flatpak --default-arch)
DIST=$ROOT/build/komikku/app/compose/binaries/main-release/app/komikku-desktop

skip_gradle=false
install=false
for arg in "$@"; do
    case $arg in
        --skip-gradle) skip_gradle=true ;;
        --install) install=true ;;
        *) echo "Option inconnue : $arg" >&2; exit 2 ;;
    esac
done

if ! flatpak info "$RUNTIME//$RUNTIME_VERSION" >/dev/null 2>&1; then
    echo "Runtime manquant : flatpak install --user flathub $RUNTIME//$RUNTIME_VERSION" >&2
    exit 1
fi

$skip_gradle || "$ROOT/gradlew" -p "$ROOT" :komikku-app:createReleaseDistributable
[ -x "$DIST/bin/komikku-desktop" ] || { echo "Distribution introuvable : $DIST" >&2; exit 1; }

rm -rf "$OUT/app-dir" "$OUT/repo"
mkdir -p "$OUT"
# The runtime doubles as SDK: nothing is compiled inside the sandbox.
flatpak build-init "$OUT/app-dir" "$APP_ID" "$RUNTIME" "$RUNTIME" "$RUNTIME_VERSION"

files=$OUT/app-dir/files
mkdir -p "$files/lib" "$files/bin"
cp -a "$DIST" "$files/lib/komikku-desktop"
install -Dm755 "$ROOT/flatpak/komikku-desktop.sh" "$files/bin/komikku-desktop"
install -Dm644 "$ROOT/flatpak/$APP_ID.desktop" "$files/share/applications/$APP_ID.desktop"
install -Dm644 "$ROOT/flatpak/$APP_ID.metainfo.xml" "$files/share/metainfo/$APP_ID.metainfo.xml"
install -Dm644 "$ROOT/translation/app/desktop-resources/icon.png" "$files/share/icons/hicolor/128x128/apps/$APP_ID.png"

# Gamepads (/dev/input): --device=input only exists since flatpak 1.15.6, older ones need --device=all.
if printf '%s\n' 1.15.6 "$(flatpak --version | awk '{print $2}')" | sort -V -C; then
    input_device=input
else
    input_device=all
fi

# - x11: AWT has no native Wayland backend yet (runs through XWayland).
# - dri: GPU rendering of Skia.
# - xdg-download / xdg-documents: backups, exports and the file dialogs.
flatpak build-finish "$OUT/app-dir" \
    --command=komikku-desktop \
    --share=network \
    --share=ipc \
    --socket=x11 \
    --device=dri \
    --device="$input_device" \
    --filesystem=xdg-download \
    --filesystem=xdg-documents \
    --env=JDK_JAVA_OPTIONS=-Djava.util.prefs.userRoot=/var/config/java

flatpak build-export --arch="$ARCH" "$OUT/repo" "$OUT/app-dir"
bundle=$OUT/komikku-desktop-$ARCH.flatpak
flatpak build-bundle --arch="$ARCH" --runtime-repo=https://dl.flathub.org/repo/flathub.flatpakrepo \
    "$OUT/repo" "$bundle" "$APP_ID"
echo "Bundle : $bundle ($(du -h "$bundle" | cut -f1))"

if $install; then
    flatpak install --user --noninteractive --reinstall "$bundle"
    echo "Lancer : flatpak run $APP_ID"
fi
