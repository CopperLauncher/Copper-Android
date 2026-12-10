#!/usr/bin/env bash
# Applies every patches/<submodule>-*.patch to its submodule. Safe to run repeatedly.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
for patch in "$root"/patches/*.patch; do
    [ -e "$patch" ] || continue
    name="$(basename "$patch")"
    submodule="${name%%-*}"
    dir="$root/$submodule"
    if [ ! -d "$dir" ]; then
        echo "skip $name: no submodule directory $submodule" >&2
        continue
    fi
    if git -C "$dir" apply --check -R "$patch" >/dev/null 2>&1; then
        echo "already applied: $name"
    else
        git -C "$dir" apply "$patch"
        echo "applied: $name"
    fi
done
