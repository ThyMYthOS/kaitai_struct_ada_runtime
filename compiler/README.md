# Ada backend for the Kaitai Struct compiler

This directory holds the Ada/SPARK backend of the Kaitai Struct compiler
(Scala). It generates parsers that follow `docs/codegen.md` and use the
runtime library of this repository.

## Layout

`compiler/` is an overlay: its files have the same relative paths as in the
upstream tree and are copied over a checkout of the compiler.

| File | What it is |
|---|---|
| `shared/src/main/scala/io/kaitai/struct/AdaClassCompiler.scala` | the emitter; it walks the `ClassSpec` tree itself and writes `<id>.ads` and `<id>.adb` |
| `shared/src/main/scala/io/kaitai/struct/translators/AdaTranslator.scala` | translation of expressions to Ada, with the conditions under which they are defined |
| `foreign/` | hand-written Ada packages for the tests of Kaitai Struct that use foreign code: the custom processes `my_custom_fx`, `nested.deeply.custom_fx` and `custom_fx_no_args` (with the empty parents `Nested` and `Nested.Deeply`), written to the contract of "Foreign code" in `docs/codegen.md`; proven by `scripts/survey.sh --prove` and a source directory of `scripts/run-kaitai-suite.sh` |
| `upstream.patch` | the edits of existing upstream files: the registry (`LanguageCompilerStatic`), `Main.scala`, the option `--ada-max-depth` (`RuntimeConfig.scala`, `JavaMain.scala`), `MetaSpec.scala` (keeps `meta/title`, which upstream checks and drops), and `project/plugins.sbt` (`sbt-scalajs-crossproject` 1.3.2 instead of 1.0.0, which is no longer found) |

Pinned upstream: `kaitai-io/kaitai_struct_compiler` at commit
`963fd6b3c633e87ed197c5a065f5c8a7d31c1328`.

## Build

The Ada backend is not part of the upstream compiler. The compiler that knows
the target `ada` is the upstream compiler at the pinned commit, with the files
of this directory copied over it and `upstream.patch` applied, built with sbt
as upstream builds it. `scripts/build-compiler.sh` does all of it:

```
scripts/build-compiler.sh             # prints the path of the launcher at the end
```

It needs `git`, a JDK (built here with OpenJDK 21; the CI uses the JDK of the
`ubuntu-24.04` runner image) and access to GitHub and to Maven Central, from
where sbt fetches Scala 2.13 and the libraries of the compiler. sbt itself need
not be installed: when there is none on the `PATH`, the script downloads sbt
1.12.9 into `$KSC_DIR/.sbt-dist` with `curl`. Nothing of the Ada toolchain is needed to
build the compiler, only to compile what it generates.

What the script does, in this order:

1. It clones `kaitai-io/kaitai_struct_compiler` into `$KSC_DIR` (default:
   `~/.cache/kaitai_struct_compiler`) and checks out the pinned commit. A
   checkout that is already there is used as it is.
2. It copies the overlay, the `*.scala` files of this directory, to the same
   relative paths of the checkout. The compiler is built from the two under
   `shared/`; those under `tests-overlay/` belong to the tests repository (see
   below) and are not compiled here.
3. It puts the files of the checkout back as they are upstream and applies
   `upstream.patch`, so that a run after a change of the patch starts from a
   clean tree.
4. It runs `sbt --batch compilerJVM/stage`, up to five times, since Maven
   Central sometimes refuses a download. If `~/.sbt/repositories` exists (a
   mirror), sbt is told to use only the repositories named there.
5. It prints the launcher:
   `$KSC_DIR/jvm/target/universal/stage/bin/kaitai-struct-compiler` (and
   `kaitai-struct-compiler.bat` next to it).

The first build takes several minutes (10 to 20 on a small machine), most of
it downloads and the compilation of the upstream sources. After a change of the
backend, run the script again: sbt compiles only what changed. Use a directory
of its own for every checkout of this repository that is built at the same time
(`KSC_DIR=/some/dir scripts/build-compiler.sh`), and do not copy a built
directory: sbt keeps absolute paths in it.

The same by hand, from the root of this repository:

```
git clone https://github.com/kaitai-io/kaitai_struct_compiler.git ksc
git -C ksc checkout 963fd6b3c633e87ed197c5a065f5c8a7d31c1328
cp -R compiler/shared ksc/                           # the emitter and the translator
git -C ksc apply "$PWD/compiler/upstream.patch"      # registers the target, adds --ada-max-depth
(cd ksc && sbt compilerJVM/stage)
ksc/jvm/target/universal/stage/bin/kaitai-struct-compiler --help   # lists `ada` among the targets
```

The result is a complete Kaitai Struct compiler: the other targets are built
as upstream has them (the comparison with the Python target uses that), and
`ada` is one more value of `-t`:

```
<launcher> -t ada --outdir out file.ksy                  # out/<id>.ads and out/<id>.adb
<launcher> -t ada --read-write --outdir out file.ksy     # with Write
<launcher> -t ada -I dir1:dir2 --outdir out file.ksy     # where imports are looked for
<launcher> -t ada --ada-max-depth 4 --outdir out file.ksy   # depth of a type that contains itself (default 8)
```

The generated files are not formatted; `gnatformat` does that
(`scripts/generate-examples.sh` shows how). A project that compiles them
`with`s `kaitai_struct.gpr` of this repository (see `tests/` and the
[README](../README.md) of the repository for the switches). What the
backend does not generate it rejects with an error that names the construct
and the place; the next section lists both.

```
scripts/generate-examples.sh [--check]   # regenerates and formats examples/*; --check only compares
```

To move to a newer upstream commit, change the commit in
`scripts/build-compiler.sh` and above, build in a fresh `KSC_DIR`, and make
`upstream.patch` again from the edited upstream files (`git -C $KSC_DIR diff`)
if it no longer applies.

## What is supported and what is rejected

