#!/bin/sh
# Launcher of the Flatpak. gamescope (Steam Deck / Steam Frame) is not a reparenting window manager: without this,
# Java AWT gets the window size/position wrong or draws a grey window. On a regular desktop nothing changes.
if [ -n "$GAMESCOPE_WAYLAND_DISPLAY" ] || [ "$SteamDeck" = 1 ] || [ "$SteamGamepadUI" = 1 ]; then
    export _JAVA_AWT_WM_NONREPARENTING=1
fi
exec /app/lib/komikku-desktop/bin/komikku-desktop "$@"
