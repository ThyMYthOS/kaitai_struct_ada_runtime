#!/bin/sh
# Run the checks of the repository; the CI runs the same script.
#
#   scripts/check.sh [step ...]      default: all steps
#
#   format   all sources are formatted with gnatformat
#   build    the library builds without warnings, with checks enabled and
#            without, and under the restrictions of a light run-time library
#   test     the tests pass on the development machine, and every test
#            package is run by a part of the tests that the programs for the
#            simulated microcontroller run too
#   fuzz     the parsers under examples/ survive input changed at random,
#            with run-time checks on and contracts executed
#   prove    GNATprove proves all checks of the library and of the parsers
#            that use it: the sample parser and those under examples/
#   target   the tests pass on a simulated STM32F4, with a light and an
#            embedded run-time library: all but those that need a file
#            system, in several programs that each fit the flash; the
#            build fails on a warning
#   bench    the benchmarks build and their checksums agree
#   doc      every declaration in a visible part of the library and of the
#            parsers under examples/ has a documentation comment, and so has
#            every parameter of a procedure of the parsers
#            (with DOC_HTML=DIR the documentation is written to DIR as HTML)
set -eu

cd "$(dirname "$0")/.."
root=$PWD

step_format() {
   for project in kaitai_struct.gpr kaitai_struct_files.gpr tests/kaitai_struct_tests.gpr tests/target/kaitai_struct_tests_target.gpr \
      bench/kaitai_bench.gpr bench/target/kaitai_bench_target.gpr; do
      (cd "$(dirname "$project")" && alr exec -- gnatformat -P "$(basename "$project")" -U --no-subprojects --check)
   done
}

step_build() {
   # -gnatwe turns warnings and style violations into errors
   alr -n build -- -XKAITAI_STRUCT_CHECKS=enabled -cargs -gnatwe
   alr -n build -- -XKAITAI_STRUCT_CHECKS=proven -cargs -gnatwe
   alr -n build -- -XKAITAI_STRUCT_CONTRACTS=on -cargs -gnatwe
   alr -n build -- -XKAITAI_STRUCT_RESTRICTIONS=on -cargs -gnatwe
}

