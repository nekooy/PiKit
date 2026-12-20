#!/data/data/pi.kit.mob/files/usr/bin/sh
# PiKit's own settings command, for the in-app agent and the terminal.
#
# The agent may change a setting when the user explicitly asks it to. This is the
# one supported way: `set` writes an atomic request file into the app's private files
# directory (which the agent's shell can reach because it is this app's UID), and the
# host's SettingsRequestWatcher claims it and applies it through SettingsStore --
# validating against SettingsCommand's closed allow-list -- so every page updates
# immediately and the change survives a restart.
#
# get/list read `files/pikit-settings.values`, a derived snapshot the store rewrites
# on every publish; this script never writes it and never touches SharedPreferences.
#
# The paths and format are literal because the runtime is relocated to this app id at
# build time and this file is listed in prefix_patch.NEVER_REWRITE.
#
# Usage:
#   pikit-settings list
#   pikit-settings get <name>
#   pikit-settings set <name> <value>

PREFIX=${PREFIX:-/data/data/pi.kit.mob/files/usr}
FILES_DIR=${TERMUX_APP__FILES_DIR:-/data/data/pi.kit.mob/files}
PATH="$PREFIX/bin:$PATH"
SNAPSHOT="$FILES_DIR/pikit-settings.values"
REQUEST="$FILES_DIR/pikit-settings.request"
REQUEST_TMP="$FILES_DIR/.pikit-settings.request.tmp"
export PREFIX FILES_DIR PATH

names() {
    echo "theme accent font_size language launcher_icon chat_web_access_default show_avatars show_history_time show_message_time chat_title_enabled expand_thinking_while_streaming open_new_on_launch"
}

allowed_values() {
    case "$1" in
        theme) echo "system light dark" ;;
        accent) echo "blue indigo teal green amber red pink purple" ;;
        font_size) echo "xxs xs s m l xl xxl" ;;
        language) echo "en zh ja" ;;
        launcher_icon) echo "light dark" ;;
        chat_web_access_default) echo "off on last" ;;
        show_avatars | show_history_time | show_message_time | chat_title_enabled | expand_thinking_while_streaming | open_new_on_launch)
            echo "true false"
            ;;
        *) return 1 ;;
    esac
}

# Prints the current value for one name from the derived snapshot. The while loop
# reads the file rather than parsing JSON or the XML preference store: this is a
# name=value projection the app owns, not a format this script should know.
read_value() {
    _rv_key=$1
    [ -r "$SNAPSHOT" ] || return 1
    _rv_found=1
    while IFS='=' read -r _rv_k _rv_v; do
        if [ "$_rv_k" = "$_rv_key" ]; then
            printf '%s\n' "$_rv_v"
            _rv_found=0
        fi
    done < "$SNAPSHOT"
    return "$_rv_found"
}

usage() {
    echo "Usage: pikit-settings list"
    echo "       pikit-settings get <name>"
    echo "       pikit-settings set <name> <value>"
    echo "Changeable settings and their accepted values:"
    for _usage_name in $(names); do
        printf '  %-32s %s\n' "$_usage_name" "$(allowed_values "$_usage_name")"
    done
}

case "${1:-}" in
    list)
        if [ "$#" -ne 1 ]; then usage; exit 2; fi
        if [ ! -r "$SNAPSHOT" ]; then
            echo "error: $SNAPSHOT is missing; open PiKit once so it writes the snapshot." >&2
            exit 1
        fi
        for _list_name in $(names); do
            _list_value=$(read_value "$_list_name" 2>/dev/null || printf '?')
            printf '%-32s = %-8s (%s)\n' "$_list_name" "$_list_value" "$(allowed_values "$_list_name")"
        done
        ;;
    get)
        if [ "$#" -ne 2 ]; then usage; exit 2; fi
        _get_name=$2
        _get_allowed=$(allowed_values "$_get_name") || {
            echo "error: unknown setting '$_get_name' (run pikit-settings list)" >&2
            exit 2
        }
        if ! _get_value=$(read_value "$_get_name"); then
            echo "error: cannot read $SNAPSHOT; open PiKit once so it writes the snapshot." >&2
            exit 1
        fi
        printf '%s\n' "$_get_value"
        ;;
    set)
        if [ "$#" -ne 3 ]; then usage; exit 2; fi
        _set_name=$2
        _set_value=$3
        _set_allowed=$(allowed_values "$_set_name") || {
            echo "error: unknown setting '$_set_name' (run pikit-settings list)" >&2
            exit 2
        }
        _set_ok=0
        for _set_candidate in $_set_allowed; do
            if [ "$_set_candidate" = "$_set_value" ]; then _set_ok=1; fi
        done
        if [ "$_set_ok" -ne 1 ]; then
            echo "error: invalid value '$_set_value' for $_set_name (allowed: $_set_allowed)" >&2
            exit 2
        fi
        if ! _set_before=$(read_value "$_set_name"); then
            echo "error: cannot read $SNAPSHOT; open PiKit once so it writes the snapshot." >&2
            exit 1
        fi
        if [ "$_set_before" = "$_set_value" ]; then
            printf 'ok: %s = %s\n' "$_set_name" "$_set_value"
            exit 0
        fi
        if ! printf 'name=%s\nvalue=%s\n' "$_set_name" "$_set_value" > "$REQUEST_TMP"; then
            echo "error: cannot write $REQUEST_TMP" >&2
            exit 1
        fi
        if ! "$PREFIX/bin/mv" -f "$REQUEST_TMP" "$REQUEST"; then
            echo "error: cannot submit the request file $REQUEST" >&2
            exit 1
        fi
        # The app's watcher polls this file and applies the change through
        # SettingsStore, which rewrites the snapshot; watch that move for confirmation.
        # There is no broadcast result to wait on and the request may be consumed a
        # frame after the rename.
        _set_tries=0
        _set_confirmed=0
        while [ "$_set_tries" -lt 30 ]; do
            _set_current=$(read_value "$_set_name" 2>/dev/null || true)
            if [ "$_set_current" = "$_set_value" ]; then
                _set_confirmed=1
                break
            fi
            sleep 0.1
            _set_tries=$((_set_tries + 1))
        done
        if [ "$_set_confirmed" -eq 1 ]; then
            printf 'ok: %s = %s\n' "$_set_name" "$_set_value"
            exit 0
        fi
        echo "error: PiKit did not apply $_set_name = $_set_value within 3 seconds." >&2
        echo "Is the PiKit app running? The change is made by the app process." >&2
        exit 1
        ;;
    *)
        usage
        exit 2
        ;;
esac