The backend translates a construct with the meaning it has in Kaitai Struct,
or it rejects the description with an error that names the construct and the
path of the attribute:

```
(main): /instances/ratio:
	error: not supported by the Ada backend: division of floating-point numbers (`/`) is not supported
```

It does not generate an approximation. `compiler/SURVEY.md` lists what
happens to each of the 334 formats of the Kaitai Struct test suite, and
`docs/codegen.md` describes the generated code for everything in the column
"Generated". `compiler/GALLERY.md` does the same for the 192 formats of
`kaitai-io/kaitai_struct_formats`, with all the reasons for each rejected one
and the order in which the constructs free the most formats.

### Fields

| Construct | Generated | Rejected |
|---|---|---|
| Integers | `u1` .. `u8`, `s1` .. `s8`; fixed byte order, byte order decided at run time, `endian: switch-on` | – |
| Bit fields | `b1` .. `b64` with `bit-endian`; a type that starts with bit fields goes on in the byte that the bit fields before it left open, as in the other targets (see "Fields" in `docs/codegen.md`) | the top-level type of another description that starts with bit fields, used where the stream may be inside a byte; a bit field of one bit order where the stream may hold bits that a bit field of the other order left (the order may change only at a byte boundary, counted by the compiler; see "Fields" in `docs/codegen.md`) |
| Floats | `f4`, `f8` as their bits, with a second accessor for the value if it is finite; `valid` (`min`, `max`, `range`, `eq`, `any-of`, `expr`) on a float | `valid` on a repeated float |
| Bytes and strings | `size`, `size-eos`, `terminator` (also of several bytes), `pad-right`, `include`, `consume`, `eos-error`, `contents` | – |
| String encodings | `ASCII`, `UTF-8`, `UTF-16LE`, `UTF-16BE`, `UTF-32LE`, `UTF-32BE`, which are checked when a string is parsed; the other encodings that Kaitai Struct knows (`ISO-8859-1`, `Shift_JIS`, `IBM437`, ...), whose strings are delivered as their bytes without a check | `UTF-16` and `UTF-32` without a byte order; a name that Kaitai Struct does not know |
| `valid` | `eq`, `min`, `max`, range, `any-of`, `in-enum`, `expr`; on a repetition of integers of a fixed size, and on each element of a repetition of bytes, strings or bit fields (`contents` with `repeat` too); on a field whose type is chosen by `switch-on`, if all cases are integers and there is a `_` case | on a repetition of structures; on a repeated field, a check that uses the field itself (`x.size`, an element of `x`); on other fields with `switch-on`, and `in-enum` on any of them |
| `if` | yes | – |
| Enumerations | on integers; with values up to 2**64-1 on unsigned fields | values above 2**63-1 on signed fields or together with negative values |
| User types | nested types by path; `size`, `size-eos`, `terminator` and `pad-right` on a field of a type (the value is parsed from the bytes that are cut out); imports (a type of another description is `<Package>.T`; all files of a compilation are written); opaque types (`ks-opaque-types`): `Parse` of a package that is written by hand and keeps a contract (see "Foreign code" in `docs/codegen.md`), with integer and boolean arguments, as a field, a case of a `switch-on`, a repetition, or a parse instance, with `size`, `terminator` and `process` | an opaque type whose name has `::`, whose name is not usable for a package, or with an argument that is not an integer or a boolean; an opaque type that is a case of a `switch-on` or an element of a repetition that is not cut at a terminator, under `--read-write` only; a member of an opaque value in an expression (the front end of the compiler does not allow it either) |
| Types that contain themselves or each other | directly or through a repetition, with the parameter `Depth` (`--ada-max-depth N` sets `Max_Depth`, default 8); nested types that contain each other, directly, through repetitions, or with the top-level type in the cycle, and descriptions that import each other and use each other's types (a child package `<Description>.Deferred`): the cycle is broken by parsing a repetition, or else a field with `if` that no expression reads, or else a parse instance without `repeat` (with `size`, `terminator` or `process` with a literal key included: the record keeps the cut bytes), when it is asked for, in a package `Deferred` (see "Types that contain each other" in `docs/codegen.md`) | a field whose type depends on a value and can be the type itself; `valid` on a field of its own type; a cycle in which no field can be parsed late (no repetition, no `if`, or the `if` field is read by an expression, has `valid`, `process` with a key that reads a value, or a type that needs arguments, a byte order or `_parent`/`_root`), a parameter of a user type, or a parse instance with `repeat`, `process`, `valid`, `io`, arguments or a type that depends on a value, or that an expression reads, in a cycle that has no other way out, a `switch-on` in a cycle, `_root.x` where the top-level type is in a cycle, a late repetition that uses `_index`; with `--read-write`, a late repetition whose elements are cut from bytes, a late field cut with a `size` and a terminator or padding, a late field whose type depends on a value, and a late repetition that is written with `_index` or whose elements can read nothing |
| `switch-on` | on integers, enumerations, strings or bytes; cases that are structures, integers or byte arrays; a switch that has only the `_` case | – |
| `repeat` | `expr`, `eos`, `until`; structures, bytes, strings and bit fields (also enumerations over them) with a cursor, integers and floats of a fixed size as a slice; `_index` in the expressions of the elements of a cursor (a size, an argument, the condition of `until`); elements whose type depends on a value (`switch-on`, with a `_` case or a size, whose cases are structures, bytes or strings; `_index` may be in the value), with a cursor; `Write` too | on a field with `switch-on` whose cases are all integers or that has no `_` case and no size (the other targets leave out an element that no case names); `valid` on it; `_index` in a repetition of integers of a fixed size, and in a repetition whose count comes from the data, whose elements may read nothing and whose size is not `x[_index]` of a repetition of integers |
| `process` | `xor` with a byte or with a key of bytes, `rol`, `ror`, `zlib`, and a custom process (`my_custom_fx(7, true, [0x20])`, `nested.deeply.custom_fx`, `custom_fx_no_args`: `Decode` of a package that is written by hand, with integer, boolean and bytes arguments); the accessor undoes it into an array of the caller; on a repeated field of bytes or structures, the cursor delivers the raw element and a procedure undoes the processing of it (`Write` writes the raw bytes) | on a string, a field with `switch-on` or a parse instance; a key or an amount that uses `_index` or `_io`; an expression or a `valid` that depends on a processed value, except the byte `x[i]` of bytes with `xor`, `rol` or `ror`; a custom process with an argument that is a string, an enumeration or uses `_io`, or whose name is not usable for a package |
| Parameters | integer, boolean, enumeration (parameters of `Parse`); any other type, where the type uses only an integer, a boolean, an enumeration, or the length or size of the value (`hdr.width`, `key.length`): the caller computes that and passes it; a user type, or `struct` cast to one, that the type uses as a whole: copied into the record (`B : Block_Type.T`, `Valid` and `Belongs_To` in `Pre`) | bytes, a string, an array or a stream that the type uses as a whole; `struct` cast to two types; an argument for a whole parameter that may not exist (a field with `if`, a case that the value is not) or is parsed later |
| `_parent`, `_root` | for values that are integers, booleans or enumerations, chains such as `_parent._parent.x` or `_parent.hdr.width` included, the length of a string and the size of a repetition or of a stream (`_parent._io.size`), a cast of such a value (`_parent.as<foo>.x`), and an expression of such values with a string in it (`_parent.s1 == "foo"`); they become parameters of `Parse` | other values (a string, bytes, a user type as a whole); `_parent._io` other than `.size`; `_parent` in the top-level type; `_root` in a type of another description that is used from elsewhere, or in a description whose top-level type contains itself; `parent: false` on a field whose type uses `_parent`; the key `parent` on a field whose type calculates its byte order from `_parent` |
| Instances | with a value: integer, boolean, enumeration, bytes or a string that is a field (`value: name`), and a value of a user type (a field, a kept element, a case of a `switch-on`, the case that `.as<T>` picks, another value instance: a function that returns the record; the name of a parse instance that `Parse` does not keep: a procedure that parses it again); with a position: `pos`, `size`, `io: _root._io`, `io: X._io` and `io: _root.X._io` of a field of a type with `size` or `size-eos` (the window of the field is kept and given as `X_Window`; an instance of another type takes it as an argument), a procedure that parses at every call (a position at the end of the data or beyond it is not an error where nothing is read: `Seek_Or_End`); an instance with a position that an expression of the `seq` needs (a count, a size, an end condition, an `if`, a `valid`, a `switch-on`, an argument, a value instance, another such instance) is parsed once by `Parse`, where it is first needed, and kept: its accessor is a function (see "An instance that an expression of the `seq` needs" in `docs/codegen.md`); with `repeat`: structures, bytes and strings at a position that the `seq` does not need are a procedure that checks all elements and gives a cursor, and integers of a fixed size with `repeat-expr` or `repeat-eos` that the `seq` needs are kept as a slice, with `.size` (see "An instance with `repeat`") | a value of bytes or a string that is not a field (a literal, a concatenation); an instance with `repeat` of integers or floats of a fixed size that the `seq` does not need, one that the `seq` needs with `repeat-until` or with elements that are not of a fixed size, one that uses itself in an expression, and `.first`, `.last`, `x[k]` of one; an instance with a position that is used in an expression and has `process`, `if`, a float type, a type that depends on a value or an `io` other than `_root._io` that is not `X._io` or `_root.X._io` of such a field (`_parent`, an element, an instance, an expression, a field with `if` or `repeat`, `_io` in an expression of the instance); an instance with a position that only a value instance or an instance that the `seq` does not need uses; one that is first needed where it may not be evaluated at all (an expression of a field with `if`, of each element of a repetition, of a case of a `switch-on`) or that needs a field that is read later, or by a `valid` with `_io.pos`; with `--read-write`, `Parse` keeps the position at which it read one whose `pos` uses `_io.pos` or `_io.eof` (the component `X_At`) and `Write` writes it there; a type whose `seq` needs one that `Write` does not write (an `io` other than the stream of the type, `_io.size` in a type that keeps no stream in its position, a type in a cycle or in the stream of one, a `size-eos` type, an instance whose type writes bytes that it does not read: a `size` that its fields do not use, a string with a terminator or padding) |
| `doc`, `doc-ref`, `meta/title` | in the documentation comments of the generated specification, next to the comments that the compiler writes for what it generates (see "Documentation" in `docs/codegen.md`) | – |