step_test() {
   # A test package that no part runs would be run nowhere, and one in tests/host
   # would be left out of the programs for the microcontroller
   for spec in tests/src/*_tests.ads tests/host/*_tests.ads; do
      unit=$(basename "$spec" .ads)
      case $spec in
         tests/host/files_tests.ads | tests/host/set_model_tests.ads | tests/host/build_model_tests.ads) runner=tests/host/tests_main.adb ;;
         tests/host/*)
            echo "$spec: tests/host is for what needs the host; move the package to tests/src" >&2
            exit 1
            ;;
         *) runner="tests/src/tests_part_*.adb" ;;
      esac
      # shellcheck disable=SC2086
      grep -qi "^with $unit;" $runner || { echo "$unit is not run by $runner" >&2; exit 1; }
   done
   (cd tests && alr -n build -- -cargs -gnatwe && ./bin/tests_main)
}

step_fuzz() {
   (cd tests && alr -n build -- -cargs -gnatwe && ./bin/fuzz_main 200000)
}

step_prove() {
   # GNATprove keeps the answers of the provers in the directory that
   # GNATPROVE_CACHE names, and takes them from there when it meets the same
   # question again.  The CI sets it and carries the directory from run to
   # run.  It has to be an absolute path.
   cache=""
   if [ -n "${GNATPROVE_CACHE:-}" ]; then
      mkdir -p "$GNATPROVE_CACHE"
      cache="--memcached-server=file:$GNATPROVE_CACHE"
   fi
   alr exec -- gnatprove -P kaitai_struct.gpr $cache
   # Of the tests project this covers the units in SPARK: the sample parser
   # and the parsers under examples/
   (cd tests && alr exec -- gnatprove -P kaitai_struct_tests.gpr $cache)
}

step_target() {
   tests/target/run.sh light-stm32f4 embedded-stm32f4
}

step_bench() {
   (
      cd bench
      alr -n build -- -XMODE=proven -XKAITAI_STRUCT_CHECKS=proven
      # Designs that parse the same fields must agree: the byte-aligned ones,
      # the bit fields in big endian order, and those in little endian order
      output=$(./bin/proven/stream_bench 10000 1)
      for group in -v 'bits_be' 'bits_le'; do
         case $group in
            -v) sums=$(echo "$output" | grep -v 'bits' | awk '{ print $NF }' | sort -u | wc -l) ;;
            *) sums=$(echo "$output" | grep "$group" | awk '{ print $NF }' | sort -u | wc -l) ;;
         esac
         [ "$sums" = 1 ] || { echo "stream designs disagree" >&2; exit 1; }
      done
      # The parsing designs compare the checksums of each group themselves
      ./bin/proven/parse_bench 10000 1 >/dev/null || { echo "parsing designs disagree" >&2; exit 1; }
      for children in 1 10 100; do
         for phase in 1 2 3; do
            ./bin/proven/param_bench 1000 $children all $phase >/dev/null ||
               { echo "designs for values from outside disagree" >&2; exit 1; }
         done
      done
      ./bin/proven/repeat_bench 10 1 >/dev/null || { echo "repetition variants disagree" >&2; exit 1; }
      ./bin/proven/instance_bench 100 >/dev/null || { echo "instance variants disagree" >&2; exit 1; }
      sums=$(./bin/proven/arith_bench 10000 | awk '{ print $NF }' | sort -u | wc -l)
      [ "$sums" = 1 ] || { echo "overflow protections disagree" >&2; exit 1; }
      # The variants of one floating point operation, plain and asked first, compute the same
      output=$(./bin/proven/float_bench 10000)
      for op in add add_lit sub mul to_i expr; do
         sums=$(echo "$output" | grep -E "^${op}_(plain|guarded)" | awk '{ print $NF }' | sort -u | wc -l)
         [ "$sums" = 1 ] || { echo "floating point variants of $op disagree" >&2; exit 1; }
      done
      sums=$(for strategy in lazy index_arena index_owned vector_values vector_reserved ada_vector \
         ptr_malloc ptr_pool ptr_pool_kept ptr_subpool owned_malloc owned_pool owned_pool_kept owned_subpool; do
         ./bin/proven/memory_bench $strategy 10000 32 1 | awk '{ print $(NF - 1), $NF }'
      done | sort -u | wc -l)
      [ "$sums" = 1 ] || { echo "memory strategies disagree" >&2; exit 1; }
   )
}

step_doc() {
   # GNATdoc tells what has no documentation.  It looks for the comment
   # directly before a declaration, which is where this repository has it.
   # scripts/doc-warnings.py keeps the warnings for the visible parts of the
   # given specifications and fails if a declaration is among them.
   tmp=$(mktemp -d)
   run_gnatdoc() {
      alr exec -- gnatdoc --style=leading --warnings --backend=rst -O "$tmp/out" -P "$1" >>"$tmp/log" 2>&1 ||
         { cat "$tmp/log" >&2; exit 1; }
   }
   run_gnatdoc kaitai_struct.gpr
   run_gnatdoc kaitai_struct_files.gpr
   scripts/doc-warnings.py "$tmp/log" src/*.ads files/*.ads
   # The generated parsers: their procedures also have a tag for every
   # parameter
   : >"$tmp/log"
   (cd tests && run_gnatdoc kaitai_struct_tests.gpr)
   scripts/doc-warnings.py --procedures "$tmp/log" examples/*/*.ads
   rm -rf "$tmp"
   # With DOC_HTML set to a directory the documentation is also written there
   # as HTML, to be read in a browser: index.html leads to the library, the
   # file streams and the parsers under examples/.
   if [ -n "${DOC_HTML:-}" ]; then
      mkdir -p "$DOC_HTML"
      html=$(cd "$DOC_HTML" && pwd)
      alr exec -- gnatdoc --style=leading --backend=html -O "$html/library" -P kaitai_struct.gpr >/dev/null
      alr exec -- gnatdoc --style=leading --backend=html -O "$html/files" -P kaitai_struct_files.gpr >/dev/null
      (cd tests &&
         alr exec -- gnatdoc --style=leading --backend=html -O "$html/examples" -P kaitai_struct_tests.gpr >/dev/null)
      cat >"$html/index.html" <<EOF
<!DOCTYPE html>
<html lang="en">
<head><meta charset="utf-8"><title>kaitai_struct: documentation</title></head>
<body>
<h1>kaitai_struct</h1>
<p>Documentation of the declarations, generated by GNATdoc from commit $(git rev-parse --short HEAD).</p>
<ul>
<li><a href="library/index.html">The library</a> (<code>kaitai_struct.gpr</code>)</li>
<li><a href="files/index.html">Streams over files</a> (<code>kaitai_struct_files.gpr</code>)</li>
<li><a href="examples/index.html">The generated parsers under <code>examples/</code>, with the test packages</a></li>
</ul>
</body>
</html>
EOF
   fi
}

[ $# -gt 0 ] || set -- format build test fuzz prove target bench doc
for step in "$@"; do
   echo "== $step"
   cd "$root"
   "step_$step"
done
echo "== all checks passed"
