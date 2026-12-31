#!/usr/bin/env bash
# Differential test: the Ada parsers against the Python parsers of the same compiler.
#
#   scripts/diff-python.sh [--out DIR] [--inputs N] [--jobs N] [--no-fail] [--reuse] [--write] [--set] [--build] [--formats DIR] [NAME ...]
#
# For every format of kaitai_struct_tests that the Ada backend generates
# (formats/<name>.ksy, or only the NAMEs given), and for the formats of our own in
# compiler/diff-formats (<name>.ksy with its data file <name>.bin; --formats names
# another directory), the script
#   1. generates the Ada parser and the Python parser with the same compiler,
#   2. generates a dump program in Ada and one in Python from the same
#      description (AdaDiff, compiler/tests-overlay); both print one line
#      `path = value` for every field, instance, element and nested value,
#      or the single line FAILED if anything fails while the whole value is
#      walked,
#   3. makes the inputs: the data file of the test of the format plus N
#      mutations of it (fixed seed), the same files for both sides,
#   4. builds the Ada dump programs against the library with run-time checks
#      on and contracts executed,
#   5. runs both programs on every input and compares the dumps.
# It writes DIR/results.md (a table per format and every difference), keeps
# the inputs in DIR/inputs and the dumps of the differences in DIR/diffs, and
# prints a summary.
#
# Classes of an input:
#   same             both dumps are equal (both parsed, or both failed)
#   known            a difference in KNOWN_DIFFERENCES below (documented, intended)
#   different        a difference that nothing explains: a finding
#   Ada exception    the Ada program raised an exception or a contract failed
#                    (also a finding)
#   no result        a program crashed or timed out
# A format is `skipped` with a reason if the backend rejects it, it has no test
# data or the dump cannot be generated, and `build failed` if its Ada program
# does not compile.
#
# The exit status is 0 only if there is no input of the classes different,
# Ada exception and no result, and no format failed to build; --no-fail makes
# it 0 in any case.
#
# --write adds the comparison of `Write`.  The Ada parsers are generated with --read-write (a format that the
# backend rejects with the option is skipped, with that reason: run the script without --write for it), and the
# Python target generates its read-write classes too (a format that it rejects, or whose `_check` or `_write`
# fails, has no Python bytes to compare).  For every input that the Ada parser accepts, the Ada dump program parses
# it and writes the value (the program of a format has a mode `--write FILE...`), and the checks are:
#   write       Ada writes: the status of the writer is ok (otherwise `write-failed`, an Ada exception or no result)
#   ada-reread  the Ada dump of the bytes that Ada wrote equals the Ada dump of the input
#   py-reread   the Python dump of the bytes that Ada wrote equals the Ada dump of the input (only where the two
#               parsers agree on the input; otherwise the check is skipped and counted as such)
#   idempotent  parsing the bytes that Ada wrote and writing them again gives the same bytes
#   py-bytes    where the Python target can write (it parses the input, and `_fetch_instances`, `_check` and `_write`
#               into a stream of the size of the input succeed): the bytes of Python equal those of Ada
# The dumps leave out the lines of the members that `Write` does not give back (parse instances, and the value
# instances that depend on them), and the number of them is counted.  The bytes that Ada wrote are also classed
# against the input: exact, a prefix of it (the data after the value are not written) or another form of the same
# value (canonical).  Known differences of the writers are in KNOWN_WRITE_DIFFERENCES below.  The results are in the
# section "Write" of results.md and in DIR/diffs-write; a difference makes the exit status 1 as before.
#
# --set (it includes --write) sets the fields that have setters (docs/codegen.md, Changing a value).  For every input
# that the Ada parser accepts, for each of the first eight fields of the top-level type that have a setter, for the
# values the old one, 0, 1, old + 1, old - 1, the greatest and numbers of labels of the enumeration: Ada copies the
# parsed value, sets the field and runs Check; where it holds, Ada dumps the value (what was set) and writes it.  Python
# assigns the same values to the same attributes, runs _check and writes.  The fields of the values nested in the
# top-level type are set too, as `a.b.c` (through the setter of each level from the inside out, to depth three, four
# fields of each type and sixteen in all); Python runs the _check of every object on the path.  The checks are
#   write       where Check holds, Write does not fail
#   reread      the Ada dump of the bytes that were written equals the dump of the value that was set (the soundness of Check)
#   input       outside the field set and the instances, the dump of the bytes equals the dump of the input
#   py-reread   the Python dump of the bytes of Ada equals the Ada dump
#   py-check    Check holds where the _check of the Python target holds (not for enumerations and floats)
#   py-bytes    where both write, the bytes are equal
# Known differences are in KNOWN_SET_DIFFERENCES.  The results are in the section "Setters" of results.md and in
# DIR/diffs-set; a difference makes the exit status 1 as before.
#
# --build (it includes --write) rebuilds the values through the builders (docs/codegen.md, Building a value).  For every
# input that the Ada parser accepts and Write writes, of a format whose top-level type has a builder, the Ada dump
# program makes the value again from its accessors: it calls Start and the steps of the builders of the type and of the
# nested types in the order of the description (a field with an `if` where the value has it, the elements of a
# repetition one by one), and the checks are
#   build       no step fails (the preconditions hold at run time, the writer is ok)
#   bytes       the bytes of the builders equal the bytes of Write
#   ada-reread  the Ada dump of the bytes that were built equals the Ada dump of the input
#   py-reread   the Python dump of the bytes that were built equals the Ada dump of the input
# A format whose top-level type has no builder is counted as such.  Python does not build; its _write of an object
# made by the generated builders is not compared.  The results are in the section "Builders" of results.md and in
# DIR/diffs-build; a difference makes the exit status 1 as before.
#
# A format with an opaque type (`ks-opaque-types`) is compared with the description of that name read as a type of the
# format: the dump walks its members, and both targets are given the generated parser of it (`hello_world.ksy` of the
# tests for `type: hello_world`, or a description of that name in the directory of our own formats).
#
# --reuse keeps what is in DIR from an earlier run (parsers, dumps, inputs)
# instead of generating it again, so that a generated parser can be changed by
# hand to see whether the comparison finds the change; the programs are built
# again.
#
# Environment:
#   KSC_DIR   the compiler, built by scripts/build-compiler.sh
#             (default: $HOME/.cache/kaitai_struct_compiler)
#   KST_DIR   a checkout of kaitai-io/kaitai_struct_tests at the pinned
#             commit (default: $HOME/.cache/kaitai_struct_tests)
#   PYTHON    the Python 3 to use (default: python3)
#   The Python classes of the custom processes of the tests, spec/python/extra of the tests
#             repository, are checked out into KST_DIR and found through PYTHONPATH.
#   KAITAI_PYTHON_RUNTIME  a checkout of kaitai_struct_python_runtime (default:
#             $HOME/.cache/kaitai_struct_python_runtime, cloned at the commit
#             that the script names if it is missing)
#   DIR       --out (default: build/diff-python below the repository)
#
# Needs: Java, sbt, git, patch, Python 3 (3.8 or later) and Alire with a native GNAT toolchain.
set -euo pipefail

here=$(cd "$(dirname "$0")/.." && pwd)
KSC_DIR=${KSC_DIR:-$HOME/.cache/kaitai_struct_compiler}
KST_DIR=${KST_DIR:-$HOME/.cache/kaitai_struct_tests}
kst_commit=4108136c807f8df88df843de6571f1a7bf29c74e
out=$here/build/diff-python
no_fail=0
jobs=2
inputs=200
reuse=0
write=0
set=0
build=0
extra=$here/compiler/diff-formats
names=()

while [ $# -gt 0 ]; do
   case $1 in
      --out) out=$2; shift 2 ;;
      --inputs) inputs=$2; shift 2 ;;
      --jobs) jobs=$2; shift 2 ;;
      --no-fail) no_fail=1; shift ;;
      --reuse) reuse=1; shift ;;
      --write) write=1; shift ;;
      --set) write=1; set=1; shift ;;
      --build) write=1; build=1; shift ;;
      --formats) extra=$2; shift 2 ;;
      -h | --help) sed -n '2,/^set -euo/p' "$0" | sed '$d;s/^# \{0,1\}//'; exit 0 ;;
      -*) echo "unknown option $1" >&2; exit 2 ;;
      *) names+=("${1%.ksy}"); shift ;;
   esac
done

mkdir -p "$out"
out=$(cd "$out" && pwd)
ksc=$KSC_DIR/jvm/target/universal/stage/bin/kaitai-struct-compiler
if [ ! -x "$ksc" ]; then
   echo "no compiler at $ksc: run scripts/build-compiler.sh (with KSC_DIR=$KSC_DIR) first" >&2
   exit 2
fi

# Differences between the Ada and the Python parsers that are intended or documented, and
# that therefore do not make the script fail: "id@@class@@format regexp@@Ada reason regexp@@Python
# reason regexp@@reason@@check", the check being empty, `outside-s64` (the Ada reason is
# `undefined <path>` and the Python dump has an integer outside S64 at that path) or `float-limit`
# (the Python dump has a float that is infinity, not-a-number or above 2**500 in magnitude).  An input is a known difference if its class (`ada-fails`: Ada
# FAILED and Python parsed; `py-fails`: the other way round) is the one of the entry, the
# format matches, and what the programs say about the failure (the `#why` lines; empty for
# the side that parsed) matches the regexps.  Keep the list short and specific.
KNOWN_DIFFERENCES=(
   "encoding-not-checked@@py-fails@@.*@@.*@@^UnicodeDecodeError: '(?!ascii|utf-8|utf-16|utf-32)@@Ada checks strings only in ASCII, UTF-8, UTF-16 and UTF-32; in any other encoding every byte is accepted (docs/codegen.md, Rules of the compiler)@@"
   "depth-or-repetition-limit@@ada-fails@@.*@@^parse LIMIT_EXCEEDED\$@@.*@@a type that contains itself is parsed to a depth of 8, and a repetition without progress ends with Limit_Exceeded (docs/codegen.md, Types that contain themselves)@@"
   "overflow-64@@ada-fails@@.*@@^undefined @@.*@@an expression that does not fit into 64 bits is not defined in Ada, Python has integers of any size (docs/codegen.md, What differs); only if the Python value of the instance is outside S64@@outside-s64"
   "float-limit@@ada-fails@@x_floats.*|x_rep_minmax.*|expr_array|floating_points|float_to_i|valid_fail_range_float|x_float_steps@@^(undefined |parse ARITHMETIC_ERROR\$)@@.*@@an expression with a float that is infinity or not-a-number, or whose result would be, is not defined in Ada, and neither is an operation that has an operand above 2**500 and whose result the library cannot show to be finite (docs/codegen.md, What differs); the other targets compute on with infinity and not-a-number; only if the Python dump has a float that is infinity, not-a-number or above 2**500@@float-limit"
   "mod-divisor-not-positive@@ada-fails@@x_expr@@^undefined r\\.rest\$@@.*@@\`%\` with a divisor that is not positive is not defined in Ada, as in the Java and C++ runtimes, where mod raises an error; the Python target computes a value (docs/codegen.md, What differs); only if the divisor b is not positive@@x-expr-b-not-positive"
   "wrong-case-cast@@ada-fails@@x_cast_wrong@@^undefined r\\.as_q_n\$@@.*@@a cast of the field of a \`switch-on\` to a case that the value is not has no value in Ada: the accessor of the case is not defined (docs/codegen.md, What differs); Python returns the object of the case that the value is, and here that has a member of the same name; Java raises a ClassCastException@@"
   "argument-out-of-range@@ada-fails@@x_param_range@@^parse ARITHMETIC_ERROR\$@@.*@@an argument that lies outside the range of the parameter of its type is not accepted in Ada: the caller fails with Arithmetic_Error before the call (docs/codegen.md, Parameters); Python has integers of any size and does not look at the argument@@"
   "position-beyond-end-observed@@ada-fails@@x_inst_beyond_pos@@^outcome END_OF_STREAM r\\.(sub|nested)\$@@.*@@a parse instance beyond the end of the data whose type asks \`_io.pos\` fails in Ada: the stream cannot stand beyond its end, and the end as the position would be another number than the other targets give (docs/codegen.md, Instances)@@"
   "alias-of-conditional@@ada-fails@@x_const_alias@@^undefined r\\.(alias_cond|alias_int|sub\\.alias_of_cond)\$@@.*@@a value instance without \`if\` that is another instance with \`if\` under a new name is not defined where the condition does not hold: Has_X is false and the dump fails; Python gives None (docs/codegen.md, What differs); only where the instance that is aliased is absent@@"
   "rotate-beyond-7@@value@@process_rotate@@r\\.buf3@@.*@@rol and ror rotate by the amount modulo 8 in Ada; for an amount of 8 or more the runtimes of the other targets give results that are not rotations and differ from each other (docs/codegen.md, What differs); only if key is 8 or more@@rotate-key-beyond-7"
   "fstring-substring@@value@@x_substr_fstr@@r\\.f_(sub|const|from_0) =@@.*@@the Python target writes \`substring\` of an f-string without parentheses around the string (\`'<' + name + '>'[a:b]\`), so that it slices the last piece only and gives a string that is not the substring; Ada gives the substring of the whole string (docs/codegen.md, What differs)@@"
   "rotate-beyond-7-python@@py-fails@@x_cond_process@@.*@@^ValueError: negative shift count@@ror by an amount of 8 or more in a conditional expression: Ada rotates by the amount modulo 8, the runtime of the Python target shifts by a negative count and fails (docs/codegen.md, What differs); only if the amount is 8 or more@@"
)