### Expressions

| Construct | Generated | Rejected |
|---|---|---|
| Integer arithmetic | `+ - * / %`, shifts, bit operations, in `Kaitai.Types.S64`. An operation that would overflow or divide by zero makes the expression undefined (see "Expressions" in `docs/codegen.md`); the check is left out where the compiler can show that it holds | – |
| Integers above 2**63-1 (up to 2**64-1) | as an operand of a comparison with an unsigned field or with another literal (`x >= 9223372036854775808`), in `valid` on an unsigned field, and as the whole value of an instance; these are computed in `Kaitai.Types.U64` | as an operand of arithmetic (`x + 9223372036854775808`, `18446744073709551615 - 1`); compared with a signed field or with an expression. The message says that the literal is above the largest signed 64-bit integer, that expressions are computed in signed 64 bits, and that such a literal is accepted only as an operand of a comparison with an unsigned field (a literal beyond 64 bits still says "does not fit into 64 bits") |
| A `u8` field in arithmetic | `x + 1` is computed in `S64`; for a value of `x` above 2**63-1 the expression is not defined, which `Has_...` of the instance tells | – |
| Comparisons, `and`, `or`, `not`, `?:` | yes | – |
| Floats | literals, `f4` and `f8` fields (also under `if`, and of a nested value), `+ - *` between floats and with an integer, unary minus, the six comparisons, `?:`, `.to_i` (toward zero), value instances of float type; all in `Kaitai.Floats.F64`. An expression whose result would be infinity, or that uses a float that is infinity or not-a-number, is not defined (see "Floating-point numbers" in `docs/codegen.md`); the question is left out where the sizes that the compiler knows answer it. A float expression that `Parse` (or another procedure) evaluates is a subprogram of its own, so that the proof of `Parse` does not see the float operations ("Float steps of a procedure" in `docs/codegen.md`) | `/` ("division of floating-point numbers"), an expression with more than 8 operations on floats, `%`, shifts and bit operations on a float, a float literal beyond the range of a 64-bit float, a float as a parameter or an argument of a type, a float value instance of a nested value, a float parse instance in an expression |
| Enumerations | labels, comparison, `.to_i` | – |
| Strings | comparison with a literal of any characters (the compiler encodes the literal for ASCII, UTF-8, ISO-8859-1, UTF-16LE, UTF-16BE, UTF-32LE and UTF-32BE, and for Shift_JIS and IBM437 with the character sets of its Java, where Python reads the same character from the same bytes) and with each other; `<`, `>` for ASCII, UTF-8 and ISO-8859-1; `.length`; `.to_i` (of a literal: computed by the compiler); `substring` (of a field it is a slice of the input, of a made value one more part of it, of a literal with literal offsets it is folded; ASCII, UTF-8 by characters, the encodings of one byte per character); what the description makes from fields (`+`, an integer as text with `to_s`, an f-string, `reverse`, `substring`, a conditional expression; "Made from fields" in `docs/codegen.md`) | `substring`, `+` and `reverse` of strings in UTF-16, UTF-32 and other encodings of more than one byte per character; a literal with a character that is not ASCII for a string in another encoding (`Big5`, ...), or with the yen sign, the overline, a dash or a character that is not in `Shift_JIS` or `IBM437`; comparison of strings in different encodings other than ASCII and UTF-8; `<`, `>` in other encodings (also IBM437, whose byte order is not that of its characters); `.length` in `Shift_JIS`, `Big5` or `EUC-KR`; `.to_i` in UTF-16 and UTF-32 |
| Bytes | comparison, `.length`, `.first`, `.last`, `.min`, `.max`, subscripts, also of bytes with `xor`, `rol` or `ror` (the byte is computed from the one in the input, without memory) | the subscript of bytes with `zlib` or a custom process; any other use of a processed field, such as `c ? plain : processed` |
| Repetitions | `.size`; `.first`, `.last`, `x[k]` with a constant `k` of every repetition (of integers of a fixed size as a slice, of the others as an element that `Parse` keeps); `.min`, `.max` of integers of a fixed size, except unsigned of 8 bytes, and of floats (defined if every element is finite); `.first`, `.last`, `x[k]`, `.min`, `.max` of strings in an encoding whose byte order is the order of its characters; subscripts of integers and floats of a fixed size; a value instance that is just a repeated field (`value: items`) as the name of the field, and a value instance that is the first or last element of a repetition of structures | `.min`, `.max` of other repetitions, and of strings in UTF-16 and the like; `.first`, `.last` of enumerations over bit fields and of structures that contain the type; a subscript of a repetition of structures, bytes or strings whose index is not a constant; other uses of an array |
| `_io.size`, `_io.pos`, `_io.eof` | in the expressions of fields (`size`, `if`, `repeat-expr`, ...); `_io.size`, `_io.pos` and `_io.eof` also in a value instance, as the stream is when `Parse` is done (a type with `size` or the top-level type; see "`_io` in a value instance" in `docs/codegen.md`); `_io.size` also in an instance with a position; `_io.pos` and `_io.eof` also in the expressions of an instance with a position that an expression of the `seq` needs (`pos`, `size`, `valid`, ...), where they are the position and the end of the stream at the place of the first use | `_io.pos` and `_io.eof` in a value instance of a type that is also read in the stream of its parent (the other targets take them where the parent is when the instance is first asked), or that an expression of the `seq` or of a parse instance uses (the other targets keep the first value); `_io` of a conditional (`(c ? a : b)._io`); `_io.pos` and `_io.eof` in an expression of an instance with a position that no expression of the `seq` needs: the Ada accessor evaluates them at the start of the type, the other targets when the instance is first used, so the results would differ without a message |
| Fields of nested values, `sizeof<t>`, `_sizeof`, `x._sizeof` | yes | – |
| Casts (`.as<...>`) | an integer within the target type, a value cast to its own type, the field of a `switch-on` cast to one of its cases (no value where it is another case), a value instance that is a value of a type (a held value, a kept element, a case, or a procedure that parses an instance again) | an integer that may lie outside the target type, a value cast to another type, a switch with no or several cases of the type or with integer cases, a list made of values cast to `bytes` |

