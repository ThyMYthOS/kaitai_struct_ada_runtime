#!/bin/sh
# Make the files that are attached to a release.
#
#   scripts/package-release.sh VERSION OUT_DIR
#
# VERSION is the version of the release and must be the version of alire.toml
# in the commit that is checked out.  Three files are written to OUT_DIR:
#
#   kaitai-struct-compiler-ada-VERSION.zip
#       The Kaitai Struct compiler with the Ada backend, as scripts/build-compiler.sh
#       builds it: bin/kaitai-struct-compiler and the jars it needs.  It runs
#       on any system with Java.  The archive has the licence of the compiler
#       and a file that names the commit of the upstream compiler and the
#       commit of this repository that holds the changes.
#   kaitai_struct-VERSION.tgz
#       The crate: the files of the commit, as git has them.
#   kaitai_struct-VERSION.toml
#       The manifest of the crate for an Alire index: alire.toml with an origin
#       that names the archive as an asset of the release and its SHA-512.
#
# and SHA512SUMS with the sums of the two archives.
#
# KSC_DIR is where the compiler is built (see scripts/build-compiler.sh).
set -eu

[ $# -eq 2 ] || { echo "usage: scripts/package-release.sh VERSION OUT_DIR" >&2; exit 2; }
version=$1
mkdir -p "$2"
out=$(cd "$2" && pwd)
here=$(cd "$(dirname "$0")/.." && pwd)
cd "$here"
KSC_DIR=${KSC_DIR:-$HOME/.cache/kaitai_struct_compiler}
repository=https://github.com/ThyMYthOS/kaitai_struct_ada_runtime

in_manifest=$(sed -n 's/^version = "\(.*\)"$/\1/p' alire.toml)
[ "$in_manifest" = "$version" ] || {
   echo "alire.toml has version $in_manifest, not $version" >&2
   exit 1
}
commit=$(git rev-parse HEAD)

# The compiler

scripts/build-compiler.sh
upstream=$(git -C "$KSC_DIR" rev-parse HEAD)
name=kaitai-struct-compiler-ada-$version
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/$name"
cp -R "$KSC_DIR/jvm/target/universal/stage/bin" "$KSC_DIR/jvm/target/universal/stage/lib" "$work/$name/"
cp "$KSC_DIR/LICENSE" "$work/$name/LICENSE"
cat > "$work/$name/README.txt" <<EOF
Kaitai Struct compiler with the Ada backend, version $version

This is the Kaitai Struct compiler
(https://github.com/kaitai-io/kaitai_struct_compiler, commit $upstream)
with the backend for Ada and SPARK of
$repository (commit $commit).
The directory compiler/ of that commit holds the source of the changes, and
scripts/build-compiler.sh builds this compiler from both.

    bin/kaitai-struct-compiler -t ada --outdir DIR FILE.ksy

It needs Java.  The generated parsers need the crate kaitai_struct in the
same version; docs/codegen.md of the repository describes them.

The compiler is distributed under the GNU General Public License, version 3
or later; see LICENSE.  What it generates is not covered by that licence.
EOF
rm -f "$out/$name.zip"
(cd "$work" && zip -q -r -X "$out/$name.zip" "$name")

# The crate

crate=kaitai_struct-$version
git archive --format=tar.gz --prefix="$crate/" -o "$out/$crate.tgz" HEAD
sum=$(sha512sum "$out/$crate.tgz" | cut -d' ' -f1)
{
   cat alire.toml
   cat <<EOF

[origin]
url = "$repository/releases/download/$version/$crate.tgz"
hashes = ["sha512:$sum"]
EOF
} > "$out/$crate.toml"

(cd "$out" && sha512sum "$name.zip" "$crate.tgz" > SHA512SUMS)
ls -l "$out"