# Differences between what the Ada `Write` and what the write support of the Python target produce that are intended
# or documented: "id@@check@@format regexp@@detail regexp@@reason@@test", the check being `py-bytes` (the bytes differ),
# `py-reread` or `ada-reread` (a dump of what was written differs), `write` (the Ada writer fails); the detail is the
# first difference (for `py-bytes`: `same value, other bytes: offset N: Ada xx, Python yy`, or `ANOTHER VALUE ...` if the
# bytes of one of the two do not parse to the value of the input, which no entry should match; for a dump: the two
# lines); the test is empty
# `has-not-written` (the format has parse instances, or value instances that depend on them, which `Write` does not
# write), `output-shorter` (what Ada wrote is shorter than the input) or `instance-fails` (the dump of the input fails
# at a member in both targets: the seq parses, a parse instance does not) or `ada-longer` (the first difference is
# that the Ada bytes go on after the end of the Python bytes).  Keep the list short and specific.
# Differences between the Ada setters and the Python target that are intended: `id@@check@@format regex@@detail regex@@reason`
# (`check` is one of the checks of `--set`, `py-check` or `py-bytes` for the comparisons with the Python target).
# Besides, a `py-check` where Check fails and `_check` holds is counted as known with the id `ada-stricter`, without an
# entry: Check states the relations of the fields that were set (`if`, `size`) that the `_check` of the Python target does
# not compare; the other direction (Check holds, `_check` fails) is a difference.
KNOWN_SET_DIFFERENCES=(
   "root-eof-after-set@@reread@@x_io_value@@^line [0-9]+: r\\.root_eof = [01] / r\\.root_eof = [01]  \\[set [a-z_0-9]+ = -?[0-9]+\\]\$@@an instance of the root with _io.eof: the dump of the value that was set was taken over the input, the dump of what was written over the shorter output, which ends where the value ends (the same as root-eof-after-cut of --write)"
   "cut-unused-rest-set@@py-bytes@@x_cut_nested@@^offset [0-9]+: Ada [0-9a-f]{2}, Python 00  \\[set [a-z_0-9.]+ = -?[0-9]+\\]\$@@a type cut from bytes at a terminator that does not read all of the cut keeps the rest of the cut in Ada and writes zeros in the Python target, as with cut-unused-rest of --write; the field that was set is not in the cut"
   "window-beyond-target@@write@@buffered_struct|x_build_nest|x_build_nestopt|x_set_nest_deep@@^Check holds and Write fails: WRITEFAIL CAPACITY_EXCEEDED\$@@a field with the size of a type of fixed length is only checked to be large enough for the type, so the size can be larger than the room that the harness gives the written bytes (twice the input and 16): Write fails for lack of room, which is its documented result"
)

KNOWN_WRITE_DIFFERENCES=(
   "pad-term-only-byte@@py-bytes@@bytes_pad_term|bytes_pad_term_empty|process_bytes_pad_term|process_struct_pad_term|str_pad_term|str_pad_term_empty|struct_pad_term|x_terminators|x_cut_bytes@@^same value, other bytes: offset [0-9]+: Ada (40|7c), Python 00\$@@a field with a size and a terminator but no padding byte: Ada fills the rest of the field after the terminator with the terminator byte, the Python target with 0 (the generated code calls write_bytes_limit (buf, size, term, 0)); both parse to the same value, as the bytes after the terminator are not read (docs/codegen.md, Writing)@@"
   "instances-not-written@@py-bytes@@.*@@^same value, other bytes: length: Ada [0-9]+, Python [0-9]+ \\(the beginning is equal\\)\$@@.*@@Write does not write parse instances (docs/codegen.md, Writing); the Python target writes them at their position, after the end of the seq, so its output is longer and begins with what Ada wrote@@has-not-written"
   "instances-not-written-dump-fails@@py-bytes@@x_cast@@^value not compared, the dump of the input fails, other bytes: length: Ada [0-9]+, Python [0-9]+ \\(the beginning is equal\\)\$@@.*@@as instances-not-written; the value is not compared because the Ada dump of the input itself fails at a cast to a case that the value is not (undefined r.first_a, as in x_cast_wrong), so only the length and the beginning of the bytes are checked@@has-not-written"
   "instance-not-parsed@@write@@.*@@^write failed: [A-Z_]+\$@@.*@@the input parses, a parse instance does not (a position or size beyond the data, a failing valid): Write fails with the reason of the instance, as the Python target does, where _fetch_instances raises (docs/codegen.md, Writing); the dump of the input fails at a member in both targets@@instance-fails"
   "python-window-over-instance@@py-bytes@@x_write_inst|x_inst_rep|x_inst_nest|x_inst_order|x_inst_clash|x_inst_span|quake_pak|x_io_window_write@@^(ANOTHER VALUE in the bytes of Python|Python cannot read its own bytes)@@.*@@an instance of a stream overlaps the bytes of a field of that stream that has a size, and the value inside reads fewer of them: the Python target writes the substream into its parent after the instances, so the bytes that the value does not read (zeros) replace the bytes of the instance, and the Python target writes the instances of a nested value right after the fields of that value, so the fields of the parent that follow replace them; its output is another value then; where an instance writes bytes that it does not read (the bytes after the terminator of a string with a size) over the bytes of an instance that follows in the order of the names, its output is another value too; Ada writes every instance after all of the seq, from the bytes of the input that the instance occupies, so every instance keeps its bytes and the values stay (docs/codegen.md, Writing)@@"
   "instance-bytes-of-input@@py-bytes@@x_inst_order|x_inst_clash|x_inst_span|quake_pak@@^same value, other bytes: offset [0-9]+: Ada [0-9a-f]{2}, Python 00\$@@.*@@a parse instance whose value does not read all the bytes that it covers (the bytes after the terminator of a string with a size, the rest of a window): Ada writes the bytes of the input there, the Python target writes zeros; the value is the same (docs/codegen.md, Writing)@@"
   "instance-reaches-position@@py-bytes@@.*@@^same value, other bytes: length: Ada [0-9]+, Python [0-9]+\$@@.*@@a parse instance that writes nothing (a size of 0, a type without fields) at a position beyond the end of what was written: Write goes to its position and the bytes between are zeros, the Python target writes nothing there and its output ends earlier; both parse to the same value (docs/codegen.md, Writing)@@ada-longer"
   "python-bytes-cut@@py-bytes@@x_inst_from_end|gpt_partition_table@@^(ANOTHER VALUE in the bytes of Python|Python cannot read its own bytes)@@.*@@an instance at a position that is counted from the end of the stream (_io.size) that does not reach the end: the Python target writes into a stream of the size of the input, and the comparison takes its bytes up to the last one that it wrote, where the position is another one, so these bytes read as another value; Ada writes zeros up to the size of the stream of the input, so that its output reads as the input (docs/codegen.md, Writing); in a window the Python target also writes the window over the instance (python-window-over-instance)@@"
   "process-unused-rest@@py-bytes@@x_cycle_process|x_cycle_write_cut|x_rep_process@@^same value, other bytes: offset [0-9]+: Ada [0-9a-f]{2}, Python (00|55|9e)\$@@.*@@bytes of a window with process that the value does not read: Ada writes the bytes it kept from the input, the Python target writes zeros (BytesIO (bytes (size))) and applies the process to them, so 00, 0x55 for xor (0x55) and 0x9e for xor (0x9e); both outputs parse to the value of the input@@"
   "nan-quiet@@py-bytes@@floating_points@@^same value, other bytes: offset [0-9]+: Ada 9e, Python de\$@@.*@@a signalling not-a-number: Ada writes the bits it read, the Python float conversion of the target sets the quiet bit; both are not-a-number, which is what the dump compares@@"
   "root-eof-after-cut@@ada-reread@@x_io_value@@^line [0-9]+: r\\.root_eof = 0 / r\\.root_eof = 1\$@@.*@@an instance of the root with _io.eof: the input has bytes after the value, Write does not write them, and in the shorter output the root stream is at its end@@output-shorter"
   "root-eof-after-cut-py@@py-reread@@x_io_value@@^line [0-9]+: r\\.root_eof = 0 / r\\.root_eof = 1\$@@.*@@as root-eof-after-cut, read by the Python parser@@output-shorter"
   "cut-unused-rest@@py-bytes@@x_opaque_term|x_cut_term|x_cut_eos|x_cut_nested|x_cut_rep|x_cut_switch|x_cut_size@@^same value, other bytes: offset [0-9]+: Ada [0-9a-f]{2}, Python 00\$@@a type cut from bytes at a terminator, or with a size or size-eos and padding, that does not read all of the cut (here the type reads one or two bytes): Ada writes the bytes of the cut that it kept from the input, the Python target keeps the size of the cut and writes zeros for the rest (where the terminator is 0 its check fails instead, x_cut_zero); both outputs parse to the value of the input (docs/codegen.md, Writing)@@"
   "python-timeout@@py-bytes@@nav_parent|instance_std_array@@^Python writer: NORESULT rc=124 timeout@@.*@@the Python target does not finish on these inputs, as it does not for the parse of them in the normal run (class Python timeout or memory)@@"
)

# ---------------------------------------------------------------- tools

sbt=sbt
if ! command -v sbt >/dev/null 2>&1; then
   if [ -x "$KSC_DIR/.sbt-dist/sbt/bin/sbt" ]; then
      sbt=$KSC_DIR/.sbt-dist/sbt/bin/sbt
   else
      echo "sbt not found" >&2
      exit 2
   fi
fi
sbt_opts=()
if [ -f "$HOME/.sbt/repositories" ]; then
   sbt_opts+=("-Dsbt.override.build.repos=true")
fi

# Maven Central sometimes answers 429; try again a few times
run_sbt() {
   local n=0
   until "$sbt" "${sbt_opts[@]}" --batch "$@"; do
      n=$((n + 1))
      [ "$n" -lt 5 ] || { echo "sbt failed" >&2; return 1; }
      sleep 30
   done
}

step() { echo "== $*"; }

py=${PYTHON:-python3}
# The Python runtime: the generated code of this compiler build needs `substream`, which
# the release 0.11 of kaitaistruct on PyPI does not have, so the runtime comes from its
# repository, at the commit that was current when this script was written
py_runtime=${KAITAI_PYTHON_RUNTIME:-$HOME/.cache/kaitai_struct_python_runtime}
py_runtime_commit=54076c90b5c81348c0d4d005d769247d0497a007
if [ ! -f "$py_runtime/kaitaistruct.py" ]; then
   step "cloning kaitai_struct_python_runtime into $py_runtime"
   mkdir -p "$(dirname "$py_runtime")"
   git clone --quiet https://github.com/kaitai-io/kaitai_struct_python_runtime.git "$py_runtime"
   git -C "$py_runtime" checkout --quiet "$py_runtime_commit"
fi

# ---------------------------------------------------------- the tests

if [ ! -d "$KST_DIR/.git" ]; then
   step "cloning kaitai_struct_tests into $KST_DIR"
   mkdir -p "$(dirname "$KST_DIR")"
   git clone --quiet --filter=blob:none --no-checkout https://github.com/kaitai-io/kaitai_struct_tests.git "$KST_DIR"
fi
if [ ! -f "$KST_DIR/translator/build.sbt" ] || [ ! -d "$KST_DIR/formats" ] || [ ! -d "$KST_DIR/spec/ks" ] || [ ! -d "$KST_DIR/src" ]; then
   step "checking out formats, spec/ks, src and translator at $kst_commit"
   git -C "$KST_DIR" checkout --quiet "$kst_commit" -- formats spec/ks src translator
fi

# The classes of the custom processes of the tests (my_custom_fx, nested.deeply, custom_fx_no_args), which
# the Python parsers import
if [ ! -f "$KST_DIR/spec/python/extra/my_custom_fx.py" ]; then
   step "checking out spec/python/extra at $kst_commit"
   git -C "$KST_DIR" checkout --quiet "$kst_commit" -- spec/python/extra