## Writing

With `--read-write` the compiler also generates `procedure Write` for every
type, as described in the section "Writing" of `docs/codegen.md`. An example
can carry compiler options in a file `options` next to its `.ksy`;
`examples/write_model` and some others have `--read-write` there. Under the
option these are rejected, each with an error that names the construct: a
repetition in a type that contains itself or is part of a cycle of types whose elements are cut from bytes, a field
of such a type that depends on a value, a terminator
that is included but not consumed, a value cut from bytes with a size and a
terminator or padding in a type that is in a cycle, an integer switch whose cases have different types and one of
them is a bit field, `contents` with a condition, an opaque type that is a case of a switch or an element of a
repetition that is not cut at a terminator. A
custom `process` is written like the other processes, as the bytes of the
input, and so is a field of an opaque type: `Parse` keeps the span of the bytes that the foreign `Parse` read
("Writing foreign values" in `docs/codegen.md`), and the package of the type needs no `Write`.
`scripts/survey.sh --read-write` repeats the survey with the option.

With `--read-write` a type also gets a nested package `Builder` that makes the bytes of a value field by field, in the
order of the description (section "Building a value" of `docs/codegen.md`). A type for which the compiler cannot do it
has the comment `There is no Builder: <reason>.` instead, which is not an error: parse instances, `process`, a parameter
that is not a number or a Boolean or that a type uses as a whole, a value of an enclosing type, a byte order that comes
from a value, a cycle, `_io` in an `if`, size or count, a repetition whose elements are not numbers of a fixed size or
nested values, `repeat-until`, a `switch-on` whose cases are not integers or not nested values, and a `valid` that the
precondition of a step cannot state. `examples/build_model` is an example. `scripts/diff-python.sh --build` rebuilds the
parsed values of the test inputs through the builders of their types, and compares the bytes with those of `Write` and
the dumps that Ada and Python give of them.

