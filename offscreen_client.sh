#!/bin/sh
# Launches a dev client that never shows a window or takes focus. See TESTING_GUIDELINES.md.
# Usage: sh offscreen_client.sh <loader module> [additional Gradle arguments]
# Set JAVA_HOME to the project's Java version before running it.
# Set DRIPPY_TEST_RUN_DIR to a folder name in the project root to run a separate game instance instead of the default one
# (fabric/run_client for Fabric, run_client for (Neo)Forge).

if [ "$#" -lt 1 ]; then
    echo "Usage: sh offscreen_client.sh <loader module> [additional Gradle arguments]" >&2
    exit 2
fi
LOADER="$1"
shift
cd "$(dirname "$0")" || exit 1

# Config overrides for the run, restored when the script exits:
# - (Neo)Forge opens its early loading window before any mod code runs, so only its FML config can keep it closed.
#   That also keeps Drippy's own early loading window (earlywindow module) closed, because it replaces the one of NeoForge.
# - The game's master volume is 0, so test clients stay silent.
# - FancyMenu's "Welcome to FancyMenu!" window stays closed. It blocks all other input, and closing it opens the FancyMenu docs
#   in the browser of the user. FancyMenu builds without their own off-screen mode would open it in a fresh game instance.
# Fabric has its own game directory in its module folder, (Neo)Forge uses the one in the project root
DEFAULT_RUN_DIR="run_client"
if [ "$LOADER" = "fabric" ]; then
    DEFAULT_RUN_DIR="fabric/run_client"
fi
RUN_DIR="${DRIPPY_TEST_RUN_DIR:-$DEFAULT_RUN_DIR}"
FML_CONFIG="$RUN_DIR/config/fml.toml"
GAME_OPTIONS="$RUN_DIR/options.txt"
FANCYMENU_OPTIONS="$RUN_DIR/config/fancymenu/options.txt"
# FancyMenu's config format ignores values that come before the first section header, so a new file has to start with one
FANCYMENU_OPTIONS_SECTION="##[tutorial]"
CLIENT_LOCK="$RUN_DIR/.offscreen-client.lock"
HOLDS_CLIENT_LOCK=false

set_config_line() {
    # Replaces the line of the given key (or appends it), keeping the rest of the file untouched.
    # Keys end with a space, "=" or ":", which covers TOML, the game's options.txt and FancyMenu's options.
    # A file that doesn't exist yet starts with the optional fourth argument (a section header).
    mkdir -p "$(dirname "$1")"
    if [ -f "$1" ] && grep -q "^$2[ =:]" "$1"; then
        awk -v key="$2" -v line="$3" 'index($0, key) == 1 && substr($0, length(key) + 1, 1) ~ /[ =:]/ { print line; next } { print }' "$1" > "$1.offscreen-tmp" && mv "$1.offscreen-tmp" "$1"
    else
        if [ ! -f "$1" ] && [ -n "$4" ]; then
            echo "$4" >> "$1"
        fi
        echo "$3" >> "$1"
    fi
}

acquire_client_lock() {
    # Two clients in the same game directory would overwrite each other's config backups and game files, so they run one at a time.
    # The lock is a directory holding a subdirectory named after the owning script's PID, so a killed run's lock can be taken over.
    mkdir -p "$RUN_DIR"
    while ! mkdir "$CLIENT_LOCK" 2>/dev/null; do
        holder="$(ls "$CLIENT_LOCK" 2>/dev/null)"
        if [ -n "$holder" ] && ! kill -0 "$holder" 2>/dev/null; then
            rmdir "$CLIENT_LOCK/$holder" "$CLIENT_LOCK" 2>/dev/null
            continue
        fi
        echo "Waiting for the off-screen client of process ${holder:-?} to finish.."
        sleep 5
    done
    mkdir "$CLIENT_LOCK/$$"
    HOLDS_CLIENT_LOCK=true
}

release_client_lock() {
    if [ "$HOLDS_CLIENT_LOCK" = true ]; then
        rmdir "$CLIENT_LOCK/$$" "$CLIENT_LOCK" 2>/dev/null
    fi
}

override_config() {
    # A backup left behind by a killed run still holds the original file
    if [ -f "$1.offscreen-backup" ]; then
        mv "$1.offscreen-backup" "$1"
    fi
    if [ -f "$1" ]; then
        cp "$1" "$1.offscreen-backup"
    fi
    set_config_line "$1" "$2" "$3" "$4"
}

restore_config() {
    if [ -f "$1.offscreen-backup" ]; then
        mv "$1.offscreen-backup" "$1"
    else
        # The file didn't exist before, so it gets the value the game or mod would have created it with
        set_config_line "$1" "$2" "$3" "$4"
    fi
}

restore_all() {
    # Only a run that holds the lock changed the files, so a run that never got the lock must not touch them
    if [ "$HOLDS_CLIENT_LOCK" != true ]; then
        return
    fi
    restore_config "$GAME_OPTIONS" soundCategory_master "soundCategory_master:1.0"
    restore_config "$FANCYMENU_OPTIONS" "B:show_welcome_screen" "B:show_welcome_screen = 'true';" "$FANCYMENU_OPTIONS_SECTION"
    if [ "$LOADER" != "fabric" ]; then
        restore_config "$FML_CONFIG" earlyWindowControl "earlyWindowControl = true"
    fi
    release_client_lock
}

# ForgeGradle names the client run task "Client"
CLIENT_TASK="runClient"
if [ "$LOADER" = "forge" ]; then
    CLIENT_TASK="Client"
fi

# Compiles before taking the client lock, so a run that has to wait is ready to launch once it gets the lock
sh gradlew ":$LOADER:classes" "$@" || exit 1

trap restore_all EXIT
trap 'exit 130' INT TERM
acquire_client_lock
override_config "$GAME_OPTIONS" soundCategory_master "soundCategory_master:0.0"
override_config "$FANCYMENU_OPTIONS" "B:show_welcome_screen" "B:show_welcome_screen = 'false';" "$FANCYMENU_OPTIONS_SECTION"
if [ "$LOADER" != "fabric" ]; then
    override_config "$FML_CONFIG" earlyWindowControl "earlyWindowControl = false"
fi

# The loader build scripts read the game directory of the client run from this property.
# FANCYMENU_TEST_OFFSCREEN switches on the off-screen mode of FancyMenu builds that have one, which also keeps FancyMenu from opening links.
DRIPPY_TEST_OFFSCREEN=true FANCYMENU_TEST_OFFSCREEN=true sh gradlew ":$LOADER:$CLIENT_TASK" "-Pdrippy_client_run_dir=$RUN_DIR" "$@"
