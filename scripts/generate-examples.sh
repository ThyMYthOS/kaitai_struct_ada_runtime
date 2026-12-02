#!/bin/sh
# Regenerate the parsers under examples/ from their descriptions.
#
#   scripts/generate-examples.sh [--check]
#
# For every examples/<name>/<name>.ksy the compiler written for this
# repository (see scripts/build-compiler.sh) writes <name>.ads and
# <name>.adb next to it, and gnatformat formats them with the settings of
# kaitai_style.gpr.  With --check the committed files are restored afterwards
# and the script fails if they differ from freshly generated ones.
#
# KSC names the compiler launcher; by default it is the one that
# scripts/build-compiler.sh builds in $KSC_DIR.
set -eu

# Examples that are written by hand are listed here and left alone.  None is
# at the moment.  A file examples/<name>/options holds options for the
# compiler, for example --read-write.
HANDWRITTEN=""

here=$(cd "$(dirname "$0")/.." && pwd)
KSC_DIR=${KSC_DIR:-$HOME/.cache/kaitai_struct_compiler}
KSC=${KSC:-$KSC_DIR/jvm/target/universal/stage/bin/kaitai-struct-compiler}
check=no
[ "${1:-}" = "--check" ] && check=yes

[ -x "$KSC" ] || { echo "no compiler at $KSC; run scripts/build-compiler.sh" >&2; exit 1; }

cd "$here"

backup=
if [ "$check" = yes ]; then
   backup=$(mktemp -d)
   trap 'rm -rf "$backup"' EXIT
   for ksy in examples/*/*.ksy; do
      name=$(basename "$ksy" .ksy)
      dir=$(dirname "$ksy")
      case " $HANDWRITTEN " in *" $name "*) continue ;; esac
      mkdir -p "$backup/$name"
      for ext in ads adb; do
         [ -f "$dir/$name.$ext" ] && cp "$dir/$name.$ext" "$backup/$name/$name.$ext"
         [ -f "$dir/$name-deferred.$ext" ] && cp "$dir/$name-deferred.$ext" "$backup/$name/$name-deferred.$ext"
      done
   done
fi

files=""
for ksy in examples/*/*.ksy; do
   name=$(basename "$ksy" .ksy)
   dir=$(dirname "$ksy")
   case " $HANDWRITTEN " in *" $name "*) continue ;; esac
   # The compiler also writes the files of the descriptions that this one
   # imports; those belong to examples of their own
   tmp=$(mktemp -d)
   opts=""
   [ -f "$dir/options" ] && opts=$(cat "$dir/options")
   # shellcheck disable=SC2086
   "$KSC" -t ada $opts --outdir "$tmp" "$ksy" 2>&1 | grep -v '^Picked up' || true
   cp "$tmp/$name.ads" "$tmp/$name.adb" "$dir/"
   files="$files $dir/$name.ads $dir/$name.adb"
   # types that contain each other through imports have a child package Deferred
   for ext in ads adb; do
      if [ -f "$tmp/$name-deferred.$ext" ]; then
         cp "$tmp/$name-deferred.$ext" "$dir/"
         files="$files $dir/$name-deferred.$ext"
      fi
   done
   rm -rf "$tmp"
done

# The formatting settings come from the project, which lists the examples
alr exec -- gnatformat -P tests/kaitai_struct_tests.gpr --no-subprojects $files

status=0
if [ "$check" = yes ]; then
   for ksy in examples/*/*.ksy; do
      name=$(basename "$ksy" .ksy)
      dir=$(dirname "$ksy")
      case " $HANDWRITTEN " in *" $name "*) continue ;; esac
      for stem in "$name" "$name-deferred"; do
         for ext in ads adb; do
            [ -f "$dir/$stem.$ext" ] || [ -f "$backup/$name/$stem.$ext" ] || continue
            if ! cmp -s "$dir/$stem.$ext" "$backup/$name/$stem.$ext"; then
               echo "$dir/$stem.$ext is not what the compiler generates" >&2
               status=1
            fi
            # restore what was committed
            if [ -f "$backup/$name/$stem.$ext" ]; then
               cp "$backup/$name/$stem.$ext" "$dir/$stem.$ext"
            fi
         done
      done
   done
   [ "$status" = 0 ] && echo "examples are up to date"
fi
exit $status