`compiler/SURVEY.md` lists what happens to the formats of the Kaitai
Struct test suite, and `compiler/GALLERY.md` what the formats of
`kaitai-io/kaitai_struct_formats` need.

`scripts/survey.sh --formats DIR` takes the descriptions of `DIR` instead of the
formats of the test suite, for example
`scripts/survey.sh --prove --formats compiler/diff-formats --out DIR`, which
generates, compiles and proves the descriptions that are compared with the Python
target (`scripts/diff-python.sh`), and reports them as for the test suite. The
proof of the survey uses the cache that `GNATPROVE_CACHE` names, if it is set: a
check that was proved before, with the same switches, is not proved again, so a
result that holds only with the cache is not seen. `--no-cache` proves everything
again; the weekly run of `.github/workflows/proof.yml` proves without the cache.

## Running the Kaitai Struct test suite

The official suite (`kaitai-io/kaitai_struct_tests`, pinned at commit
`4108136c807f8df88df843de6571f1a7bf29c74e`) describes every test as a
`formats/<name>.ksy`, a `spec/ks/<name>.kst` (data file and asserts) and a
file in `src/`. Other targets translate the `.kst` files into native test
code with the test translator of that repository. For Ada this is done by
`AdaSG`:

| File | What it is |
|---|---|
| `tests-overlay/translator/src/main/scala/io/kaitai/struct/testtranslator/specgenerators/AdaSG.scala` | the test spec generator; copied into the tests repository |
| `tests.patch` | the two edits of existing files of the tests repository that register the target `ada` (`Main.scala`, `TestTranslator.scala`) |
| `../scripts/run-kaitai-suite.sh` | does everything below |
| `SUITE.md` | what the script reported on the last run, and why the tests that are not green are not |

```
scripts/build-compiler.sh                      # once; KSC_DIR defaults to ~/.cache/kaitai_struct_compiler
scripts/run-kaitai-suite.sh                    # all tests; KST_DIR defaults to ~/.cache/kaitai_struct_tests
scripts/run-kaitai-suite.sh --out /tmp/suite hello_world valid_fail_eq_int
```

The compiler gets `formats/` and `formats/ks_path/` (what the tests call
`$KS_PATH`) as import paths. `imports_abs` also needs `common/vlq_base128_le.ksy`
from `kaitai-io/kaitai_struct_formats`; `KSF_DIR`, a checkout of that
repository, is added as a further import path by `scripts/run-kaitai-suite.sh`
and `scripts/survey.sh` if it is set. Without it that test does not generate.

`KST_DIR` is cloned (blobless, then only `formats spec/ks src translator` are
checked out) if it is missing. The script copies the overlay and applies the
patch (both can be repeated), publishes the compiler locally with
`sbt compilerJVM/publishLocal` (the translator resolves it as
`io.kaitai:kaitai-struct-compiler:0.12-SNAPSHOT` from `~/.ivy2/local`),
builds the translator, and then, for every test:

1. generates the parser with `-t ada` (import path `formats/`),
2. generates `test_<name>.adb` with `AdaSG`,
3. builds all programs with `gprbuild` through Alire, in one throw-away
   project in the output directory that `with`s `kaitai_struct.gpr` and
   `kaitai_struct_files.gpr` and has one main per test
   (`-gnat2012 -gnata -gnatwa`, contracts of the library on, `-k`),
4. runs each program on its data file.

`DIR/results.md` has a table with the result of each test, `DIR/junit.xml`
one test case per test, `DIR/log/` the logs of every step. The classes are
`passed`, `failed` (an assert does not hold), `error` (the program raised an
exception or crashed: with a correct generator this does not happen),
`build failed`, `not generated` (the backend rejects the format; its message
is the detail) and `not translated` (`AdaSG` cannot express an assert; the
reason is the detail). The exit status is 0 only if nothing failed, errored
or failed to build; `--no-fail` makes it always 0.

### What `AdaSG` generates

A test program reads `src/<data>` (the first argument is the directory that
holds the data files, default `src`) into a buffer on the heap with
`Kaitai.Files`, parses with `<Pkg>.Parse (R, Buffer.all, S)` and prints one
line per assert, `ok <n>` or `FAIL <n>: <expression>`, and `PASSED` or
`FAILED` at the end (exit status 1 for `FAILED`). The accessors of the
generated parser have preconditions, so each assert first checks the
conditions of its access (`Valid`, `Has_X`, `X_Case`, `Index < X_Count`, the
outcome of an instance, ...); an assert whose value does not exist is a
`FAIL` with the note "(not defined)", it never raises. Elements of
repetitions of structures and instances with a position are fetched into
local variables of a `declare` block. A test with `exception` checks that
`Parse` fails and that `Kaitai.Streams.Status (S)` is the status that
corresponds to the expected error (`EndOfStreamError` is `End_Of_Stream`,
`ValidationNotEqualError` is `Validation_Not_Equal`, and so on).