fi
export PYTHONPATH=$py_runtime:$KST_DIR/spec/python/extra

# The overlay (new files of the tests repository) and the patch (edits of existing ones)
(cd "$here/compiler/tests-overlay" && find . -type f) | while read -r f; do
   mkdir -p "$KST_DIR/$(dirname "$f")"
   cp "$here/compiler/tests-overlay/$f" "$KST_DIR/$f"
done
if patch -p1 -R --dry-run -s -d "$KST_DIR" < "$here/compiler/tests.patch" >/dev/null 2>&1; then
   echo "tests.patch is applied already"
else
   patch -p1 -s -d "$KST_DIR" < "$here/compiler/tests.patch"
fi

if [ ${#names[@]} -eq 0 ]; then
   while IFS= read -r f; do names+=("$(basename "$f" .ksy)"); done < <(ls "$KST_DIR"/formats/*.ksy | sort)
   if [ -d "$extra" ]; then
      while IFS= read -r f; do names+=("$(basename "$f" .ksy)"); done < <(ls "$extra"/*.ksy 2>/dev/null | sort)
   fi
fi
echo "${#names[@]} formats"

# ------------------------------------------------- compiler and translator

stamp=$KSC_DIR/.kst-published
if [ ! -f "$stamp" ] || [ -n "$(find "$KSC_DIR/jvm/target/universal/stage/lib" -name 'io.kaitai*.jar' -newer "$stamp" 2>/dev/null)" ]; then
   step "publishing the compiler locally"
   (cd "$KSC_DIR" && run_sbt compilerJVM/publishLocal) > "$out/publish.log" 2>&1 || { tail -20 "$out/publish.log"; exit 1; }
   touch "$stamp"
fi

step "building the test translator"
(cd "$KST_DIR/translator" && run_sbt compile "export Runtime/fullClasspath") > "$out/translator-build.log" 2>&1 \
   || { grep -v '^\[info\]' "$out/translator-build.log" | tail -30; exit 1; }
classpath=$(grep '^/' "$out/translator-build.log" | tail -1)
[ -n "$classpath" ] || { echo "no classpath from sbt" >&2; exit 1; }
# The dumps must come from the compiler build that wrote the parsers, which the
# staged launcher holds, not from whatever was published locally last
stage_jar=$(ls "$KSC_DIR"/jvm/target/universal/stage/lib/io.kaitai*compiler*.jar | head -1)
classpath=$(echo "$classpath" | sed "s#[^:]*kaitai-struct-compiler_2.13.jar#$stage_jar#")

if [ "$reuse" -eq 0 ]; then
   rm -rf "$out/gen" "$out/py" "$out/pyrw" "$out/dump" "$out/inputs" "$out/status"
fi
rm -rf "$out/log" "$out/run" "$out/bin" "$out/obj" "$out/written" "$out/written-py" "$out/diffs-write" "$out/set" "$out/diffs-set" "$out/built-bytes" "$out/diffs-build"
mkdir -p "$out/gen" "$out/py" "$out/dump" "$out/inputs" "$out/status" "$out/log" "$out/run"

# ---------------------------------------------------- 1. the parsers

step "generating the Ada and Python parsers"
gen_one() {
   local n=$1 data msg
   if [ "$reuse" -eq 1 ] && [ -d "$out/gen/$n" ] && [ -d "$out/py/$n" ]; then
      return
   fi
   # the description and the data file of the test, or of our own format
   if [ -f "$extra/$n.ksy" ]; then
      ksy=$extra/$n.ksy
      data=$extra/$n.bin
   else
      ksy=$KST_DIR/formats/$n.ksy
      data=$(grep -m1 '^data:' "$KST_DIR/spec/ks/$n.kst" 2>/dev/null | sed 's/^data: *//' || true)
      [ -z "$data" ] || data=$KST_DIR/src/$data
   fi
   if [ -z "$data" ] || [ ! -f "$data" ] || [ ! -f "$ksy" ]; then
      printf 'skipped\tno test with a data file\n' > "$out/status/$n"
      return
   fi
   rw=()
   [ "$write" -eq 0 ] || rw=(--read-write)
   if ! "$ksc" -t ada "${rw[@]}" --outdir "$out/gen/$n" -I "$KST_DIR/formats" -I "$KST_DIR/formats/ks_path" -I "$extra" \
      "$ksy" > "$out/log/$n.ksc.log" 2>&1; then
      msg=$(grep -v '^Picked up' "$out/log/$n.ksc.log" | grep -m1 '[A-Za-z]' | sed "s#^[^ ]*/formats/##" || true)
      printf 'skipped\tthe backend rejects it%s: %s\n' "${rw:+ with --read-write}" "${msg:-no message}" > "$out/status/$n"
      rm -rf "$out/gen/$n"
      return
   fi
   if ! "$ksc" -t python --outdir "$out/py/$n" -I "$KST_DIR/formats" -I "$KST_DIR/formats/ks_path" -I "$extra" \
      "$ksy" > "$out/log/$n.ksc-python.log" 2>&1; then
      msg=$(grep -v '^Picked up' "$out/log/$n.ksc-python.log" | grep -m1 '[A-Za-z]' || true)
      printf 'skipped\tthe Python target rejects it: %s\n' "${msg:-no message}" > "$out/status/$n"
      rm -rf "$out/gen/$n" "$out/py/$n"
      return
   fi
   if [ "$write" -eq 1 ]; then
      # the classes of the Python target that can write; if it rejects the format there are none to compare with
      mkdir -p "$out/pyrw/$n"
      if ! "$ksc" -t python --read-write --outdir "$out/pyrw/$n" -I "$KST_DIR/formats" -I "$KST_DIR/formats/ks_path" -I "$extra" \
         "$ksy" > "$out/log/$n.ksc-python-rw.log" 2>&1; then
         msg=$(grep -v '^Picked up' "$out/log/$n.ksc-python-rw.log" | grep -m1 '[A-Za-z]' || true)
         printf '%s\n' "${msg:-no message}" > "$out/pyrw/$n/.rejected"
      fi
   fi
   # The packages that the Ada parser names and the description does not define are those of opaque types: the other
   # description of that name is generated as well, for both targets, next to the format
   withs=$(grep -h '^with [A-Z][A-Za-z0-9_]*;' "$out/gen/$n"/*.ads "$out/gen/$n"/*.adb | sed 's/^with \(.*\);/\1/' | sort -u)
   for w in $withs; do
      l=$(printf '%s' "$w" | tr 'A-Z' 'a-z')
      [ ! -f "$out/gen/$n/$l.ads" ] || continue
      sup=$KST_DIR/formats/$l.ksy
      [ -f "$sup" ] || sup=$extra/$l.ksy
      [ -f "$sup" ] || continue
      imp=(-I "$KST_DIR/formats" -I "$KST_DIR/formats/ks_path" -I "$extra")
      "$ksc" -t ada "${rw[@]}" --outdir "$out/gen/$n" "${imp[@]}" "$sup" > "$out/log/$n.ksc-$l.log" 2>&1 || true
      "$ksc" -t python --outdir "$out/py/$n" "${imp[@]}" "$sup" >> "$out/log/$n.ksc-$l.log" 2>&1 || true
      if [ "$write" -eq 1 ]; then
         "$ksc" -t python --read-write --outdir "$out/pyrw/$n" "${imp[@]}" "$sup" \
            >> "$out/log/$n.ksc-$l.log" 2>&1 || true
      fi
   done
   printf '%s\n%s\n' "$data" "$ksy" > "$out/gen/$n/.source"
}
export -f gen_one
export ksc out KST_DIR reuse extra write set build
printf '%s\n' "${names[@]}" | xargs -P "$jobs" -I{} bash -c 'gen_one {}'

generated=()
for n in "${names[@]}"; do
   [ -d "$out/gen/$n" ] && generated+=("$n")
done
echo "${#generated[@]} formats with both parsers"

# ------------------------------------------------------- 2. the dumps

step "generating the dump programs"
dumped=()
if [ ${#generated[@]} -gt 0 ]; then
   if [ "$reuse" -eq 0 ] || [ ! -d "$out/dump/${generated[0]}" ]; then
      ADA_DIFF_WRITE=$write ADA_DIFF_SET=$set ADA_DIFF_BUILD=$build java -cp "$classpath" io.kaitai.struct.testtranslator.specgenerators.AdaDiff \
         "$KST_DIR/formats:$extra" "$KST_DIR/formats/ks_path" "$out/dump" "${generated[@]}" > "$out/log/adadiff.log" 2>&1 \
         || { tail -20 "$out/log/adadiff.log"; exit 1; }
   fi
   for n in "${generated[@]}"; do
      if [ -f "$out/dump/$n/skipped" ]; then
         printf 'skipped\tno dump: %s\n' "$(cat "$out/dump/$n/skipped")" > "$out/status/$n"
      elif [ -f "$out/dump/$n/dump_$n.adb" ]; then
         dumped+=("$n")
      else
         printf 'skipped\tno dump program was generated\n' > "$out/status/$n"
      fi
   done
fi
echo "${#dumped[@]} dump programs generated"

# ---------------------------------------------------------- 3. the inputs

step "making the inputs ($inputs mutations of each data file)"
export out KST_DIR inputs
export DIFF_JOBS=$jobs
printf '%s\n' "${dumped[@]}" > "$out/dumped.txt"
"$py" -I - "$out" "$KST_DIR" "$inputs" "$reuse" "$py" <<'PY'
import concurrent.futures, os, random, re, subprocess, sys

out, kst, count, reuse, py = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4] == "1", sys.argv[5]
names = [l.strip() for l in open(os.path.join(out, "dumped.txt")) if l.strip()]

SPECIAL = [0x00, 0x01, 0x02, 0x03, 0x7F, 0x80, 0xFE, 0xFF]


def dictionary(path):
    """Numbers and strings of the description (magic numbers, `valid`, `contents`, case labels, enumeration values)
    as bytes: without them a mutation hardly ever finds the values that make a parser take another path"""
    text = open(path, errors="replace").read()
    toks = set()
    for m in re.finditer(r"\b0x[0-9a-fA-F_]+\b|\b\d+\b", text):
        try:
            v = int(m.group(0).replace("_", ""), 0)
        except ValueError:
            continue
        if v < 256:
            toks.add(bytes([v]))
        for w in (2, 4, 8):
            if v < 1 << (8 * w):
                toks.add(v.to_bytes(w, "little"))
                toks.add(v.to_bytes(w, "big"))
    for m in re.finditer(r"\"([^\"\n]{1,32})\"|'([^'\n]{1,32})'", text):
        toks.add((m.group(1) or m.group(2)).encode("utf-8", "replace"))
    return sorted(toks)[:400]


def mutate1(seed, rng, k, words, sweep):
    n = len(seed)
    b = bytearray(seed)
    # the first ones are fixed: they are the same for every format
    fixed = [
        lambda: b"",
        lambda: bytes(n),
        lambda: b"\xff" * n,
        lambda: seed[:-1],
        lambda: seed[: n // 2],
        lambda: seed + b"\x00",
        lambda: seed + seed,
        lambda: seed[1:],
    ]
    if k < len(fixed):
        return bytes(fixed[k]())
    kind = rng.choice(["flip", "byte", "byte", "byte", "trunc", "extend", "dup", "del", "ins", "zero", "ones", "bytes"] + ["word"] * 4 * bool(words) + ["sweep"] * 4)

    def pos():
        # many fields that matter (lengths, counts, selectors) are at the start
        if n == 0:
            return 0
        return rng.randrange(min(n, 16)) if rng.random() < 0.5 else rng.randrange(n)

    if n == 0:
        return bytes(rng.randrange(256) for _ in range(rng.randrange(1, 17)))
    if kind == "word":
        w = rng.choice(words)
        r = rng.random()
        i = 0 if r < 0.25 else rng.randrange(n + 1) if r < 0.4 else pos()
        if rng.random() < 0.7:
            b[i : i + len(w)] = w
        else:
            b[i:i] = w
        return bytes(b)
    if kind == "sweep":
        # every position of the data file gets its turn, so that no field is left out by chance
        b[sweep() % n] = rng.choice(SPECIAL) if rng.random() < 0.5 else rng.randrange(256)
        return bytes(b)
    if kind == "flip":
        for _ in range(rng.randrange(1, 4)):
            i = pos()
            b[i] ^= 1 << rng.randrange(8)
        return bytes(b)
    if kind == "byte":
        for _ in range(rng.randrange(1, 3)):
            b[pos()] = rng.choice(SPECIAL) if rng.random() < 0.7 else rng.randrange(256)
        return bytes(b)
    if kind == "bytes":
        i = pos()
        for j in range(i, min(n, i + rng.randrange(2, 9))):
            b[j] = rng.randrange(256)
        return bytes(b)
    if kind == "trunc":
        return seed[: rng.randrange(n)]
    if kind == "extend":
        m = rng.randrange(1, 33)
        return seed + (bytes(m) if rng.random() < 0.3 else bytes(rng.randrange(256) for _ in range(m)))
    if kind == "dup":
        i = rng.randrange(n)
        j = min(n, i + rng.randrange(1, 17))
        return seed[:j] + seed[i:j] + seed[j:]
    if kind == "del":
        i = rng.randrange(n)
        j = min(n, i + rng.randrange(1, 17))
        return seed[:i] + seed[j:]
    if kind == "ins":
        i = pos()
        return seed[:i] + bytes(rng.randrange(256) for _ in range(rng.randrange(1, 5))) + seed[i:]
    if kind == "zero":
        i = pos()
        j = min(n, i + rng.randrange(1, 9))
        b[i:j] = bytes(j - i)
        return bytes(b)
    i = pos()
    j = min(n, i + rng.randrange(1, 9))
    b[i:j] = b"\xff" * (j - i)
    return bytes(b)


def mutate(seed, rng, k, words, sweep):
    m = mutate1(seed, rng, k, words, sweep)
    if k >= 8:
        # several changes together: one of them often has to repair what another breaks
        for _ in range(rng.choice([0, 0, 1, 2])):
            m = mutate1(m, rng, k, words, sweep)
    return m


def limit():
    import resource
    resource.setrlimit(resource.RLIMIT_AS, (3 << 30, 3 << 30))


def signature(text):
    """What a dump shows of the shape of the value: the paths without element numbers, the chosen cases, the
    absent members; for a failure the kind of the exception"""
    lines = [l for l in text.split("\n")[1:] if l and not l.startswith("#")]
    if lines[:1] == ["FAILED"]:
        why = [l for l in text.split("\n") if l.startswith("#why ")]
        return ("FAILED", re.sub(r"[^A-Za-z_].*", "", why[0][5:]) if why else "")
    shape = set()
    for l in lines:
        path, _, value = l.partition(" = ")
        shape.add(re.sub(r"\[\d+\]", "[]", path) + (" " + value if path.endswith(".case") or value == "absent" else ""))
    return frozenset(shape)


def shapes(n, d, files):
    """The signature of the Python dump of each file, run in one process"""
    cmd = [py, os.path.join(out, "dump", n, "dump_" + n + ".py"), os.path.join(out, "py", n)] + files
    try:
        text = subprocess.run(cmd, cwd=d, capture_output=True, timeout=60, preexec_fn=limit).stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired:
        return {}
    res = {}
    for sect in text.split("@@ ")[1:]:
        name, _, rest = sect.partition("\n")
        res[name] = signature(sect)
    return res


def make(n):
    d = os.path.join(out, "inputs", n)
    if reuse and os.path.isdir(d) and os.listdir(d):
        return len(os.listdir(d))
    os.makedirs(d, exist_ok=True)
    data, ksy = open(os.path.join(out, "gen", n, ".source")).read().split("\n")[:2]
    seed = open(data, "rb").read()
    rng = random.Random("diff-python:" + n)
    words = dictionary(ksy)
    order = list(range(max(len(seed), 1)))
    rng.shuffle(order)
    turn = [0]

    def sweep():
        turn[0] += 1
        return order[turn[0] % len(order)]

    seen = {seed}
    with open(os.path.join(d, "seed.bin"), "wb") as f:
        f.write(seed)
    # The inputs come in batches of 25. A mutant whose Python dump has a shape that no earlier input had (another
    # chosen case, a member that is there or not, another kind of failure) becomes a seed of the later mutants,
    # which makes them go deeper into the structure than mutations of the data file alone
    corpus = [seed]
    shape_seen = set(shapes(n, d, ["seed.bin"]).values())
    k = made = tries = 0
    while made < count and tries < count * 20:
        batch = []
        while len(batch) < 25 and made + len(batch) < count and tries < count * 20:
            tries += 1
            if 8 <= k < 8 + min(len(seed), count * 2 // 3):
                # first every position of the data file (as far as two thirds of the inputs reach) is changed
                # on its own, in a random order, so that no field is missed
                i = order[k - 8]
                b = bytearray(seed)
                b[i] ^= rng.randrange(1, 256)
                m = bytes(b)
            else:
                base = seed if k < 8 or rng.random() < 0.4 else rng.choice(corpus)
                m = mutate(base, rng, k, words, sweep)
            k += 1
            if m in seen:
                continue
            seen.add(m)
            batch.append(m)
        files = []
        for m in batch:
            made += 1
            files.append("m%04d.bin" % made)
            with open(os.path.join(d, files[-1]), "wb") as f:
                f.write(m)
        for f, sig in shapes(n, d, files).items():
            if sig not in shape_seen:
                shape_seen.add(sig)
                corpus.append(open(os.path.join(d, f), "rb").read())
        if not batch:
            break
    return made + 1


with concurrent.futures.ThreadPoolExecutor(max_workers=int(os.environ.get("DIFF_JOBS", "2"))) as ex:
    total = sum(ex.map(make, names))
print(f"{total} inputs")
PY

# ------------------------------------------------------------ 4. the build

built=()
if [ ${#dumped[@]} -gt 0 ]; then
   step "building the Ada dump programs"
   : > "$out/build.log"
   remaining=("${dumped[@]}")
   # One project with a main for every format. A format whose program does not compile stops the
   # linking of the others, so those are left out and the build is repeated for the rest.
   for attempt in 1 2 3 4; do
      mains=$(printf '"dump_%s.adb", ' "${remaining[@]}")
      dirs=$(printf '"gen/%s", "dump/%s", ' $(for n in "${remaining[@]}"; do echo "$n" "$n"; done))
      dirs="$dirs\"$here/compiler/foreign\", "
      cat > "$out/diff.gpr" <<EOF
with "$here/kaitai_struct.gpr";
with "$here/kaitai_struct_files.gpr";

--  Generated by scripts/diff-python.sh: one main per format
project Diff is
   for Source_Dirs use (${dirs%, });
   for Object_Dir use "obj";
   for Exec_Dir use "bin";
   for Create_Missing_Dirs use "True";
   for Main use (${mains%, });

   package Compiler is
      for Default_Switches ("Ada") use ("-O1", "-g", "-gnat2012", "-gnata");
   end Compiler;
end Diff;
EOF
      # -k: keep going after errors; contracts of the library are checked, as in its own tests
      (cd "$out" && alr -C "$here" -n exec -- gprbuild -P "$out/diff.gpr" -p -k -j"$jobs" -XKAITAI_STRUCT_CONTRACTS=on) \
         > "$out/build.$attempt.log" 2>&1 || true
      cat "$out/build.$attempt.log" >> "$out/build.log"
      failing=$(grep -E '^[A-Za-z0-9_-]+\.ad[sb]:[0-9]+:[0-9]+: error' "$out/build.$attempt.log" | sed 's/\.ad[sb]:.*//' | sort -u || true)
      [ -n "$failing" ] || break
      next=()
      for n in "${remaining[@]}"; do
         bad=0
         for u in $failing; do
            if [ "$u" = "dump_$n" ] || [ -f "$out/gen/$n/$u.ads" ] || [ -f "$out/gen/$n/$u.adb" ]; then bad=1; fi
         done
         [ "$bad" -eq 1 ] || next+=("$n")
      done
      remaining=("${next[@]}")
      [ ${#remaining[@]} -gt 0 ] || break
   done
   for n in "${dumped[@]}"; do
      [ -x "$out/bin/dump_$n" ] && built+=("$n")
   done
fi
echo "${#built[@]} dump programs built"

# --------------------------------------- 5. the runs, comparison and report

step "running both programs on all inputs"
printf '%s\n' "${names[@]}" > "$out/names.txt"
printf '%s\n' "${dumped[@]}" > "$out/dumped.txt"
printf '%s\n' "${built[@]}" > "$out/built.txt"
printf '%s\n' "${KNOWN_DIFFERENCES[@]}" > "$out/known.txt"
printf '%s\n' ${KNOWN_WRITE_DIFFERENCES[@]+"${KNOWN_WRITE_DIFFERENCES[@]}"} > "$out/knownw.txt"
printf '%s\n' ${KNOWN_SET_DIFFERENCES[@]+"${KNOWN_SET_DIFFERENCES[@]}"} > "$out/knowns.txt"
"$py" -I - "$out" "$jobs" "$py" "$write" "$set" "$build" <<'PY'
import collections, concurrent.futures, os, re, shutil, subprocess, sys

out, jobs, py, write = sys.argv[1], int(sys.argv[2]), sys.argv[3], sys.argv[4] == "1"
set_mode = sys.argv[5] == "1"
build_mode = sys.argv[6] == "1"


def lines(name):
    p = os.path.join(out, name)
    return [l.rstrip("\n") for l in open(p) if l.strip()] if os.path.exists(p) else []


names = lines("names.txt")
dumped = set(lines("dumped.txt"))
built = set(lines("built.txt"))
known = [l.split("@@", 6) for l in lines("known.txt") if l.count("@@") >= 6]

status = {}
for n in names:
    p = os.path.join(out, "status", n)
    if os.path.exists(p):
        cls, detail = open(p).read().rstrip("\n").split("\t", 1)
        status[n] = (cls, detail)

# errors of the build, by format
build_log = open(os.path.join(out, "build.log"), errors="replace").read() if os.path.exists(os.path.join(out, "build.log")) else ""
errs = collections.defaultdict(list)
for line in build_log.splitlines():
    m = re.match(r"^([A-Za-z0-9_\-]+)\.(?:ads|adb):(\d+):(\d+): (error.*)$", line)
    if m:
        errs[m.group(1)].append(f"{m.group(1)}.ad?:{m.group(2)}: {m.group(4)}")
for n in names:
    if n in dumped and n not in built:
        units = {os.path.splitext(f)[0] for f in os.listdir(os.path.join(out, "gen", n)) if f.endswith((".ads", ".adb"))} | {"dump_" + n}
        es = [e for u in sorted(units) for e in errs.get(u, [])]
        status[n] = ("build failed", " / ".join(es[:3]) or "see build.log")


def limit():
    # a repetition of billions of elements must not take the machine down: 3 GiB for each program
    import resource
    resource.setrlimit(resource.RLIMIT_AS, (3 << 30, 3 << 30))


def run(cmd, cwd, timeout):
    try:
        r = subprocess.run(cmd, cwd=cwd, capture_output=True, timeout=timeout, preexec_fn=limit)
        return r.returncode, r.stdout.decode("utf-8", "replace"), r.stderr.decode("utf-8", "replace")
    except subprocess.TimeoutExpired as e:
        return 124, (e.stdout or b"").decode("utf-8", "replace"), "timeout"


def parse(text):
    """sections of a program: file -> (kind, lines, why)"""
    res = {}
    cur = None
    for l in text.split("\n"):
        if l.startswith("@@ "):
            cur = l[3:]
            res[cur] = ["OK", [], ""]
        elif cur is None or l == "":
            continue
        elif l == "FAILED":
            res[cur][0] = "FAILED"
        elif l.startswith("EXCEPTION"):
            res[cur][0] = "EXCEPTION"
            res[cur][2] = l
        elif l.startswith("#why "):
            res[cur][2] = (res[cur][2] + " " + l[5:]).strip()
        else:
            res[cur][1].append(l)
    return {k: tuple(v) for k, v in res.items()}


def run_side(cmd_for, files, cwd):
    """Runs one program on all files; those it did not get to are run one at a time"""
    rc, so, se = run(cmd_for(files), cwd, 120)
    res = parse(so)
    # the last section of a program that died is incomplete
    if rc != 0 and files:
        done = [f for f in files if f in res]
        if done and rc != 0:
            res.pop(done[-1], None)
    for f in files:
        if f not in res:
            rc1, so1, se1 = run(cmd_for([f]), cwd, 20)
            r1 = parse(so1)
            if f in r1 and rc1 == 0:
                res[f] = r1[f]
            else:
                res[f] = ("NORESULT", [], f"rc={rc1} " + ("timeout" if rc1 == 124 else (se1.strip().splitlines() or [""])[-1][:100]))
    return res


def process(n):
    d = os.path.join(out, "inputs", n)
    files = sorted(os.listdir(d))
    ada = run_side(lambda fs: [os.path.join(out, "bin", "dump_" + n)] + fs, files, d)
    pyr = run_side(lambda fs: [py, os.path.join(out, "dump", n, "dump_" + n + ".py"), os.path.join(out, "py", n)] + fs, files, d)
    wr = process_write(n, files, d, ada, pyr) if write else None
    if set_mode:
        wr["set"] = process_set(n, files, d)
    if build_mode:
        wr["build"] = process_build(n, files, d)
    return n, files, ada, pyr, wr


def process_build(n, files, d):
    """The runs of `--build`: the Ada program parses every input and builds the value again through the builders of its
    types from the accessors; the Ada and the Python dump programs run on the bytes that were built"""
    exe = os.path.join(out, "bin", "dump_" + n)
    bres = run_side(lambda fs: [exe, "--build"] + fs, files, d)
    bd = os.path.join(out, "built-bytes", n)
    os.makedirs(bd, exist_ok=True)
    bfiles = []
    for f in files:
        r = bres[f]
        if r[0] == "OK" and r[1] and r[1][0].startswith("BUILT "):
            with open(os.path.join(bd, f), "wb") as fh:
                fh.write(bytes.fromhex(r[1][0][6:]))
            bfiles.append(f)
    nwp = os.path.join(out, "dump", n, "notwritten.txt")
    seq = ["--seq"] if os.path.exists(nwp) and os.path.getsize(nwp) > 0 else []
    pydump = [py, os.path.join(out, "dump", n, "dump_" + n + ".py"), os.path.join(out, "py", n)]
    adad = run_side(lambda fs: [exe] + seq + fs, bfiles, bd) if bfiles else {}
    pyd = run_side(lambda fs: pydump + seq + fs, bfiles, bd) if bfiles else {}
    return dict(bres=bres, adad=adad, pyd=pyd)


def process_set(n, files, d):
    """The runs of `--set`: the Ada program parses every input, and for every field of the top-level type that has a
    setter and some values it sets, checks and (where `Check` holds) dumps and writes; the Python target assigns the same
    values to the same fields of the parsed object, checks (`_check`) and writes. The Ada and Python dumps run on the
    bytes that Ada wrote. -> {combination: dict}, where a combination is `file#N`"""
    exe = os.path.join(out, "bin", "dump_" + n)
    sd = os.path.join(out, "set", n)
    os.makedirs(sd, exist_ok=True)
    ada = {}
    for f in files:
        rc, so, se = run([exe, "--set", f], d, 60)
        sec = parse(so)
        if f in sec or any(k.startswith(f + "#") for k in sec):
            ada[f] = sec
        else:
            ada[f] = {f: ("NORESULT", [], f"rc={rc} " + (se.strip().splitlines() or [""])[-1][:100])}
    combos = {}
    spec = []
    for f in files:
        for key, (kind, ls, why) in ada[f].items():
            if key == f:
                combos[key] = dict(file=f, parse=ls[0] if ls else "", kind=kind, why=why)
                continue
            c = dict(file=f, kind=kind, why=why, field="", ftype="", value="", result="", dump=None, dfail="")
            k = key[len(f) + 1:]
            for l in ls:
                if l.startswith("FIELD "):
                    parts = l[6:].split(" ")
                    c["field"], c["ftype"] = parts[0], parts[1]
                    c["derived"] = [d for d in (parts[2] if len(parts) > 2 else "").split(",") if d]
                elif l.startswith("VALUE "):
                    c["value"] = l[6:]
                elif l.startswith("RESULT "):
                    c["result"] = l[7:]
            if "DUMPBEGIN" in ls and "DUMPEND" in ls:
                body = ls[ls.index("DUMPBEGIN") + 1:ls.index("DUMPEND")]
                if body and body[0].startswith("FAILED "):
                    c["dfail"] = body[0]
                else:
                    c["dump"] = body
            combos[key] = c
            spec.append("\t".join([f, k, c["field"], c["ftype"], c["value"]]))
    wdir = os.path.join(out, "set", n, "written")
    os.makedirs(wdir, exist_ok=True)
    wnames = []
    for key, c in combos.items():
        if c.get("result", "").startswith("WRITTEN "):
            fn = key.replace("#", "_") + ".bin"
            with open(os.path.join(wdir, fn), "wb") as fh:
                fh.write(bytes.fromhex(c["result"][8:]))
            c["written"] = fn
            wnames.append(fn)
    exe_args = [exe, "--seq"]
    pydump = [py, os.path.join(out, "dump", n, "dump_" + n + ".py"), os.path.join(out, "py", n), "--seq"]
    adad = run_side(lambda fs: exe_args + fs, wnames, wdir) if wnames else {}
    pyd = run_side(lambda fs: pydump + fs, wnames, wdir) if wnames else {}
    pys = {}
    rej = os.path.join(out, "pyrw", n, ".rejected")
    if spec and not os.path.exists(rej) and os.path.isdir(os.path.join(out, "pyrw", n)):
        sp = os.path.join(sd, "spec.tsv")
        with open(sp, "w") as fh:
            fh.write("\n".join(spec) + "\n")
        rc, so, se = run([py, os.path.join(out, "dump", n, "write_" + n + ".py"), os.path.join(out, "pyrw", n), "--set", sp], d, 300)
        pys = parse(so)
    return dict(combos=combos, adad=adad, pyd=pyd, pys=pys)


def process_write(n, files, d, ada, pyr):
    """The runs of `--write`: Ada writes every input it parses; Python (read-write classes) parses, checks and writes
    every input; the Ada and the Python dump programs and the Ada writer run on the bytes that Ada wrote. The dumps
    that are compared leave out the members that `Write` does not give back (`--seq`); for a format that has none
    they are the dumps of the parse comparison"""
    exe = os.path.join(out, "bin", "dump_" + n)
    adaw = run_side(lambda fs: [exe, "--write"] + fs, files, d)
    rej = os.path.join(out, "pyrw", n, ".rejected")
    if os.path.exists(rej):
        pyw = None
        pyw_why = open(rej).read().strip()
    elif not os.path.isdir(os.path.join(out, "pyrw", n)):
        pyw, pyw_why = None, "no read-write classes of the Python target"
    else:
        pyw = run_side(lambda fs: [py, os.path.join(out, "dump", n, "write_" + n + ".py"), os.path.join(out, "pyrw", n)] + fs, files, d)
        pyw_why = ""
    wd = os.path.join(out, "written", n)
    os.makedirs(wd, exist_ok=True)
    wfiles = []
    for f in files:
        r = adaw[f]
        if r[0] == "OK" and r[1] and r[1][0].startswith("WRITTEN "):
            with open(os.path.join(wd, f), "wb") as fh:
                fh.write(bytes.fromhex(r[1][0][8:]))
            wfiles.append(f)
    nwp = os.path.join(out, "dump", n, "notwritten.txt")
    has_nw = os.path.exists(nwp) and os.path.getsize(nwp) > 0
    pydump = [py, os.path.join(out, "dump", n, "dump_" + n + ".py"), os.path.join(out, "py", n)]
    seq = ["--seq"] if has_nw else []
    if wfiles:
        if has_nw:
            adas_in = run_side(lambda fs: [exe, "--seq"] + fs, wfiles, d)
            pys_in = run_side(lambda fs: pydump + ["--seq"] + fs, wfiles, d)
        else:
            adas_in = {f: ada[f] for f in wfiles}
            pys_in = {f: pyr[f] for f in wfiles}
        adad = run_side(lambda fs: [exe] + seq + fs, wfiles, wd)
        pyd = run_side(lambda fs: pydump + seq + fs, wfiles, wd)
        adaw2 = run_side(lambda fs: [exe, "--write"] + fs, wfiles, wd)
    else:
        adas_in = pys_in = adad = pyd = adaw2 = {}
    # Where the bytes of Python differ from those of Ada: does Python's output mean the same value? Its dump (parsed by
    # Python) is compared with the dump of the input, so that a difference in bytes that the parsers ignore (the padding
    # after a terminator) is told from a difference in the value
    pyd_py = {}
    if pyw is not None and wfiles:
        pdir = os.path.join(out, "written-py", n)
        os.makedirs(pdir, exist_ok=True)
        pfiles = []
        for f in wfiles:
            r = pyw[f]
            pl = r[1][0] if r[0] == "OK" and r[1] else ""
            if pl.startswith("WRITTEN ") and pl[8:] != adaw[f][1][0][8:]:
                with open(os.path.join(pdir, f), "wb") as fh:
                    fh.write(bytes.fromhex(pl[8:]))
                pfiles.append(f)
        if pfiles:
            pyd_py = run_side(lambda fs: pydump + seq + fs, pfiles, pdir)
    return dict(adaw=adaw, pyw=pyw, pyw_why=pyw_why, adas_in=adas_in, pys_in=pys_in, adad=adad, pyd=pyd, adaw2=adaw2, pyd_py=pyd_py)


def norm(line):
    """path of a line without the numbers of elements"""
    return re.sub(r"\[\d+\]", "[]", line.split(" = ", 1)[0])


def classify(n, f, a, p):
    """-> (class, detail, first differing line)"""
    ak, al, aw = a
    pk, pl, pw = p
    if ak == "EXCEPTION":
        return "ada-exception", aw, ""
    if ak == "NORESULT":
        return "no-result", f"Ada: {aw}; Python: {pw}".strip(), ""
    if (pk == "NORESULT" and "timeout" in pw) or (pk == "FAILED" and pw.startswith("MemoryError")):
        # Python is slow or runs out of memory where Ada gives up early (a repetition of billions of empty elements)
        return "py-timeout", f"Ada: {ak}; Python: {pw}", ""
    if pk == "NORESULT":
        return "no-result", f"Ada: {aw}; Python: {pw}".strip(), ""
    if ak == "FAILED" and pk == "FAILED":
        if "dump too large" in aw and "dump too large" in pw:
            return "capped", "", ""
        return "same-failed", "", ""
    if ak == "FAILED":
        return "ada-fails", aw, ""
    if pk == "FAILED":
        return "py-fails", pw, ""
    if al == pl:
        return "same-ok", "", ""
    for i in range(max(len(al), len(pl))):
        x = al[i] if i < len(al) else "(end of the dump)"
        y = pl[i] if i < len(pl) else "(end of the dump)"
        if x != y:
            return "value", f"Ada: {x}  /  Python: {y}", f"line {i + 1}: Ada `{x}`, Python `{y}`"
    return "value", "", ""


def outside_s64(aw, plines):
    m = re.match(r"undefined (\S+)$", aw)
    if not m:
        return False
    for l in plines:
        path, _, value = l.partition(" = ")
        if path == m.group(1):
            try:
                return not -(1 << 63) <= int(value) < (1 << 63)
            except ValueError:
                return False
    return False


def float_limit(plines):
    """Whether the Python dump has a float that is infinity, not-a-number or above 2**500 (a float is its bits in hex, or `nan`)"""
    import struct
    for l in plines:
        v = l.partition(" = ")[2]
        if v == "nan":
            return True
        if len(v) in (8, 16):
            try:
                x = struct.unpack(">f" if len(v) == 8 else ">d", bytes.fromhex(v))[0]
            except (ValueError, struct.error):
                continue
            if x != x or abs(x) > 2.0 ** 500:
                return True
    return False


def value_of(plines, path, test):
    """Whether the Python dump has the integer `path` and `test` holds for it"""
    for l in plines:
        p, _, value = l.partition(" = ")
        if p == path:
            try:
                return test(int(value))
            except ValueError:
                return False
    return False


def known_id(n, cls, aw, pw, plines=()):
    for kid, kcls, kfmt, kada, kpy, why, check in known:
        if kcls == cls and re.fullmatch(kfmt, n) and re.search(kada, aw) and re.search(kpy, pw):
            if check == "outside-s64" and not outside_s64(aw, plines):
                continue
            if check == "float-limit" and not float_limit(plines):
                continue
            if check == "x-expr-b-not-positive" and not value_of(plines, "r.b", lambda v: v <= 0):
                continue
            if check == "rotate-key-beyond-7" and not value_of(plines, "r.key", lambda v: v >= 8):
                continue
            return kid
    return None


work = sorted(built)
results = {}
wresults = {}
with concurrent.futures.ThreadPoolExecutor(max_workers=jobs) as ex:
    for n, files, ada, pyr, wr in ex.map(process, work):
        results[n] = (files, ada, pyr)
        wresults[n] = wr

per = {}
groups = collections.OrderedDict()
known_counts = collections.Counter()
known_detail = collections.Counter()
known_why = {}
for n in work:
    files, ada, pyr = results[n]
    c = collections.Counter()
    leaves_seed = leaves = 0
    ok_ada = ok_py = 0
    for f in files:
        a, p = ada[f], pyr[f]
        cls, detail, first = classify(n, f, a, p)
        if a[0] == "OK":
            ok_ada += 1
        if p[0] == "OK":
            ok_py += 1
        if cls == "same-ok":
            leaves += len(a[1])
            if f == "seed.bin":
                leaves_seed = len(a[1])
        if cls in ("ada-fails", "py-fails", "value"):
            # for values that differ, the entry is matched against the first difference
            kid = known_id(n, cls, first if cls == "value" else a[2], p[2], p[1])
            if kid is not None:
                c["known"] += 1
                known_counts[kid] += 1
                known_detail[(kid, n, re.sub(r"\d+", "N", (a[2] if cls == "ada-fails" else p[2]))[:90])] += 1
                continue
        c[cls] += 1
        if cls not in ("same-ok", "same-failed", "capped"):
            # inputs with the same cause are one group: the class, the path of the first difference and the reason
            if cls == "value":
                key = (n, cls, norm(first.split("Ada `")[1].split("`, Python")[0]) if "Ada `" in first else first)
            elif cls == "ada-fails":
                key = (n, cls, re.sub(r"\d+", "N", a[2]))
            elif cls == "py-fails":
                key = (n, cls, re.sub(r"\d+", "N", p[2])[:80])
            else:
                key = (n, cls, re.sub(r"\d+", "N", a[2] if cls == "ada-exception" else detail)[:80])
            g = groups.setdefault(key, {"files": [], "detail": detail, "first": first, "cls": cls})
            g["files"].append(f)
    per[n] = dict(c=c, files=len(files), leaves_seed=leaves_seed, leaves=leaves, ok_ada=ok_ada, ok_py=ok_py)

# the dumps of the differences
shutil.rmtree(os.path.join(out, "diffs"), ignore_errors=True)
for key, g in groups.items():
    n = key[0]
    files, ada, pyr = results[n]
    d = os.path.join(out, "diffs", n)
    os.makedirs(d, exist_ok=True)
    for f in g["files"]:
        base = f[:-4]
        a, p = ada[f], pyr[f]
        with open(os.path.join(d, base + ".ada"), "w") as fh:
            fh.write(a[0] + "\n" + a[2] + "\n" + "\n".join(a[1]) + "\n")
        with open(os.path.join(d, base + ".py"), "w") as fh:
            fh.write(p[0] + "\n" + p[2] + "\n" + "\n".join(p[1]) + "\n")
        shutil.copy(os.path.join(out, "inputs", n, f), os.path.join(d, f))

ncls = ["same-ok", "same-failed", "capped", "py-timeout", "known", "value", "ada-fails", "py-fails", "ada-exception", "no-result"]
label = {
    "same-ok": "same dump", "same-failed": "both fail", "capped": "dump over the limit", "py-timeout": "Python timeout or memory", "known": "known", "value": "values differ",
    "ada-fails": "only Ada fails", "py-fails": "only Python fails", "ada-exception": "Ada exception", "no-result": "no result",
}
tot = collections.Counter()
for n in work:
    tot.update(per[n]["c"])
bad_inputs = sum(tot[c] for c in ("value", "ada-fails", "py-fails", "ada-exception", "no-result"))
build_failed = [n for n in names if status.get(n, ("",))[0] == "build failed"]
skipped = [n for n in names if status.get(n, ("",))[0] == "skipped"]
allinputs = sum(per[n]["files"] for n in work)

with open(os.path.join(out, "results.md"), "w") as f:
    f.write("# Ada parsers against Python parsers of the same compiler\n\n")
    f.write(f"{len(names)} formats: {len(work)} compared, {len(skipped)} skipped, {len(build_failed)} failed to build.\n")
    f.write(f"{allinputs} inputs in all, {sum(per[n]['ok_ada'] for n in work)} parsed by Ada, {sum(per[n]['ok_py'] for n in work)} parsed by Python, ")
    f.write(f"{sum(per[n]['leaves'] for n in work)} leaves compared in inputs with the same dump.\n\n")
    f.write("| Class | Inputs |\n|---|---|\n")
    for c in ncls:
        f.write(f"| {label[c]} | {tot[c]} |\n")
    f.write(f"| total | {allinputs} |\n\n")
    if known_counts:
        f.write("## Known differences\n\n| Id | Inputs | Reason |\n|---|---|---|\n")
        for kid, _, _, _, _, why, _ in known:
            f.write(f"| {kid} | {known_counts[kid]} | {why} |\n")
        f.write("\nWhere they were found:\n\n| Id | Format | Failure | Inputs |\n|---|---|---|---|\n")
        for (kid, n, why), cnt in sorted(known_detail.items()):
            f.write(f"| {kid} | {n} | `{why}` | {cnt} |\n")
        f.write("\n")
    f.write("## Formats\n\n")
    f.write("| Format | Inputs | Ada ok | Python ok | Leaves (seed) | Leaves (all same) | same | known | different | exception | no result |\n|---|---|---|---|---|---|---|---|---|---|---|\n")
    for n in work:
        p = per[n]
        c = p["c"]
        diff = c["value"] + c["ada-fails"] + c["py-fails"]
        f.write(f"| {n} | {p['files']} | {p['ok_ada']} | {p['ok_py']} | {p['leaves_seed']} | {p['leaves']} | {c['same-ok'] + c['same-failed'] + c['capped']} | {c['known']} | {diff} | {c['ada-exception']} | {c['no-result']} |\n")
    f.write("\n## Skipped and failed formats\n\n| Format | Result | Reason |\n|---|---|---|\n")
    reasons = collections.Counter()
    for n in names:
        if n in status:
            cls, detail = status[n]
            f.write(f"| {n} | {cls} | {detail.replace('|', chr(92) + '|')} |\n")
    f.write("\n## Differences\n\n")
    if not groups:
        f.write("None.\n")
    for key, g in groups.items():
        n = key[0]
        files, ada, pyr = results[n]
        best = min(g["files"], key=lambda x: (os.path.getsize(os.path.join(out, "inputs", n, x)), x))
        data = open(os.path.join(out, "inputs", n, best), "rb").read()
        f.write(f"### {n}: {label[g['cls']]}: {g['first'] or g['detail']}\n\n")
        f.write(f"- inputs: {len(g['files'])} ({', '.join(g['files'][:6])}{', ...' if len(g['files']) > 6 else ''}), kept in `diffs/{n}/`\n")
        f.write(f"- smallest: `{best}`, {len(data)} bytes: `{data.hex() if len(data) <= 96 else data[:96].hex() + '...'}`\n")
        f.write(f"- Ada: {ada[best][0]} {ada[best][2]}; Python: {pyr[best][0]} {pyr[best][2]}\n\n")

print()
print(f"formats: {len(names)}, compared {len(work)}, skipped {len(skipped)}, build failed {len(build_failed)}")
print(f"inputs: {allinputs}; parsed by Ada {sum(per[n]['ok_ada'] for n in work)}, by Python {sum(per[n]['ok_py'] for n in work)}")
print(f"leaves compared (inputs with the same dump): {sum(per[n]['leaves'] for n in work)}")
for c in ncls:
    print(f"  {label[c]:18} {tot[c]:6}")
for kid, cnt in known_counts.items():
    print(f"    known {kid}: {cnt}")
for key, g in groups.items():
    print(f"  DIFF {key[0]}: {label[g['cls']]}: {(g['first'] or g['detail'])[:140]} ({len(g['files'])} inputs)")
for n in build_failed:
    print(f"  BUILD FAILED {n}: {status[n][1][:150]}")
# ------------------------------------------------------------------ Write (--write)

write_bad = 0
if write:
    known_w = [l.split("@@", 5) for l in lines("knownw.txt") if l.count("@@") >= 5]
    WCHECKS = ["write", "ada-reread", "py-reread", "idempotent", "py-bytes"]

    def first_diff_lines(x, y):
        for i in range(max(len(x), len(y))):
            u = x[i] if i < len(x) else "(end of the dump)"
            v = y[i] if i < len(y) else "(end of the dump)"
            if u != v:
                return f"line {i + 1}: {u} / {v}"
        return ""

    def first_diff_bytes(x, y, nx="Ada", ny="Python"):
        if x == y:
            return ""
        for i in range(min(len(x), len(y))):
            if x[i] != y[i]:
                return f"offset {i}: {nx} {x[i]:02x}, {ny} {y[i]:02x}"
        return f"length: {nx} {len(x)}, {ny} {len(y)}"

    def has_not_written(n):
        p = os.path.join(out, "dump", n, "notwritten.txt")
        return os.path.exists(p) and os.path.getsize(p) > 0

    def known_write_id(n, check, detail, shorter=False, inst_fails=False):
        for kid, kcheck, kfmt, kdet, why, test in known_w:
            if kcheck == check and re.fullmatch(kfmt, n) and re.search(kdet, detail):
                if test == "has-not-written" and not has_not_written(n):
                    continue
                if test == "output-shorter" and not shorter:
                    continue
                if test == "instance-fails" and not inst_fails:
                    continue
                if test == "ada-longer":
                    m = re.search(r"length: Ada ([0-9]+), Python ([0-9]+)", detail)
                    if not m or int(m.group(1)) <= int(m.group(2)):
                        continue
                return kid
        return None

    wtot = {c: collections.Counter() for c in WCHECKS}
    seed_kind = {}
    wform = {}
    wgroups = collections.OrderedDict()
    wknown = collections.Counter()
    wknown_where = collections.Counter()
    wskips = collections.Counter()
    exclusions = collections.Counter()
    for n in work:
        files, ada, pyr = results[n]
        wr = wresults[n]
        st = collections.Counter()
        for f in files:
            data = open(os.path.join(out, "inputs", n, f), "rb").read()
            a, p = ada[f], pyr[f]
            aw = wr["adaw"][f]
            res = {}
            # the Ada and the Python dump of the input without the members that Write does not give back
            a_seq, p_seq = wr["adas_in"].get(f, a), wr["pys_in"].get(f, p)
            # the Ada dump (the parse comparison of the normal run) and the writer must agree whether the input parses
            if aw[0] in ("EXCEPTION", "NORESULT"):
                res["write"] = ("diff", ("Ada exception: " if aw[0] == "EXCEPTION" else "no result: ") + aw[2][:100])
            else:
                line = aw[1][0] if aw[1] else ""
                dump_parsed = None if a[0] not in ("OK", "FAILED") else (a[0] == "OK" or not a[2].startswith("parse "))
                if line.startswith("NOPARSE"):
                    st["not parsed"] += 1
                    if dump_parsed:
                        res["write"] = ("diff", "the dump program parsed the input and the writer did not: " + line)
                    else:
                        continue
                elif dump_parsed is False:
                    res["write"] = ("diff", "the dump program did not parse the input and the writer did: " + line[:60])
                elif line.startswith("WRITEFAIL"):
                    res["write"] = ("diff", "write failed: " + line[10:])
                elif not line.startswith("WRITTEN "):
                    res["write"] = ("diff", "unexpected output of the writer: " + line[:60])
                else:
                    res["write"] = ("ok", "")
            st["parsed"] += 1
            wbytes = None
            if res["write"][0] == "ok":
                wbytes = bytes.fromhex(aw[1][0][8:])
                kind = "exact" if wbytes == data else "prefix" if data.startswith(wbytes) else "canonical"
                st[kind] += 1
                if f == "seed.bin":
                    seed_kind[n] = kind
                d2 = wr["adad"].get(f)
                if a[0] == "OK" and a_seq[0] == "OK":
                    exclusions["left out"] += len(a[1]) - len(a_seq[1])
                if a_seq[0] == "OK":
                    if d2 is None or d2[0] != "OK":
                        res["ada-reread"] = ("diff", "Ada dump of the written bytes: " + (d2[0] + " " + d2[2] if d2 else "none"))
                    else:
                        exclusions["compared"] += len(a_seq[1])
                        res["ada-reread"] = ("ok", "") if a_seq[1] == d2[1] else ("diff", first_diff_lines(a_seq[1], d2[1]))
                else:
                    res["ada-reread"] = ("skip", "the Ada dump of the input fails")
                if a_seq[0] == "OK" and p_seq[0] == "OK" and a_seq[1] == p_seq[1]:
                    pd = wr["pyd"].get(f)
                    if pd is None or pd[0] != "OK":
                        res["py-reread"] = ("diff", "Python cannot read what Ada wrote: " + (pd[0] + " " + pd[2] if pd else "none")[:100])
                    else:
                        res["py-reread"] = ("ok", "") if a_seq[1] == pd[1] else ("diff", first_diff_lines(a_seq[1], pd[1]))
                else:
                    res["py-reread"] = ("skip", "the parsers do not agree on the input")
                w2 = wr["adaw2"].get(f)
                if w2 is not None and w2[0] == "OK" and w2[1] and w2[1][0] == aw[1][0]:
                    res["idempotent"] = ("ok", "")
                elif w2 is None or w2[0] != "OK" or not w2[1]:
                    res["idempotent"] = ("diff", "the second write: " + ((w2[0] + " " + w2[2]) if w2 else "none"))
                elif not w2[1][0].startswith("WRITTEN "):
                    res["idempotent"] = ("diff", "the second write: " + w2[1][0][:60])
                else:
                    res["idempotent"] = ("diff", first_diff_bytes(wbytes, bytes.fromhex(w2[1][0][8:]), "first", "second"))
                # the bytes of the Python target
                if wr["pyw"] is None:
                    res["py-bytes"] = ("skip", "Python: " + wr["pyw_why"][:80])
                else:
                    r = wr["pyw"][f]
                    pl = r[1][0] if r[1] else ""
                    if r[0] in ("EXCEPTION", "NORESULT"):
                        res["py-bytes"] = ("diff", "Python writer: " + r[0] + " " + r[2][:80])
                    elif pl.startswith("NOPARSE"):
                        res["py-bytes"] = ("skip", "Python does not parse the input")
                    elif pl.startswith("WRITTEN "):
                        pb = bytes.fromhex(pl[8:])
                        if pb == wbytes:
                            res["py-bytes"] = ("ok", "")
                        else:
                            if has_not_written(n) and len(pb) > len(wbytes) and pb[: len(wbytes)] == wbytes:
                                # Python writes the parse instances after the end of the seq: what Ada wrote is its beginning
                                how = f"length: Ada {len(wbytes)}, Python {len(pb)} (the beginning is equal)"
                            else:
                                how = first_diff_bytes(wbytes, pb)
                            pd2 = wr["pyd_py"].get(f)
                            if a_seq[0] != "OK":
                                what = "value not compared, the dump of the input fails"
                            elif res["ada-reread"][0] != "ok":
                                # Ada's own bytes do not mean the value: never an explanation by the other bytes
                                what = "ANOTHER VALUE in the bytes of Ada"
                            elif pd2 is None or pd2[0] != "OK":
                                what = "Python cannot read its own bytes: " + (pd2[0] + " " + pd2[2] if pd2 else "none")[:60]
                            elif pd2[1] == a_seq[1]:
                                what = "same value"
                            else:
                                what = "ANOTHER VALUE in the bytes of Python (" + first_diff_lines(a_seq[1], pd2[1])[:80] + ")"
                            res["py-bytes"] = ("diff", what + ", other bytes: " + how)
                    else:
                        res["py-bytes"] = ("skip", "Python cannot write: " + re.sub(r"\d+", "N", pl)[:70])
            for c, (status, detail) in res.items():
                if status == "diff":
                    # the input parses, but a parse instance does not: the dumps of both targets fail at a member
                    inst_fails = a[0] == "FAILED" and not a[2].startswith("parse ") and p[0] == "FAILED"
                    kid = known_write_id(n, c, detail, wbytes is not None and len(wbytes) < len(data), inst_fails)
                    if kid is not None:
                        wtot[c]["known"] += 1
                        wknown[kid] += 1
                        wknown_where[(kid, n)] += 1
                        st["known"] += 1
                        continue
                    wtot[c]["different"] += 1
                    st[c + " different"] += 1
                    key = (n, c, re.sub(r"\d+", "N", detail)[:100])
                    g = wgroups.setdefault(key, {"files": [], "detail": detail, "check": c})
                    g["files"].append(f)
                elif status == "skip":
                    wtot[c]["skipped"] += 1
                    wskips[(c, re.sub(r"[0-9a-f]{16,}", "...", detail))] += 1
                else:
                    wtot[c]["ok"] += 1
                    st[c + " ok"] += 1
        wform[n] = st

    # the data of the differences
    for key, g in wgroups.items():
        n = key[0]
        d = os.path.join(out, "diffs-write", n)
        os.makedirs(d, exist_ok=True)
        wr = wresults[n]
        for f in g["files"]:
            base = f[:-4]
            shutil.copy(os.path.join(out, "inputs", n, f), os.path.join(d, base + ".in"))
            with open(os.path.join(d, base + ".ada"), "w") as fh:
                fh.write("\n".join(wr["adaw"][f][1]) + "\n" + wr["adaw"][f][2] + "\n")
            if wr["pyw"] is not None:
                with open(os.path.join(d, base + ".py"), "w") as fh:
                    fh.write("\n".join(wr["pyw"][f][1]) + "\n" + wr["pyw"][f][2] + "\n")

    wbad = sum(len(g["files"]) for g in wgroups.values())
    write_bad = wbad
    with open(os.path.join(out, "results.md"), "a") as f:
        f.write("\n## Write\n\n")
        f.write("The Ada parsers are generated with `--read-write`; the Python classes too. For every input that the Ada "
                "parser accepts: Ada writes it; the Ada and the Python dump of the bytes Ada wrote equal the Ada dump of the "
                "input (without the members that `Write` does not give back); writing them again gives the same bytes; and "
                "where the Python target can write the input, its bytes equal Ada's.\n\n")
        tp = sum(wform[n]["parsed"] for n in work)
        f.write(f"{len(work)} formats, {tp} inputs parsed by Ada, of {sum(len(results[n][0]) for n in work)} (the others are "
                f"not written). Bytes written: ")
        f.write(", ".join(f"{k} {sum(wform[n][k] for n in work)}" for k in ("exact", "prefix", "canonical")))
        f.write(" (exact: the input; prefix: the input without the data after the value; canonical: another form of "
                "the same value).\n\n")
        f.write("| Check | ok | known | different | skipped |\n|---|---|---|---|---|\n")
        for c in WCHECKS:
            t = wtot[c]
            f.write(f"| {c} | {t['ok']} | {t['known']} | {t['different']} | {t['skipped']} |\n")
        f.write(f"\nLines of the dumps compared: {exclusions['compared']}; left out as members that `Write` does not give "
                f"back (parse instances and what depends on them; counted in the inputs where the plain dump works): "
                f"{exclusions['left out']}.\n\n")
        if known_w:
            f.write("### Known differences of the writers\n\n| Id | Inputs | Reason |\n|---|---|---|\n")
            for kid, kcheck, kfmt, kdet, why, test in known_w:
                f.write(f"| {kid} | {wknown[kid]} | {why} |\n")
            f.write("\nWhere they were found:\n\n| Id | Format | Inputs |\n|---|---|---|\n")
            for (kid, n), cnt in sorted(wknown_where.items()):
                f.write(f"| {kid} | {n} | {cnt} |\n")
            f.write("\n")
        f.write("### Skipped checks\n\n| Check | Reason | Inputs |\n|---|---|---|\n")
        for (c, why), cnt in sorted(wskips.items()):
            f.write(f"| {c} | {why.replace('|', chr(92) + '|')} | {cnt} |\n")
        f.write("\n### Formats\n\n")
        f.write("| Format | Data file | Parsed | exact | prefix | canonical | write | ada-reread | py-reread | idempotent | py-bytes same | known | different |\n"
                "|---|---|---|---|---|---|---|---|---|---|---|---|---|\n")
        for n in work:
            s_ = wform[n]
            diffs = sum(s_[c + " different"] for c in WCHECKS)
            f.write(f"| {n} | {seed_kind.get(n, 'not written')} | {s_['parsed']} | {s_['exact']} | {s_['prefix']} | {s_['canonical']} | {s_['write ok']} | "
                    f"{s_['ada-reread ok']} | {s_['py-reread ok']} | {s_['idempotent ok']} | {s_['py-bytes ok']} | {s_['known']} | {diffs} |\n")
        f.write("\n### Differences of the writers\n\n")
        if not wgroups:
            f.write("None.\n")
        for key, g in wgroups.items():
            n = key[0]
            best = min(g["files"], key=lambda x: (os.path.getsize(os.path.join(out, "inputs", n, x)), x))
            data = open(os.path.join(out, "inputs", n, best), "rb").read()
            f.write(f"#### {n}: {g['check']}: {g['detail']}\n\n")
            f.write(f"- inputs: {len(g['files'])} ({', '.join(g['files'][:6])}{', ...' if len(g['files']) > 6 else ''}), kept in `diffs-write/{n}/`\n")
            f.write(f"- smallest: `{best}`, {len(data)} bytes: `{data.hex() if len(data) <= 96 else data[:96].hex() + '...'}`\n\n")

    print()
    print("write: " + ", ".join(f"{k} {sum(wform[n][k] for n in work)}" for k in ("parsed", "exact", "prefix", "canonical")))
    for c in WCHECKS:
        t = wtot[c]
        print(f"  {c:12} ok {t['ok']:6}  known {t['known']:5}  different {t['different']:5}  skipped {t['skipped']:6}")
    print(f"  dump lines compared {exclusions['compared']}, left out (not written members) {exclusions['left out']}")
    for kid, cnt in wknown.items():
        print(f"    known {kid}: {cnt}")
    for key, g in wgroups.items():
        print(f"  WRITE DIFF {key[0]}: {g['check']}: {g['detail'][:140]} ({len(g['files'])} inputs)")

# ------------------------------------------------------------------ Setters (--set)

set_bad = 0
if set_mode:
    known_s = [l.split("@@", 4) for l in lines("knowns.txt") if l.count("@@") >= 4]
    SCHECKS = ["write", "reread", "input", "py-reread", "py-check", "py-bytes"]
    stot = {c: collections.Counter() for c in SCHECKS}
    sform = {}
    sgroups = collections.OrderedDict()
    sknown = collections.Counter()
    scount = collections.Counter()

    def known_set_id(n, check, detail):
        for kid, kcheck, kfmt, kdet, why in known_s:
            if kcheck == check and re.fullmatch(kfmt, n) and re.search(kdet, detail):
                return kid
        return None

    def member_of(line):
        m = re.match(r"r\.([^.\[ ]+)", line)
        return m.group(1) if m else None

    for n in work:
        sr = wresults[n]["set"]
        wr = wresults[n]
        files, ada, pyr = results[n]
        seqf = set(lines(os.path.join("dump", n, "seqfields.txt")))
        st = collections.Counter()
        for key, c in sr["combos"].items():
            if "field" not in c:
                if c["kind"] != "OK":
                    st["no result"] += 1
                    stot["write"]["different"] += 1
                    sgroups.setdefault((n, "write", "Ada: " + c["why"][:80]), {"files": [], "detail": "Ada set program: " + c["why"][:100], "check": "write"})["files"].append(key)
                else:
                    st["not parsed"] += 1
                continue
            f = c["file"]
            st["combinations"] += 1
            res = {}
            holds = c["result"] != "NOCHECK"
            if c["kind"] != "OK":
                res["write"] = ("diff", "Ada: " + c["kind"] + " " + c["why"][:100])
            elif not holds:
                st["check fails"] += 1
            else:
                st["check holds"] += 1
                if not c["result"].startswith("WRITTEN "):
                    res["write"] = ("diff", "Check holds and Write fails: " + c["result"])
                else:
                    res["write"] = ("ok", "")
                    st["written"] += 1
                    data = open(os.path.join(out, "inputs", n, f), "rb").read()
                    a_seq = wr["adas_in"].get(f, ada[f])
                    rd = sr["adad"].get(c["written"])
                    if c["dump"] is None:
                        res["reread"] = ("skip", "the dump of the value that was set fails: " + c["dfail"][:60])
                    elif rd is None or rd[0] != "OK":
                        res["reread"] = ("diff", "Ada dump of the written bytes: " + (rd[0] + " " + rd[2] if rd else "none")[:100])
                    else:
                        res["reread"] = ("ok", "") if c["dump"] == rd[1] else ("diff", first_diff_lines(c["dump"], rd[1]) + f"  [set {c['field']} = {c['value']}]")
                    # what was not set is as in the input: the dumps equal outside the field and the instances
                    if a_seq[0] != "OK" or rd is None or rd[0] != "OK":
                        res["input"] = ("skip", "a dump fails")
                    else:
                        def keep(ls):
                            # a field below the top level is a path `a.b`: the lines of the value that was set are left out,
                            # not the whole member `a`
                            if "." in c["field"]:
                                below = re.compile(r"r\." + re.escape(c["field"]) + r"(?![A-Za-z0-9_])")
                                # and the lines of the instances of the values on the way down, which read what was set
                                dv = [re.compile(r"r\." + re.escape(d) + r"(?![A-Za-z0-9_])") for d in c.get("derived", [])]
                                return sorted(l for l in ls if member_of(l) in seqf and not below.match(l) and not any(p.match(l) for p in dv))
                            return sorted(l for l in ls if member_of(l) in seqf and member_of(l) != c["field"])
                        res["input"] = ("ok", "") if keep(a_seq[1]) == keep(rd[1]) else ("diff", first_diff_lines(keep(a_seq[1]), keep(rd[1])) + f"  [set {c['field']} = {c['value']}]")
                    pd = sr["pyd"].get(c["written"])
                    p_seq = wr["pys_in"].get(f, pyr[f])
                    if rd is None or rd[0] != "OK":
                        res["py-reread"] = ("skip", "no Ada reread")
                    elif a_seq[0] != "OK" or p_seq[0] != "OK" or a_seq[1] != p_seq[1]:
                        res["py-reread"] = ("skip", "the parsers do not agree on the input")
                    elif pd is None or pd[0] != "OK":
                        res["py-reread"] = ("diff", "Python cannot read what Ada wrote: " + (pd[0] + " " + pd[2] if pd else "none")[:100])
                    else:
                        res["py-reread"] = ("ok", "") if rd[1] == pd[1] else ("diff", first_diff_lines(rd[1], pd[1]))
            # the Python target: the same assignment, `_check`, `_write`
            if c["ftype"] == "other":
                res["py-check"] = ("skip", "an enumeration or a float: the Python target has other forms")
                res["py-bytes"] = ("skip", "an enumeration or a float")
            elif not sr["pys"]:
                res["py-check"] = ("skip", "no read-write classes of the Python target")
                res["py-bytes"] = ("skip", "no read-write classes of the Python target")
            else:
                k = key[len(f) + 1:]
                r = sr["pys"].get(key)
                pl = r[1][0] if r and r[1] else ""
                if r is None or r[0] != "OK":
                    res["py-check"] = ("diff", "Python: no result")
                    res["py-bytes"] = ("skip", "no Python result")
                elif pl.startswith("NOPARSE"):
                    res["py-check"] = ("skip", "Python does not parse the input")
                    res["py-bytes"] = ("skip", "Python does not parse the input")
                elif pl.startswith(("SETFAIL", "FETCHFAIL")):
                    res["py-check"] = ("skip", "Python: " + re.sub(r"\d+", "N", pl)[:60])
                    res["py-bytes"] = ("skip", "Python: " + re.sub(r"\d+", "N", pl)[:60])
                else:
                    pholds = not pl.startswith("CHECKFAIL")
                    if pholds == holds:
                        res["py-check"] = ("ok", "")
                    elif pholds and not holds:
                        res["py-check"] = ("stricter", "")
                    else:
                        res["py-check"] = ("diff", f"set {c['field']} = {c['value']}: Ada Check {'holds' if holds else 'fails'}, Python _check " + ("holds" if pholds else "fails: " + re.sub(r"\d+", "N", pl)[:80]))
                    if holds and res.get("write", ("", ""))[0] == "ok" and pl.startswith("WRITTEN "):
                        pb = bytes.fromhex(pl[8:])
                        ab = bytes.fromhex(c["result"][8:])
                        res["py-bytes"] = ("ok", "") if pb == ab else ("diff", first_diff_bytes(ab, pb) + f"  [set {c['field']} = {c['value']}]")
                    else:
                        res["py-bytes"] = ("skip", "not both written")
            for ck, (status, detail) in res.items():
                if status == "diff":
                    kid = known_set_id(n, ck, detail)
                    if kid is not None:
                        stot[ck]["known"] += 1
                        sknown[(kid, n)] += 1
                        continue
                    stot[ck]["different"] += 1
                    st[ck + " different"] += 1
                    g = sgroups.setdefault((n, ck, re.sub(r"\d+", "N", detail)[:100]), {"files": [], "detail": detail, "check": ck})
                    g["files"].append(key)
                elif status == "skip":
                    stot[ck]["skipped"] += 1
                elif status == "stricter":
                    stot[ck]["known"] += 1
                    sknown[("ada-stricter", n)] += 1
                else:
                    stot[ck]["ok"] += 1
        sform[n] = st

    for key, g in sgroups.items():
        d = os.path.join(out, "diffs-set", key[0])
        os.makedirs(d, exist_ok=True)
        c = wresults[key[0]]["set"]["combos"].get(g["files"][0], {})
        if c.get("file"):
            shutil.copy(os.path.join(out, "inputs", key[0], c["file"]), os.path.join(d, g["files"][0].replace("#", "_") + ".in"))

    set_bad = sum(len(g["files"]) for g in sgroups.values())
    with open(os.path.join(out, "results.md"), "a") as f:
        f.write("\n## Setters\n\n")
        f.write("For every input that the Ada parser accepts, for each of the first 8 fields of the top-level type that have a "
                "setter, for the values the old one, 0, 1, old + 1, old - 1, the greatest and numbers of labels of the "
                "enumeration: Ada parses, sets, runs `Check`; where it holds, it dumps the value, writes it and the dumps of "
                "the bytes are read again. Checks: `write` (Check holds, so Write must succeed), `reread` (the Ada dump of "
                "the bytes written equals the dump of what was set), `input` (outside the field set and the instances the "
                "dump equals that of the input), `py-reread` (the Python dump of the bytes of Ada equals the Ada dump), "
                "`py-check` (Ada `Check` and Python `_check` agree) and `py-bytes` (both write the same bytes).\n\n")
        tot = collections.Counter()
        for n in work:
            tot.update(sform[n])
        f.write(f"{len(work)} formats, {tot['combinations']} combinations; Check holds {tot['check holds']}, fails {tot['check fails']}; "
                f"written {tot['written']}.\n\n")
        f.write("| Check | ok | known | different | skipped |\n|---|---|---|---|---|\n")
        for ck in SCHECKS:
            t = stot[ck]
            f.write(f"| {ck} | {t['ok']} | {t['known']} | {t['different']} | {t['skipped']} |\n")
        f.write("\n### Formats\n\n| Format | Combinations | Check holds | Check fails | Written | different |\n|---|---|---|---|---|---|\n")
        for n in work:
            s_ = sform[n]
            if s_["combinations"]:
                f.write(f"| {n} | {s_['combinations']} | {s_['check holds']} | {s_['check fails']} | {s_['written']} | {sum(s_[ck + ' different'] for ck in SCHECKS)} |\n")
        f.write("\n### Differences of the setters\n\n")
        if not sgroups:
            f.write("None.\n")
        for key, g in sgroups.items():
            f.write(f"#### {key[0]}: {g['check']}: {g['detail']}\n\n- combinations: {len(g['files'])} ({', '.join(g['files'][:4])}), kept in `diffs-set/{key[0]}/`\n\n")
    print()
    tot = collections.Counter()
    for n in work:
        tot.update(sform[n])
    print(f"set: combinations {tot['combinations']}, Check holds {tot['check holds']}, fails {tot['check fails']}, written {tot['written']}")
    for ck in SCHECKS:
        t = stot[ck]
        print(f"  {ck:10} ok {t['ok']:6}  known {t['known']:5}  different {t['different']:5}  skipped {t['skipped']:6}")
    for key, g in sgroups.items():
        print(f"  SET DIFF {key[0]}: {g['check']}: {g['detail'][:160]} ({len(g['files'])} combinations)")

# ------------------------------------------------------------------ Builders (--build)

build_bad = 0
if build_mode:
    BCHECKS = ["build", "bytes", "ada-reread", "py-reread"]
    btot = {c: collections.Counter() for c in BCHECKS}
    bform = {}
    bgroups = collections.OrderedDict()
    nobuilder = collections.Counter()
    for n in work:
        files, ada, pyr = results[n]
        wr = wresults[n]
        br = wr["build"]
        st = collections.Counter()
        for f in files:
            aw = wr["adaw"][f]
            wl = aw[1][0] if aw[0] == "OK" and aw[1] else ""
            if not wl.startswith("WRITTEN "):
                continue
            a, p = ada[f], pyr[f]
            a_seq, p_seq = wr["adas_in"].get(f, a), wr["pys_in"].get(f, p)
            r = br["bres"][f]
            res = {}
            line = r[1][0] if r[1] else ""
            if r[0] in ("EXCEPTION", "NORESULT"):
                res["build"] = ("diff", ("Ada exception: " if r[0] == "EXCEPTION" else "no result: ") + r[2][:100])
            elif line == "NOBUILDER":
                nobuilder[n] += 1
                continue
            elif line.startswith("NOPARSE"):
                res["build"] = ("diff", "the builder program did not parse the input that the writer did: " + line[:60])
            elif not line.startswith("BUILT "):
                res["build"] = ("diff", "the builder program: " + line[:80])
            else:
                res["build"] = ("ok", "")
                bbytes = bytes.fromhex(line[6:])
                wbytes = bytes.fromhex(wl[8:])
                res["bytes"] = ("ok", "") if bbytes == wbytes else ("diff", first_diff_bytes(wbytes, bbytes, "Write", "Builder"))
                d2 = br["adad"].get(f)
                if a_seq[0] != "OK":
                    res["ada-reread"] = ("skip", "the Ada dump of the input fails")
                elif d2 is None or d2[0] != "OK":
                    res["ada-reread"] = ("diff", "Ada dump of the built bytes: " + (d2[0] + " " + d2[2] if d2 else "none"))
                else:
                    res["ada-reread"] = ("ok", "") if a_seq[1] == d2[1] else ("diff", first_diff_lines(a_seq[1], d2[1]))
                if a_seq[0] == "OK" and p_seq[0] == "OK" and a_seq[1] == p_seq[1]:
                    pd = br["pyd"].get(f)
                    if pd is None or pd[0] != "OK":
                        res["py-reread"] = ("diff", "Python cannot read what the builder wrote: " + (pd[0] + " " + pd[2] if pd else "none")[:100])
                    else:
                        res["py-reread"] = ("ok", "") if a_seq[1] == pd[1] else ("diff", first_diff_lines(a_seq[1], pd[1]))
                else:
                    res["py-reread"] = ("skip", "the parsers do not agree on the input")
            st["built"] += 1
            for c, (status, detail) in res.items():
                if status == "diff":
                    btot[c]["different"] += 1
                    st[c + " different"] += 1
                    key = (n, c, re.sub(r"\d+", "N", detail)[:100])
                    g = bgroups.setdefault(key, {"files": [], "detail": detail, "check": c})
                    g["files"].append(f)
                elif status == "skip":
                    btot[c]["skipped"] += 1
                else:
                    btot[c]["ok"] += 1
                    st[c + " ok"] += 1
        bform[n] = st
    for key, g in bgroups.items():
        dd = os.path.join(out, "diffs-build", key[0])
        os.makedirs(dd, exist_ok=True)
        for f in g["files"]:
            shutil.copy(os.path.join(out, "inputs", key[0], f), os.path.join(dd, f[:-4] + ".in"))
    build_bad = sum(len(g["files"]) for g in bgroups.values())
    with open(os.path.join(out, "results.md"), "a") as f:
        f.write("\n## Builders\n\n")
        f.write("For every input that the Ada parser accepts and the writer writes, of a format whose top-level type has a "
                "builder: the Ada program builds the value again through the builders of its types from the accessors; "
                "the bytes equal those of `Write`, and the Ada and the Python dump of them equal the Ada dump of the "
                "input.\n\n")
        f.write("| Check | ok | different | skipped |\n|---|---|---|---|\n")
        for c in BCHECKS:
            t = btot[c]
            f.write(f"| {c} | {t['ok']} | {t['different']} | {t['skipped']} |\n")
        f.write(f"\nInputs of formats whose top-level type has no builder: {sum(nobuilder.values())} ({len(nobuilder)} formats).\n\n")
        f.write("| Format | Built | build | bytes | ada-reread | py-reread | different |\n|---|---|---|---|---|---|---|\n")
        for n in work:
            s_ = bform[n]
            if not s_["built"]:
                continue
            diffs = sum(s_[c + " different"] for c in BCHECKS)
            f.write(f"| {n} | {s_['built']} | {s_['build ok']} | {s_['bytes ok']} | {s_['ada-reread ok']} | {s_['py-reread ok']} | {diffs} |\n")
        f.write("\n### Differences of the builders\n\n")
        if not bgroups:
            f.write("None.\n")
        for key, g in bgroups.items():
            f.write(f"#### {key[0]}: {g['check']}: {g['detail']}\n\n- inputs: {len(g['files'])} ({', '.join(g['files'][:6])}), kept in `diffs-build/{key[0]}/`\n\n")
    print()
    print(f"build: inputs built {sum(bform[n]['built'] for n in work)}, formats with a builder {sum(1 for n in work if bform[n]['built'])} of {len(work)}, inputs of formats without one {sum(nobuilder.values())}")
    for c in BCHECKS:
        t = btot[c]
        print(f"  {c:11} ok {t['ok']:6}  different {t['different']:5}  skipped {t['skipped']:6}")
    for key, g in bgroups.items():
        print(f"  BUILD DIFF {key[0]}: {g['check']}: {g['detail'][:160]} ({len(g['files'])} inputs)")

open(os.path.join(out, "bad.count"), "w").write(str(bad_inputs + len(build_failed) + write_bad + set_bad + build_bad))
PY
echo "results: $out/results.md"

bad=$(cat "$out/bad.count")
if [ "$bad" -gt 0 ] && [ "$no_fail" -eq 0 ]; then
   exit 1
fi
exit 0
