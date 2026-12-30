# Kaitai Struct for Ada and SPARK

[Kaitai Struct](https://kaitai.io) describes binary formats in `.ksy` files and
generates parsers from them. This repository makes Ada a target language:

- a **runtime library** in SPARK that generated parsers are built on, and
- a **backend for the Kaitai Struct compiler** that generates such parsers.

The aim is that a parser generated from a `.ksy` description is proven free
of run-time errors for *any* input, so that a malformed or malicious file can
at worst be rejected. GNATprove proves the library and the generated parsers
automatically.

**Status:** usable for a large part of the language, not complete. The
compiler generates parsers for 302 of the 334 formats of the Kaitai Struct
test suite, all of them proven, and rejects the rest with an error that names
the construct; [compiler/SURVEY.md](compiler/SURVEY.md) has the list. Of the
320 tests of that suite 285 pass, one fails because of a documented
difference, two cannot be translated, and 32 are for formats that are
rejected ([compiler/SUITE.md](compiler/SUITE.md)). With the option
`--read-write` the compiler also generates `Write`, which writes a parsed
value again, for 300 of them (238 tests write their input back, 45 write
something that parses to the same value, none fails; a format with an instance that `Write` would
leave out is rejected with the option), setters for the number fields (integers,
enumerations, Booleans, bit fields) with a function `Check` that `Write` requires.
There are no operations yet that change bytes, strings or elements. A nested package
`Builder` of a type makes the bytes of a value from nothing, field by field, with
the order, the lengths and the counts checked by the proof of the caller (for 310
of the 543 types of the test suite; the others say why they have none).
The
[plan](https://github.com/ThyMYthOS/kaitai_struct_ada_runtime/issues/1) (in
German) tracks what is decided, measured and done.

## Properties

- **No heap, no exceptions, no secondary stack.** The library and the
  generated parsers run on a light run-time library on a microcontroller.
- **Zero copy.** A stream is a cursor over a buffer the caller owns. Byte
  arrays and strings are slices of that buffer, and repetitions are parsed
  again when asked for instead of being stored.
- **Failures are values.** A read that cannot be carried out records the
  reason in the stream and delivers zero; the first failure is kept.
- **Proven.** GNATprove proves all run-time checks and the functional
  contracts of the library, and all run-time checks of generated parsers, so
  both can be built with checks left out.
- **Measured.** Design decisions rest on instruction counts on x86-64 and on
  a simulated Cortex-M4; the programs are under `bench/`.

## A generated parser

From

```yaml
meta:
  id: hello_world
seq:
  - id: one
    type: u1
```

the compiler generates a package that is used like this:

```ada
with Hello_World;
with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;

procedure Example (Buffer : Bytes) is
   S : Stream := Open (Buffer);
   R : Hello_World.T;
begin
   Hello_World.Parse (R, Buffer, S);
   if Hello_World.Valid (R) then
      --  Hello_World.One (R) is the byte; reading it from a result that
      --  is not valid would violate a precondition, which GNATprove finds
      null;
   else
      --  Status (S) tells why
      null;
   end if;
end Example;
```

A generated specification documents itself: the package begins with the
call of `Parse` to use, and every declaration has a comment that says what it
delivers and what it requires, with the `doc` texts of the description where
there are any. [docs/codegen.md](docs/codegen.md) describes what generated
code looks like and why. `examples/` holds generated parsers with their
descriptions; `examples/showcase` uses most constructs in one description.

`This`, the value, is the first parameter of every operation of a generated
package that has it, so that the caller may write the object first. GNAT allows
that for untagged types as an extension, which the caller switches on with
`pragma Extensions_Allowed (On);` in the unit (or `-gnatX` for the build):

```ada
pragma Extensions_Allowed (On);
...
   R.Parse (Buffer, S);                 --  Hello_World.Parse (R, Buffer, S)
   if R.Valid then                      --  Hello_World.Valid (R)
      Byte := R.One;                    --  Hello_World.One (R)
```

It is not standard Ada, and it finds only the operations that the package of the
type declares; a caller that does not use it writes `Parse (R, Buffer, S)`.
[docs/codegen.md](docs/codegen.md) says what works and what does not.

## The library

| Package | Content |
|---|---|
| `Kaitai.Types` | integers, `Bytes`, `Slice`, the status of a stream |
| `Kaitai.Streams` | the stream: integers, bit fields, byte arrays, terminated byte arrays, `contents`, substreams, elements of repetitions |
| `Kaitai.Decoding`, `Kaitai.Encoding` | integers from and to bytes at an index |
| `Kaitai.Bits`, `Kaitai.Floats` | bit field arithmetic; floats from their bits |
| `Kaitai.Byte_Arrays` | search, comparison, minimum and maximum, without copying |
| `Kaitai.Strings` | validity and character count for ASCII, UTF-8, UTF-16 and UTF-32, conversion to UTF-8, numbers from and to text |
| `Kaitai.Composing`, `Kaitai.Texts` | making bytes and strings that the input does not hold: `to_s` of an integer, concatenation, `reverse`, in an array of the caller; a bounded value for them |
| `Kaitai.Arithmetic` | integer arithmetic of expressions that cannot overflow |
| `Kaitai.Float_Arithmetic` | floating point arithmetic of expressions that cannot overflow, and `to_i` |
| `Kaitai.Processing`, `Kaitai.Zlib` | `process`: xor, rotation, zlib decompression |
| `Kaitai.Arenas` | hands out parts of an array of the caller |
| `Kaitai.Writers` | the counterpart of the stream for writing |
| `Kaitai.Files` | reads a file into a buffer; in `kaitai_struct_files.gpr`, since it needs a file system. A project that uses it names that project file itself (`with "kaitai_struct_files.gpr";`): the Alire crate adds only `kaitai_struct.gpr` to a project that depends on it, so that it builds on a run-time library without files |

All of it is in SPARK and proven, except the body of `Kaitai.Files`, which
handles the exceptions of the Ada file packages and is tested instead.

## The compiler backend

`compiler/` is an overlay over the upstream
[Kaitai Struct compiler](https://github.com/kaitai-io/kaitai_struct_compiler)
at a pinned commit.

```sh
scripts/build-compiler.sh             # clones upstream, applies the overlay, builds; prints the launcher
<launcher> -t ada --outdir out format.ksy
<launcher> -t ada --read-write --outdir out format.ksy   # with Write
scripts/generate-examples.sh --check  # the parsers under examples/ are what the compiler generates
scripts/survey.sh --prove             # all formats of the Kaitai Struct tests: generate, compile, prove
scripts/run-kaitai-suite.sh           # the tests of the Kaitai Struct test suite; --round-trip also writes
```

[compiler/README.md](compiler/README.md) describes the build (what it needs,
what the script does, the same steps by hand) and lists what is supported and
what is rejected.

A release has the built compiler as a file (`kaitai-struct-compiler-ada-VERSION.zip`,
which needs only Java) and the crate as an archive with its manifest for an
Alire index; `scripts/package-release.sh` makes them, and the workflow
`release.yml` checks them and attaches them when a release is published. The
compiler is distributed under the GPL, version 3 or later, as upstream is.

## Layout

| Path | Content |
|---|---|
| `src/`, `files/` | the library |
| `compiler/` | the backend for the Kaitai Struct compiler |
| `examples/` | descriptions with the parsers generated from them |
| `docs/codegen.md` | the rules generated code follows |
| `docs/target-tests.md` | stack, time and flash of the tests on the microcontroller, and what an integrator provides |
| `tests/` | the tests, run on the development machine, and a fuzz program for the parsers |
| `tests/target/` | the programs that run the same tests on a simulated STM32F4 |
| `bench/` | measurements that back design decisions |
| `scripts/` | toolchain installation, checks, simulator, compiler build |
| `kaitai_style.gpr` | coding style shared by all projects |

## Building and checking

The toolchain comes from [Alire](https://alire.ada.dev).
`scripts/install-toolchain.sh` installs pinned versions of everything on
Debian or Ubuntu; it is what the CI uses.

```sh
alr build                 # the library
scripts/check.sh          # everything the first CI job checks
scripts/check.sh prove    # a single step
```

| Step | What it shows |
|---|---|
| `format` | sources are formatted with `gnatformat` |
| `build` | the library builds without warnings in all configurations |
| `test` | the tests pass on the development machine, and every test package is run by a part of the tests that the programs for the STM32F4 run too |
| `fuzz` | the parsers survive input changed at random, with checks on and contracts executed |
| `prove` | GNATprove proves all checks of the library and of the parsers under `examples/` |
| `target` | the tests pass on a simulated STM32F4 with a light and an embedded run-time library, in three programs that each fit the flash |
| `bench` | the benchmarks build and agree on their results |
| `doc` | GNATdoc finds a documentation comment for every declaration that a user of the library or of a generated parser sees |

### Tests

All test packages are in `tests/src/`, except those that need the host: `tests/host/files_tests` (it needs a file
system), the fuzz program and `tests/host/tests_main`, the program for the development machine. The packages are
run by three procedures, `Tests_Part_1`, `Tests_Part_2` and `Tests_Part_3`. `tests_main` runs all three and
`files_tests`. On the simulated STM32F4, `tests/target/run.sh` builds one program for each part
(`tests/target/src/target_tests_*.adb`) and runs it in Renode. The embedded run-time library leaves little of the
1 MiB flash of the board, so no program could hold all tests. Now each program uses between 57 and 74 percent of the
flash with the embedded run-time library and fewer with the light one. `run.sh` prints the use of the flash, the
instructions and the checks of each program and the sum of the checks, which is that of the host program without
those of `files_tests`; it fails if a program does not print `PASSED` or needs more than the flash. It also measures
how much of the 8 KiB stack of each program is used (a pattern in the stack area that is read back after the run) and
fails if less than 2 KiB are left; `docs/target-tests.md` has the numbers and says what an integrator has to
provide. A new test package goes into `tests/src/`, and its `Run` into the part with the most room.
`scripts/check.sh test` fails if a package `*_tests` is in no part. When no part has room, a new part needs a
procedure `Tests_Part_N`, a program `target_tests_N.adb` with its entry in `Main` of
`tests/target/kaitai_struct_tests_target.gpr`, and a call in `tests_main`.

A second CI job builds the compiler and checks that `examples/` is what it
generates. A third runs the step `prove` with GNATprove 16.2.0, the newest of
the Alire index, beside the pinned 16.1.0: a project that takes the crate from
Alire proves with the newest, and its provers are of other versions.
`scripts/use-gnatprove.sh 16.2.0` fetches that version for a run on the
development machine. The CI keeps the answers of the provers from run to run;
once a week a separate workflow runs the step `prove` without them, with both
versions.

## Configuration

Scenario variables of `kaitai_struct.gpr`:

| Variable | Values | Meaning |
|---|---|---|
| `KAITAI_STRUCT_CHECKS` | `enabled`, `proven` | `proven` leaves run-time checks out; a parser then needs less than half of the instructions |
| `KAITAI_STRUCT_CONTRACTS` | `off`, `on` | `on` checks contracts at run time, for testing |
| `KAITAI_STRUCT_RESTRICTIONS` | `off`, `on` | `on` compiles under the restrictions of a light run-time library |
| `KAITAI_STRUCT_SUBDIR` | name | keeps builds for different targets apart |

Compile code that uses the library with `-gnatn`. The read operations are
small and meant to be inlined; without it a parser needs 50 to 70 percent
more instructions.

## Limits to know about

- The proof covers run-time errors and termination, not the size of the
  stack. A type that contains itself, or is part of a cycle of types, is parsed
  recursively up to a fixed depth; `docs/codegen.md` says what a level costs. `Kaitai.Zlib` needs about
  2 KiB of stack.
- A light run-time library does not notice a stack overflow, and the embedded one does not either. The tests for the
  microcontroller measure the stack use of every program; `docs/target-tests.md` has the numbers and what a user has to
  size.
- Generated parsers do not store repetitions and do not keep references to
  parent values; `docs/codegen.md` lists what differs from other Kaitai
  Struct targets.

## License

MIT, see [LICENSE](LICENSE).