Expected values: integers, booleans, enumerations (by literal when the
actual value is of that enumeration), strings (`Kaitai.Strings.Equal_Literal`
for printable ASCII, otherwise byte-wise in the encoding of the field),
bytes, lists, `null` (the presence function is false) and floats (within
1e-6, relative for large values). The names of the generated code are taken
from the compiler itself (`AdaClassCompiler.memberName` and the like), so the
test generator follows the compiler when it changes how it names things.

### Foreign code

The tests with an opaque type (`ks-opaque-types: true`) or a custom `process`
need code that the descriptions do not contain. The other targets keep it in
their tests: another generated parser for an opaque type (`hello_world`,
`params_def`, `opaque_external_type_02_child`), hand-written classes for the
processes. Here the opaque type is the parser that the compiler generates from
that format: the script generates it as well (`OPAQUE_SUPPORT` at the top of
`scripts/run-kaitai-suite.sh` says which format belongs to which test), even
if the run is only of the test, and finds it through the source directories. The
packages of the custom processes are the hand-written ones of `compiler/foreign/`,
which is a source directory of every run. `AdaSG` reads a member of an opaque
value (`hw.one.as<u1>`, where the type of the member is given by the cast) with
the accessor `Hello_World.One`, which the generated parser has.
`type_ternary_opaque` is generated and its test passes, plain and with `--round-trip`; `scripts/diff-python.sh`
cannot dump it, since its value instance `dif` is of a type and uses a field with `process`, as in `type_ternary`.

### Processed fields, imports, recursion, known differences, round trips

- A field with `process` has an accessor that is a procedure. `AdaSG` gives it
  an array on the heap (as large as the input for `xor` and `rol`/`ror`, 256
  times the input plus 4 KiB for `zlib` and a custom process) and compares `Target (First .. Last)`;
  for a field of a type the `Result` is read, and everything inside it (strings,
  bytes, repetitions, switches) refers to that array, not to the input.
- Accessors of imported types are written with the package of the other
  description; the program has a `with` for each package it uses.
- A top-level type that contains itself, or is part of a cycle of types, is parsed with
  `<Pkg>.Max_Depth`; a field of that type is read with its procedure, and a field or repetition that is parsed
  late with the operation of the package `Deferred`.
- A test whose top-level type has parameters is `not translated`, since a
  `.kst` has no way to give them (the environment variable `ADA_SG_TOP_ARGS`,
  for example `3`, supplies them for experiments).
- `KNOWN_DIFFERENCES` at the top of `scripts/run-kaitai-suite.sh` lists tests
  that fail for a documented reason (name and reason). If such a test fails it
  is reported as `known difference` and does not make the script fail; if it
  passes, it is `passed`.
- `--round-trip` calls the compiler with `--read-write` and makes every test
  program write the parsed value with `<Pkg>.Write` into an array of 2 x input
  + 16 bytes. C is what `Parse` consumed, N what `Write` produced. The program
  prints `round trip: same` (N = C and the bytes equal the input), or, if the
  output differs, parses it again, writes that value again and checks that
  the second output equals the first and that the asserts of the test hold
  for the reparsed value: then `round trip: canonical (first difference at
  <offset>, wrote N of C)`. Otherwise `round trip: differs at <offset> (wrote N
  of C)` or `round trip: not written (<status>)`. `same` is the class
  `passed`, `canonical` a class of its own that is not a failure, the others
  `failed`. The causes found are in the section "Round trip" of `SUITE.md`.

## Comparing the Ada parsers with the Python parsers

The suite above checks the asserts of the tests, which are true for the data
file of each test. A parser can still differ from the other targets on any
other input: a `valid` that is not checked, bit fields that are aligned
differently, strings that are compared in another encoding. `scripts/diff-python.sh`
parses many inputs with the Ada parser and with the Python parser that the
same compiler build generates, and compares what both found.

```
scripts/build-compiler.sh                         # once
scripts/diff-python.sh                            # all formats, 200 mutations of each data file
scripts/diff-python.sh --out /tmp/diff --inputs 50 --jobs 4 hello_world str_encodings
```

For every format in `formats/` that has a test with a data file and that the
Ada backend generates, and for the formats of `compiler/diff-formats/` (our own:
`x_<name>.ksy` with its data file `x_<name>.bin`, for what the data of the tests
do not exercise: bit fields in both orders, UTF-16, `valid` on repetitions,
switches with sizes, integer expressions that overflow, terminators and padding,
parse instances; `--formats DIR` names another directory), the script

1. generates the Ada and the Python parser,
2. generates two dump programs from the same `ClassSpec`s with `AdaDiff`
   (`tests-overlay/.../specgenerators/AdaDiff.scala`, which takes its names from
   `AdaClassCompiler` as `AdaSG` does): one in Ada, one in Python. A dump has
   one line `path = value` for every parameter, field, instance (value and
   parse instance), element of a repetition and nested value, in the order of
   the description: integers and enumerations in decimal, booleans 0 or 1,
   floats as the hex of their bits (`nan` for every NaN), bytes and strings as
   the hex of the raw bytes (Python encodes its string again with the
   encoding of the field), `absent` for a member that is not there,
   `path.size = N` for a repetition, `path.case = Name` for the chosen case of
   a switch that is not all integers. Processed fields are dumped decoded. A
   failure anywhere while the whole value is walked, in a parse instance, an
   element, an instance or `Parse`, gives the single line `FAILED` on both
   sides (and a `#why` line, which the comparison ignores). `contents` fields
   are not dumped, as the Ada parsers do not keep them; the parsers check them,
   and a mismatch is a failure.
