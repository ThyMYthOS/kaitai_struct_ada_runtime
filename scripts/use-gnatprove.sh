#!/bin/bash
# Put another GNATprove than the pinned one of scripts/install-toolchain.sh
# in front of it, to prove with a second version.
#
#   scripts/use-gnatprove.sh VERSION
#
# The release comes from the Alire index and goes to
# ~/.local/share/gnatprove-VERSION; it is fetched only if it is not there.
# In GitHub Actions the script adds its bin directory to the path of the
# steps that follow.  Elsewhere it prints the directory, to be put first in
# PATH:
#
#   PATH="$(scripts/use-gnatprove.sh 16.2.0):$PATH" scripts/check.sh prove
#
# The object directories hold results of the version that made them: remove
# obj/ and tests/obj/ (or prove in a fresh checkout) when changing versions.
set -euo pipefail

[ $# -eq 1 ] || { echo "usage: $0 VERSION" >&2; exit 2; }
version=$1
export PATH="$HOME/.local/bin:$HOME/.alire/bin:$PATH"
dir=$HOME/.local/share/gnatprove-$version

if [ ! -x "$dir/bin/gnatprove" ]; then
   tmp=$(mktemp -d)
   (cd "$tmp" && alr -n get "gnatprove=$version" >&2)
   mkdir -p "$(dirname "$dir")"
   rm -rf "$dir"
   mv "$tmp"/gnatprove_* "$dir"
   rmdir "$tmp"
fi

# The first line is "FSF VERSION"
found=$("$dir/bin/gnatprove" --version | head -n 1) || true
case "$found" in
   *"$version"*) ;;
   *) echo "$dir/bin/gnatprove is \"$found\", not version $version" >&2; exit 1 ;;
esac

if [ -n "${GITHUB_PATH:-}" ]; then
   echo "$dir/bin" >>"$GITHUB_PATH"
else
   echo "$dir/bin"
fi