3. makes the inputs: the data file and `--inputs N` (default 200) changes of it
   with a fixed seed. The first eight are the same for every format (empty,
   zeros, 0xff, one byte less, half, one zero byte more, twice, without the
   first byte). Then every position of the data file is changed on its own, in
   a random order, as far as two thirds of the inputs reach, so that no field is
   missed (a byte order that is wrong in one field shows only if that field is
   changed to something that is not its own mirror image). The rest flip bits,
   overwrite bytes, truncate, extend, duplicate, delete or insert ranges, and
   overwrite with a number or string taken from the description (magic numbers,
   `valid`, case labels, enumeration values), also several of them together. They
   come in batches, and a mutant whose Python dump has a shape that no earlier
   input had (another case of a switch, a member that is there or not, another
   kind of failure) becomes a seed of the later ones. The same files go to both
   programs.
4. builds all Ada dump programs with `gprbuild`, with run-time checks on and
   contracts executed (`-gnata`, `KAITAI_STRUCT_CONTRACTS=on`), one project
   in the output directory,
5. runs both programs on every input (all inputs in one process; a process
   that dies or hangs is run again one input at a time) and compares.

The Python runtime is taken from `kaitai_struct_python_runtime`, cloned to
`$HOME/.cache/kaitai_struct_python_runtime` at a pinned commit
(`KAITAI_PYTHON_RUNTIME` names another checkout), since the code that this
compiler generates uses `KaitaiStream.substream`, which the release 0.11 of
`kaitaistruct` on PyPI does not have.

### Reading the result

`DIR/results.md` has a table of the classes of all inputs, a table per format
(inputs, how many Ada and Python parsed, the leaves of the seed and of all
inputs with the same dump, the classes), the formats that were skipped with the
reason, and every difference with its smallest input. The same is printed as a
summary. Inputs and the dumps of the differences are kept in `DIR/inputs/<format>/`
and `DIR/diffs/<format>/` (`<input>.bin`, `.ada`, `.py`).

| Class | Meaning |
|---|---|
| same dump | both parsed and the dumps are equal |
| both fail | both gave `FAILED` |
| dump over the limit | the dump is larger than 8 MB, both gave up at the same line; not compared further |
| Python timeout or memory | Python did not finish or ran out of memory (3 GiB; a repetition of billions of empty elements), not compared; not a failure of the script |
| known | a difference of `KNOWN_DIFFERENCES` in the script, each with the reason; counted, not hidden |
| values differ | both parsed, a line differs: the first differing line is given |
| only Ada fails / only Python fails | one side gave `FAILED`, the other a dump; the `#why` of the failing side is given |
| Ada exception | the Ada program raised an exception, or a precondition or postcondition failed |
| no result | a program crashed or timed out |

The exit status is 0 only if there is no input of the classes `values differ`,
`only Ada fails`, `only Python fails`, `Ada exception` and `no result`, and no
program failed to build. Inputs with the same cause are one difference in the
list. A format is `skipped` if the backend rejects it, it has no test with a
data file, or no dump can be generated; the reason is in the table.

A comparison that finds nothing says little unless the inputs get far enough:
look at the columns `Ada ok` and `Python ok` (a format where all inputs fail on
both sides tests only the first field) and at the leaves per format.
`--reuse` keeps the generated parsers, dumps and inputs of an earlier run, so
that a generated Ada parser can be changed by hand to see whether the
comparison finds the change.

### Comparing `Write` with the Python target

```
scripts/diff-python.sh --write                    # as above, and every parsed input is written
scripts/diff-python.sh --write --out /tmp/diffw --inputs 50 bytes_pad_term position_abs
```

With `--write` the script generates the Ada parsers with `--read-write` (a format
that the backend rejects with the option is skipped, with the reason) and the
Python classes with `--read-write` too. The format must have been parsed by Ada;
then, for every input that Ada parses, there are five checks. Each has the
outcomes ok, known, different and skipped; the summary and `results.md` show a
table of them.

| Check | What is compared |
|---|---|
| `write` | Ada parses the input and calls `Write` into a target of twice the size plus 16 bytes; it must not fail |
| `ada-reread` | Ada parses the bytes it wrote and dumps them; the dump equals the dump of the input |
| `py-reread` | Python parses the bytes that Ada wrote; its dump equals the dump of the input |
| `idempotent` | Ada parses what it wrote and writes again; the bytes equal the first output |
| `py-bytes` | Python parses, checks (`_check`) and writes (`_write`) the input; its bytes against Ada's |

A string with a terminator of more than one byte (`strz` in UTF-16 or UTF-32) has no `py-bytes`: the Python target
rejects `--read-write` for it (`multibyte terminators cannot be serialized yet`), the script records the message and
the check is skipped. The other four checks apply to it as to every format.

The first three are the rule of `Write` (docs/codegen.md, Writing): what is
read back is the value that was written. A dump line of a member that `Write`
does not write is left out of the comparison (the parse instances that `Write` does not write, see "Parse
instances" in docs/codegen.md, and the value instances that name them); the instances that it writes are compared. The bytes themselves may differ from the input; the script
says how: `exact` (the same bytes), `prefix` (the output is a prefix of the input,
because the rest was never read) or `canonical` (a documented cause: unread bits,
padding and what follows a terminator, an unused rest of a substream are
written as zeros or as the padding byte); the dump must still be equal. The
classes of the seed of every format are in the table of `results.md`.

`py-bytes` is where the targets differ, and the script tells apart: `same value,
other bytes` (both outputs parse to the value of the input; the first offset and
the two bytes are given), `ANOTHER VALUE in the bytes of Ada` or `of Python`
(the bytes of one side do not parse to the value of the input; this is the
finding to look at first), a Python writer that crashed or gave no result
(`Python writer: NORESULT`, never counted as equal), and `skipped` where Python
cannot write the format or cannot read the input. A difference in the bytes
can be given a reason in `KNOWN_WRITE_DIFFERENCES` in the script (id, check,
format, detail, reason, optional test), and is then counted as known, not
hidden, as for `KNOWN_DIFFERENCES`. The entries are `pad-term-only-byte` (the rest of a field with a terminator and
no padding byte is the terminator byte in Ada and 0 in the Python target), `cut-unused-rest` (a type cut at a
terminator, with `size-eos`, or with a `size` and padding that does not read all of the cut: Ada writes the bytes of the
cut that it kept, the Python target writes zeros, or fails where the terminator is 0), `instances-not-written` (a parse instance that `Write` does not write, which the Python target writes after the seq, so its output is longer; no description has one since such a description is rejected with `--read-write`), `instance-not-parsed` (an instance does not parse, so `Write` fails with its reason, as `_fetch_instances` does), `instance-reaches-position` (an instance that writes nothing, at a position beyond the end of what was written: `Write` goes there and the bytes between are zeros, the Python target writes nothing there), `python-window-over-instance` (an instance overlaps the bytes of a substream that the value inside reads only in part: the Python target writes the substream into its parent after the instances, so its zeros replace the instance; Ada keeps both values), `instance-bytes-of-input` (a parse instance whose value does not read all the bytes that it covers, the bytes after the terminator of a string with a size or the rest of a window: Ada writes the bytes of the input there, the Python target zeros; the value is the same), `process-unused-rest` (a window with `process` that the
value does not read fully: the bytes of the input in Ada, zeros processed in Python), `nan-quiet` (a signalling NaN),
`root-eof-after-cut` (an instance with `_io.eof` of the root, where `Write` does not write the data after the
value), and `python-timeout`. What stays different is a finding. The first run over all formats had one: `Write`
did not write a terminator with `consume: false`, so that the output of 10 formats of the suite did not read back as
the same value; with that corrected nothing stays different.

The Python writer needs the whole output area at the start (a `BytesIO` of the
size of the input, which the generated code writes into and seeks in), so
the script takes the highest position that was written, or the position of the
stream if that is higher, as the length of the output; with a parse instance
that Python writes and Ada does not the lengths differ and the beginning is
equal.

The test of the tool is the same as for the parsers: change the generated
`Write` by hand (`--reuse` keeps the generated code), for example a wrong
byte, and the run reports `ada-reread`, `py-reread`, `idempotent` and
`py-bytes` for the format; a program that raises or gives no result is
`different` with the reason, and not `ok`.

### Comparing the builders

```
scripts/diff-python.sh --build                    # as --write, and the parsed values are built again through the builders
scripts/diff-python.sh --build --inputs 40 x_build_nest x_build_rep
```

`--build` includes `--write`. For every input that Ada parses and writes, of a format whose top-level type has a
builder, the Ada dump program makes the value again from its accessors through the builders of the type and of the
types nested in it, in the order of the description, and checks that no step fails, that the bytes are those of
`Write`, and that the Ada and the Python dump of the bytes equal the Ada dump of the input. The Python target has no
builder; its `_write` of such an object is not compared. A format whose top-level type has no builder is counted in the
section "Builders" of `results.md`.

### Comparing the setters with the Python target

```
scripts/diff-python.sh --set                      # as --write, and the fields that have setters are set, checked and written
scripts/diff-python.sh --set --inputs 400 x_set_flat x_set_if x_set_size
```

`--set` includes `--write`. For every input that Ada parses, for each of the first eight fields of the top-level
type that have a setter (docs/codegen.md, Changing a value), the Ada dump program takes the values the old one, 0, 1, the old
one plus 1 and minus 1, the greatest the setter accepts (the largest value of the type, or of the width of a bit
field), and up to four numbers of labels of the enumeration, and for each value: copies the parsed value, calls the
setter, calls `Check`. Where `Check` holds it dumps the value (what was set) and writes it. The fields of the values
nested in the top-level type are set too, as `a.b.c` (the value is taken with its accessor, changed by the setter of its
type and put back with the setter of the type that holds it, from the inside out; depth three, at most four fields of each
type and sixteen of them in all for a description); the Python side assigns the attribute along the path and calls
`_check` of every object on it, innermost first, because the `_check` of the Python target does not descend into a
nested value. The lines of the instances of the values on the way down are not compared with the input, as they read what
was set. A field that is only there under an `if` is set where it is there. Python takes the same combinations: it assigns the attribute, calls `_check` and
writes. The checks, with the outcomes of `--write`:

| Check | What is compared |
|---|---|
| `write` | where `Check` holds, `Write` must not fail (a failure would be a value that `Check` accepts and `Write` cannot write) |
| `reread` | Ada parses the bytes it wrote and dumps them; the dump equals the dump of the value that was set. Where `Check` holds and the value does not read back as it was set, that is the unsoundness that `Check` must not have |
| `input` | outside the field that was set and the instances, the dump of the bytes equals the dump of the input: setting one field changed no other |
| `py-reread` | Python parses the bytes that Ada wrote; its dump equals the Ada dump |
| `py-check` | `Check` holds exactly where the `_check` of the Python target holds (skipped for enumerations and floats, which the Python target holds in other forms, and where it cannot parse the input) |
| `py-bytes` | where both hold and write, the bytes are equal |

A difference can be given a reason in `KNOWN_SET_DIFFERENCES` in the script, as for the writers; the entries are
`root-eof-after-set` (an instance with `_io.eof` of the root takes another value over the shorter output, as
`root-eof-after-cut` of `--write`), `cut-unused-rest-set` (as `cut-unused-rest` of `--write`, in `x_cut_nested`) and
`window-beyond-target` (`buffered_struct`: a window of a plain size is only checked to be large enough for the type, so a
size larger than the room that the script gives the written bytes makes `Write` fail with `Capacity_Exceeded`). A `py-check` where `Check` fails and `_check` of the Python target holds is
counted as known with the id `ada-stricter`, without an entry: `Check` states relations of the fields that were set
(the presence of a field that has an `if`, the size of bytes and strings) that the Python `_check` does not compare;
where `Check` holds and `_check` fails, the difference is reported. The numbers of the runs of the acceptance of M11 are in `compiler/DIFF.md`.
