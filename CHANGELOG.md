# Changelog

## Unreleased

### Added

- `io: _root._io` on a parse instance of a nested type, and `_root._io.size` in a nested type: the stream over the
  whole buffer, as in the top-level type. Eight more formats of the gallery are generated (81 of 192):
  `archive/android_bootldr_huawei`, `archive/android_dto`, `archive/mozilla_mar`, `filesystem/gpt_partition_table`,
  `font/grub2_font`, `game/fallout_dat`, `game/quake_pak` and `serialization/microsoft_cfb`. With `--read-write` they are rejected, as every description with an instance that
  has an `io` (see "Changes that break").
- `Write` writes a parse instance of the top-level type that has `io: _root._io`: the stream of the top-level type is
  the stream of the top-level value, so the instance is one without `io`. Three of our own descriptions are generated
  with `--read-write` again (`x_instances`, `x_root_io_imported`, and `x_kept`, whose `seq` needs such an instance).
- `Write` writes a parse instance with `io: _root._io` of a type under the top-level type (the data of an entry of a
  table, at an offset in the file): `Write` of the top-level type ends with a pass over all the values,
  `Write_Root_Instances`, that writes each such instance at its position in the output. Seven formats of the gallery
  are generated with `--read-write` again (`archive/android_bootldr_huawei`, `archive/android_dto`,
  `archive/mozilla_mar`, `filesystem/gpt_partition_table`, `font/grub2_font`, `game/fallout_dat`, `game/quake_pak`),
  and `x_root_io_nested` of our own.
- `Write` writes a parse instance that reads the window of a field (`io: x._io`, `io: _root.x._io`), in the same pass:
  the instance lies in the output where it lies in the input, at `Kaitai.Streams.Offset` of the place where its
  parse began. `network/hccap` of the gallery, `instance_io_user` of the suite, `x_io_window` and `x_inst_beyond` are
  generated with `--read-write` again.
- `Write` writes a parse instance whose type holds the type that has it, where `Parse` does not read the instance (a
  node with the offset of the next one, the entry of a directory with those of its children): `Write_Instances` and
  `Write_Root_Instances` of such a type call themselves for the value of the instance and have the parameter `Depth`,
  which ends the calls; a chain that does not end fails with `Limit_Exceeded`. `serialization/microsoft_cfb` of the
  gallery and `cast_to_top` of the suite are generated with `--read-write` again; `compiler/diff-formats/x_inst_self`
  compares a chain and a tree with Python. An instance whose type is part of a cycle of types that is broken in the
  package `Deferred` stays rejected with the option.
- `Kaitai.Streams.Offset (S, Buffer)`: the position of a stream counted from the start of the buffer and not from that
  of the stream.
- `compiler/GALLERY.md`: the inventory of the format gallery, with every reason of every rejected format.
- The CI proves the library and the parsers under `examples/` with GNATprove 16.2.0 as well as with the pinned
  16.1.0, on every push and in the weekly proof without cached answers. `scripts/use-gnatprove.sh` fetches a second
  version.
- `Valid` of a generated type says that each bit field of N bits (N below 64) that the record holds is below 2**N. A
  caller that has a valid value can now prove the guard `Has_X` of a value instance that computes with a bit field,
  and that what the accessor of the field returns is in its range; neither was provable outside the generated package
  before. The accessors and the record are as they were, and `Parse` has the same instructions.
- `Kaitai.Arithmetic.Sign_Extend (Value, Bits)`: the lowest `Bits` bits of `Value` read as a two's complement, for a
  signed quantity in a bit field, which the description language does not have. Its postcondition gives the range.

### Changes that break

- A parse instance of the top-level type with `io: _root._io` reads from the stream that `Parse` was given
  (`This.Io`), not from a stream over the whole of `Buffer`. The two are the same where `Parse` is given a stream over
  the whole buffer; where it is given a part of it, the instance now reads from that part, as the other targets do. A
  top-level type whose only parse instances are such ones gets the component `Io`, `Belongs_To`, and the precondition
  `Belongs_To (This, Buffer)` on the procedures of the instances (`filesystem/gpt_partition_table` of the gallery).
- With `--read-write`, a description with a parse instance that `Write` does not write is rejected, with a message that
  names the instance: one with an `io` other than the stream of its type, or whose type contains itself or is part of a
  cycle of types. `Write` left such an instance out before, and the bytes that only the instance reads were zeros in
  the output or missing at its end, without a message (`network/hccap` was written without its EAPOL frame). Twenty
  descriptions are rejected for it: `cast_to_top` and `instance_io_user` of the suite (300 of 334 are generated with
  the option, 302 without), ten formats of the gallery (69 of 192 with the option, 81 without) and eight of our own.
  Without the option they are generated as before.
- The Alire crate names only `kaitai_struct.gpr` as its project file. Alire adds every project file a crate names to
  the projects of a crate that depends on it, so `kaitai_struct_files.gpr` was built for every user, and it does not
  compile on a run-time library without `Ada.Streams.Stream_IO` (the light and embedded ones of a microcontroller). A
  project that uses `Kaitai.Files` now says `with "kaitai_struct_files.gpr";` itself; Alire has the file on the project
  path.
- A description that imports a description with `_root._io` in it is rejected. It was generated before where the use
  was in the top-level type of the imported description, and read from the whole input instead of the stream of the
  field, without an error.

### Fixed

- `Kaitai.Arithmetic.Bit_Shift_Right` is proven with GNATprove 16.2 too: one of its assertions was not proven at
  `--level=1` by the provers of that version (Z3 5.4.1, cvc5 1.4.2, Alt-Ergo 2.6.5), and has two steps before it now.
- An enumeration with one label whose number is negative gave functions `To_<Enum>` and `To_Integer` with an empty
  chain of `if` expressions, which did not compile. They are the `case` expressions of an enumeration with one label.
- A description whose only computation is `~` (or whose only negative number is that of an enumeration label) gave a
  package without the `use type` clause for `Kaitai.Types.S64`, which did not compile.
- `Write` of a parse instance at a position that is counted from the end of the stream (`pos: _io.size - 4`), which
  does not read up to the end, gave an output that was shorter than the stream of the input, in which the position is
  another one: the output read back as another value (150 of 171 inputs of `x_inst_from_end`). Zeros now follow such
  an instance up to the size of the stream of the input.
- A `switch-on` with a case whose type is named as a reserved word of Ada (`entry`, `record`) gave a variant with a
  component of that name, which did not compile. The component and the variant are `Entry_Value` and
  `X_Is_Entry_Value` there.
- A member that is renamed to `X_Field`, because its name is one that the generated code derives (a field `x_raw`
  beside a field `x` with `process`), beside a member `x_field` gave two declarations of the same name, which did not
  compile. The renamed member is `X_Field_2` there.
- A repeated parse instance `x` beside a field `x_count`, which is the count of the instance, gave code that did not
  compile (`"Count_Field" is undefined`).

## 0.7.0 (2026-12-12)

The write path is complete for what the compiler generates. With `--read-write`, `Write` writes every format that
`Parse` reads, the numbers of a value can be changed and checked before they are written, and a value can be built
from nothing, field by field, with the order, the lengths and the counts in contracts that GNATprove checks in the
caller. The comparison with the Python target covers writing, changing and building. Without the option the
generated code is the same as that of 0.6.0.

### Results

- The compiler generates parsers for 302 of the 334 formats of the Kaitai Struct test suite, as 0.6.0 does, and all
  302 are proven free of run-time errors. With `--read-write` it generates the same 302 (0.6.0: 281), all proven: no
  format of the suite is rejected only with the option any more.
- Of the 192 formats of the format gallery it generates 73, and 71 with `--read-write` (68). `image/gif` has checks
  that are not proven and `image/webp` and `image/wmf` a flow warning, as in 0.6.0; the other formats are proven.
- Of the 320 tests of the suite 285 pass and none fails unexpectedly (`compiler/SUITE.md`). With parsing, writing and
  comparing, 240 tests pass and 45 give a documented canonical form (0.6.0: 242 and 24, of 266); none fails.
- On 82410 inputs of 410 formats the Ada parsers and the Python parsers give the same result or both fail, except
  for 690 inputs with a documented difference (`compiler/DIFF.md`). New: 11652 inputs written and read back by both
  parsers, 92081 combinations of a field and a value set, checked and written, and 5664 values built through the
  builders, without an unexplained difference.
- 568 of the 1223 types of the suite, the gallery and our own descriptions have setters, and 687 have a builder
  (`compiler/SURVEY.md`, with the reasons for the others).
- The library and the parsers under `examples/` are proven (3454 and 10706 checks), and so are all 127 descriptions
  of our own that are compared with Python (0.6.0: 75), 125 of them also with `--read-write`.
- All tests but those of `Kaitai.Files` run on the simulated STM32F4 as well (19481 checks on the host, 19441 on the
  target with each run-time library).

### Changes that break

None for callers of code generated without `--read-write`: the code that the compiler of 0.6.0 generated for the
formats of the test suite and of the gallery is the same, byte for byte (616 and 150 files compared). The library
only gains operations (`Kaitai.Writers.Seek_Zeroed`, `Write_Bytes_Term_Multi`, the ghost functions `Window_First` and
`Window_Last`, `Kaitai.Streams.Span`); the postcondition of the ghost function `Kaitai.Writers.Same_Window` says more
than before.

With `--read-write` every format that 0.6.0 generates is generated, and no subprogram or type of a specification of
0.6.0 is gone or has another profile (574 files of the suite and 140 of the gallery compared; 509 and 140 differ,
by what is new). Three things behave differently, all described under "Changed" and "Fixed" below:

- `Write` writes the parse instances that lie in the stream of their type, so its output can be longer than that of
  0.6.0, and it fails if such an instance of the input does not parse, where 0.6.0 wrote the value without it.
- `Write` of a type that has setters requires `Check (This)`. `Parse` ensures it, so a caller that parses and writes
  is proven as before.
- `Write` of a field with `terminator` and `consume: false` writes the terminator, and a value cut from bytes that
  does not read all of the cut is written with the rest of the cut.

### Changes to the proof

- As for 0.6.0, the results were proven with the answers of the provers from earlier runs (the cache of GNATprove);
  the weekly workflow proves the library and the examples without them.
- A caller of a builder is proven only if it follows the order, the lengths and the counts of the description. One
  misuse is accepted and documented: two builders of parents that are started with the very same writer before a byte
  is written (`docs/codegen.md`, Building a value).

### Known limits

The limits of 0.6.0 hold, with these changes:

- `Write` fails if a parse instance of the input does not parse, as the Python target does.
- Parse instances with another `io` than the stream of their type, and those of types that contain themselves, are
  not written (6 formats); four formats are rejected only with `--read-write` (`compiler/SURVEY.md`).
- There are setters for numbers, enumerations, bit fields, Booleans and nested values as a whole, not for bytes,
  strings or the elements of a repetition, and not in a type with parse instances or a `switch-on` field. A value
  cannot grow or shrink.
- There is no builder for a type with parse instances, `process`, `repeat-until`, or repeated strings or bytes; such
  a type says why in a comment. A builder writes bytes; it does not make a value in memory.
- The builders add lines and proof time to every type that can have one (for five formats 56 % more lines and 21 %
  more proof time than `--read-write` without them) and no code to a program that does not call them, if it is
  linked with `--gc-sections`.

### Added

- `--read-write` generates a package `Builder` in every type for which it can, which makes the bytes of a value from
  nothing: `Start`, then one step per field in the order of the description (`Put_X` for numbers, enumerations, bit
  fields, strings and bytes; `Begin_X` and `End_X` for a nested value, a repeated nested value and a `switch-on` with
  integer cases; `Finish_X` for `repeat: eos`). The contract of each step says which step comes next (`Next_Step`, an
  `if` is skipped in the postcondition of the step before it), a length or count that the caller gave is in the
  precondition of what it governs, every step requires the writer of `Start` (`Window`), and a parent with a nested
  field keeps the writer at which the value that it began starts (`Element_Start`), which the end of the value must
  find in the window of the finished child, so a caller that builds a nested value on the wrong writer, in the wrong
  order, with the wrong length, with too few elements, or ends an element with the finished builder of another
  element is rejected by GNATprove (docs/codegen.md, Building a value, with the callers that were tried and the one
  that is accepted). The builders keep the values that later fields read (`if`, `size`, `repeat-expr`, `valid`,
  `switch-on`) also from nested values built before (`hdr.len`, `hdr.flags.has_opt`), flags, enumerations compared with
  a label, and `valid` over siblings. A type that has parse instances, `process`, a parameter that is not a
  number or a Boolean, a cycle, a byte order from a value, or fields whose elements are not numbers or nested values
  has the comment `There is no Builder: <reason>.` instead. New with the option: `examples/build_model` with
  `tests/host/build_model_tests.adb`; `x_build_flat`, `x_build_state`, `x_build_nest`, `x_build_rep`, `x_build_eos`,
  `x_build_switch`, `x_build_term`, `x_build_param`, `x_build_nestopt`, `x_build_valsib`, `x_build_hdrlen`, `x_build_flagif` and
  `x_build_validsib` of `compiler/diff-formats`;
  `Kaitai.Writers.Window_First` and `Window_Last` (ghost), which make `Same_Window` provably transitive; `X_Elements` for the
  fixed-size repeated numbers of a type with a builder; `scripts/diff-python.sh --build` rebuilds every parsed value
  through the builders of its types and compares the bytes with those of `Write` and the dumps of both parsers. The
  generated code without the option is the same as before.

- `--read-write` generates setters for the numbers of a type, a function `Check` and a `Write` that requires it. A
  setter `Set_X (This, [Buffer,] Item)` changes an integer, a bit field, a Boolean, an enumeration (`Set_X_Value` for the
  integer in the data and `Set_X` for a label) or the bits of a float (`Set_X_Bits`) of the private `T`, with the frame of
  the other fields in its postcondition. `Check (This)` says whether the value can be written: `Valid`, the `valid` of
  the fields that have setters, the `if` of a field (the flag that `Parse` kept is what the condition says) and the plain
  `size` of bytes and strings (the slice has the size that the expression gives). `Write`, `Write_Seq` and
  `Write_Instances` have `Check (This)` in their precondition, and the postcondition of `Parse` is
  `(if Valid (This) then Check (This))`, so a caller that parses and writes is proved as before; one that sets and writes
  without `Check` is rejected by GNATprove. A number that something reads (a count, a `switch-on`, an argument, a field
  after a `consume: false`, a type that has parse instances or a nested type that has) has no setter, and the comment of
  its accessor says why (docs/codegen.md, Changing a value). A value of a type of the description that has setters is put
  back as a whole, `Set_Hdr (This, [Buffer,] Item : Header_Type.T)`, after its own setters changed it; the relations of
  the parent that read it (`size`, `if`, a `valid`, the room of a window of a plain size) are in the `Check` of the
  parent, or the field has no setter. A type with a repetition has setters for the numbers that the repetition does not
  read (the postcondition keeps the count). Bytes, strings and elements have none yet.
  New with the option: `examples/set_model` with `tests/host/set_model_tests.adb`, `x_set_flat`, `x_set_if`,
  `x_set_size` and `x_set_model` of `compiler/diff-formats`. The code generated without the option is the same as
  before. `scripts/diff-python.sh --set` sets the fields, also those of nested values, and compares what `Check` accepts and what is
  read back, in Ada and in Python (`compiler/README.md`).

- `--read-write` writes the parse instances with a position (`pos`): `Write` writes them at their position in the stream
  of their type, after all of the fields of that stream, so that a field that follows a nested value does not replace
  its instances (a type that has instances, or a nested value that has some in its stream, has `Write_Seq` and
  `Write_Instances` besides `Write`; call `Write`). An instance that `Parse` does not keep is written with the bytes of
  the input that it covers (from its position to where its parse ended, the whole window for a `size`), so that
  instances that overlap, and the bytes that a value does not read, give back what the input had in any order; one that
  `Parse` keeps (the `seq` needs it) is written from its value. New in `Kaitai.Writers`: `Seek_Zeroed`, which goes to a
  position beyond what was written and writes zeros between (proved, with tests); new in `Kaitai.Streams`: `Span`, the
  bytes between two states of a stream, without a precondition (proved, with tests). An instance
  that the `seq` needs and whose position depends on `_io.pos` or `_io.eof` (`instance_in_repeat_expr` and
  `instance_in_repeat_until` of the test suite) is written where `Parse` read it: with the option `T` has the component
  `X_At`, the position of the stream at that place, and `Write` goes there (`Seek_Zeroed`); the generated code without
  the option is the same as before. An instance whose type has a parameter of the type that has the instance
  (`enum_to_i_class_border_1`) is written; only a type that contains it through fields or instances is not. A type
  whose `seq` needs an instance that `Write` cannot write (an `io` other than the stream of the type, `_io.size` in a
  type that keeps no stream, a type in a cycle or in the stream of one, a `size-eos` type, an instance whose type writes
  bytes that it does not read) is still rejected, with the reason (`compiler/rejected/write_seq_needs_instance_*`,
  `write_kept_instance_filler`, `write_kept_instance_io`). New with the option: `x_write_inst`, `x_inst_nest`,
  `x_inst_order`, `x_inst_bits`, `x_inst_names`, `x_inst_clash`, `x_inst_span`, `x_inst_pos` and `x_inst_param_back` of
  `compiler/diff-formats`.

- `scripts/diff-python.sh --write` compares `Write` with the Python target: Ada parses and writes every input it
  accepts, Ada and Python read the bytes back and must find the value of the input, and where the Python target can
  write, its bytes are compared with Ada's. Known differences are counted with a reason (`compiler/README.md`).

- `--read-write` generates a field whose type is an integer of different kinds, chosen by a value (`switch-on` with
  cases such as `u1`, `u2le` and `s4be`): `Write` evaluates the `switch-on` again, as the Python and the Java target
  do, and writes the value with the width, the sign and the byte order of the case that applies. The type of the
  parser is the same as before. New with the option: `non_standard`, `switch_integers`, `switch_multi_bool_ops` and
  `valid_switch` of the test suite, `code_6502` of the format gallery, `x_cond_parse`, `x_made_switch` and
  `x_switch_size` of `compiler/diff-formats`. A switch whose cases include a bit field is rejected.

- `--read-write` generates a field of an opaque type: `Parse` keeps the span of the input that the foreign `Parse`
  read (`Kaitai.Streams.Between`) and `Write` writes those bytes again, as it does for a field with `process`. The
  package of the opaque type needs no `Write`, and a parser generated from another description serves as it is. The
  type that holds such a field has `Belongs_To` and `Write` has the parameter `Buffer`, which must be the input. New
  with the option: `opaque_external_type`, `opaque_external_type_02_parent`, `opaque_with_param` and
  `type_ternary_opaque` of the test suite, `x_opaque_field` and `x_opaque_term` of `compiler/diff-formats`. An opaque
  type that is a case of a `switch-on` or an element of a repetition that is not cut at a terminator is rejected with
  the option. `scripts/diff-python.sh` generates the description that an opaque type stands for and
  compares its members, and `--write` compares the write support of the Python target with it.

- `--read-write` generates a field of a user type that is cut from bytes with a `size` and a terminator or padding
  (`struct_pad_term` and `struct_pad_term_equal` of the test suite, `x_cut_size` of `compiler/diff-formats`): the value
  is written into a `Subwriter` over the cut, followed by the bytes of the cut that it did not write, the terminator
  and the padding. A type in a cycle with such a field is still rejected.

- `--read-write` generates a string with a terminator of more than one byte (`strz` in UTF-16 or UTF-32), with a
  `size`, with `size-eos`, with `pad-right`, with `include`, with `consume: false`, with `eos-error: false`, and as an
  element of a repetition: the value and the terminator are written by `Kaitai.Writers.Write_Bytes_Term_Multi`, which
  refuses a value that would not read back with the terminator, and the terminator is left out where the value is
  not a whole number of units or the writer has no room for all of it. New with the option: `str_pad_term_utf16` and
  `term_strz_utf16_v1` to `v4` of the test suite, `x_utf32`, `x_term_multi`, `x_term_multi_size`, `x_term_multi_eos` and
  `x_term_multi_cycle` of `compiler/diff-formats`. The Python and the Java target reject these strings with
  `--read-write`, so `scripts/diff-python.sh --write` has no bytes of another target to compare with and checks the
  value that is read back by Ada and by the Python parser.

- `Kaitai.Writers.Write_Bytes_Term_Multi` writes bytes and a terminator of several bytes, as `Write_Bytes_Term` does
  for one byte. It fails with `Validation_Expr` if the bytes are not a whole number of units as long as the terminator
  or one unit is the terminator (see `Kaitai.Byte_Arrays.Find_Multi`), and writes nothing then.

### Changed

- The generated `Write`, `Write_Seq` and `Write_Instances` of a type that has setters (`--read-write` only) have
  `Check (This)` in their precondition, and `Check` of a type that has a field of such a type includes the `Check` of
  that field (`Valid` of a type that has setters does not; of a type that has none it does; it is part of the contract
  only, nothing is executed). The `Parse` of a type of a fixed length that another type cuts from a window of a plain
  size also says how many bytes it consumed, and so do the types of its fields. `Parse` gives `Check` in its postcondition, so a
  caller that parses and writes without changing the value is proved without a new line (`examples/write_model` and the
  other examples with `--read-write`, and the tests that use them, are unchanged); a caller that builds the value in
  another way does not exist, as `T` is private. The code that is generated without the option is the same as before.

- `Write` of a description with a parse instance with a position fails now if the instance does not parse (a position or
  size beyond the data, a `valid` that does not hold), with the reason of the instance, as the Python target does. An
  input that parsed and was written before, without the instance, is not written now. The alternative, to leave out such
  an instance, was measured and rejected: the output did not read back as the input for 215 of 1427 such inputs
  (`docs/codegen.md`, Writing).

### Fixed

- `Write` of a field of a user type that is cut from bytes at a terminator, with `size-eos`, or with a `size` and
  padding could write a value that parses to another value when the type reads fewer bytes than the cut holds: the
  bytes it did not read were lost, so that a type that reads to the end of its stream (an `eos-error: false` field,
  `size-eos`, a repetition to the end) found another end, and the terminator or the bytes of an opaque type that
  stopped early were not written. `Parse` keeps the cut as the component `X_Raw`, and `Write` writes the value into
  a `Subwriter` over the cut and then the bytes of the cut that the value did not write; an element of a repetition
  is cut again from a copy of the cursor, and an opaque type writes the whole cut (`X_Span`). The type that holds
  such a field has `Belongs_To`, and `Write` has the parameter `Buffer`, as for a field with `process`. New with the
  option: `x_cut_term`, `x_cut_eos`, `x_cut_nested`, `x_cut_bytes`, `x_cut_zero`, `x_cut_rep` and `x_cut_switch` of
  `compiler/diff-formats`. The suite formats `term_struct` to `term_struct4`, `repeat_eos_term_struct`,
  `repeat_n_term_struct`, `repeat_until_term_struct` and `x_cycle_write_cut` have another `Write` and are proven
  again. An opaque type cut at a terminator that is included is generated now.

- A `switch-on` over a Boolean with both the case `true` and the case `false` generated `when others => null` in
  `Parse` and `Write`, which GNAT reports as redundant, and `Parse` initialised `This` although every path assigned
  the field, which GNATprove reports as an unused assignment. The `case` is now complete without `others`, and such a
  field has no flag for "no case applies". `Write` of such a field with an `if` is generated now.

- `Write` of a field with `terminator` and `consume: false` wrote no terminator, as the next field reads it again
  and writes it. Where no field follows, the output had no terminator and could not be parsed (`term_bytes2`), and
  in a field of fixed size the value read back had the padding in it (`term_bytes4`). Now the terminator is written
  and the writer goes back to it.

## 0.6.0 (2026-12-09)

The compiler backend generates the bytes and strings that a description makes and the input does not hold: the text
of an integer, concatenations, f-strings, reversed strings, substrings, computed byte arrays, constants, and
conditional expressions between values that lie in different places. The caller gives the memory for them; a parser
still allocates nothing. The tests on the microcontroller measure the stack.

### Results

- The compiler generates parsers for 302 of the 334 formats of the Kaitai Struct test suite (0.5.0: 282) and rejects
  the others with an error that names the construct (`compiler/SURVEY.md`, with the reasons grouped). All 302 parsers
  are proven free of run-time errors. With `--read-write` it generates 281 (262), all proven.
- Of the 192 formats of the format gallery it generates 73 (68); `image/gif` has two checks that are not proven and
  `image/webp` and `image/wmf` a flow warning, as in 0.5.0.
- Of the 320 tests of the suite 285 pass (266) and none fails unexpectedly (`compiler/SUITE.md`). With parsing,
  writing and comparing, 242 tests pass (224) and 24 give a documented canonical form (24); none fails.
- On 71958 inputs of 358 formats the Ada parsers and the Python parsers give the same result or both fail, except
  for 690 inputs with a documented difference (`compiler/DIFF.md`).
- The library and the parsers under `examples/` are proven (3379 and 8828 checks), and so are all 75 descriptions of
  our own that are compared with Python (0.5.0: 52).
- All tests but those of `Kaitai.Files` run on the simulated STM32F4 as well, in three programs (19414 checks on the
  host, 19399 on the target with each run-time library), and each program has more than 2 KiB of its stack left.

### Changes that break

None for callers. Every format of the test suite and of the gallery that 0.5.0 generates is generated by 0.6.0,
without and with `--read-write` (634 and 594 files of the suite, 144 and 134 of the gallery compared). The
specifications have the same declarations. In seven of them (`js_signed_right_shift` of the suite, six of the gallery)
and in one body the expression of a value differs and gives the same value: `x >> n` of a value that is not negative is
`Divide (X, 2**N)` and `x << n` within the range is `Multiply (X, 2**N)`, which lets the provers bound the result.
`common/utf8_string` of the gallery, whose package did not compile, has another body (see "Fixed"). The library only
gains operations (`Kaitai.Composing`, `Kaitai.Texts`, operations of `Kaitai.Strings` and `Kaitai.Byte_Arrays`);
`Bit_And`, `Bit_Or`, `Bit_Xor` and `Bit_Shift_Right` of `Kaitai.Arithmetic` keep their profiles and gain
postconditions.

An accessor of a value that is made has a profile that 0.5.0 did not generate: `(This, [Buffer,] Storage : in out
Bytes; Last : out Length; Outcome : out Status_Kind)`, and a function that returns `Kaitai.Texts.Text (N)` where the
size has a bound of at most 1024 bytes (`docs/codegen.md`, "Made bytes and strings").

### Changes to the proof

- As for 0.5.0, the results were proven with the answers of the provers from earlier runs (the cache of GNATprove);
  the weekly workflow proves the library and the examples without them.

### Fixed

- **The stack of the tests on the microcontroller.** The test programs for the simulated STM32F4 ran over the 4 KiB
  stack of the environment task (`Tree_Tests` needs 4400 bytes) and passed by chance; they link 8 KiB now, the
  benchmark programs 32 KiB, and the run fails when less than 2 KiB are left. The library and generated parsers are
  not changed by this.
- **A repetition whose element takes `_io.pos` as an argument** (`common/utf8_string` of the gallery) generated a
  package that did not compile.

### Known limits

The limits of 0.5.0 hold, with these changes:

- A made value needs memory of the caller, and the caller sizes it: where the array is too small the accessor says so
  in `Outcome` and gives no value. A made value that `Parse` itself needs must have a size that the compiler can bound.
- A made string is a copy of bytes of the input. Erase the array where the input holds personal data.
- `substring`, `+` and `reverse` are generated for ASCII, UTF-8 and the encodings of one byte per character, not for
  UTF-16, UTF-32 or Shift_JIS. An offset of `substring` outside the string gives what Python gives; Java raises an
  error there.
- `.to_i` of a string from the input takes a sign and digits only; Python also accepts white space and underscores.
- Still rejected: `_parent` and `_root` as values, arrays as values, `_io` of a value from outside, a type that depends
  on a value where an accessor would have to know it, `.value` of a choice with a processed branch (32 formats of the
  suite; `compiler/SURVEY.md`).
- The stack is measured on the simulated STM32F4, not proven, and not measured on real hardware or with interrupt
  handlers of an application (`docs/target-tests.md`).

### Details

- Fixed: a repetition whose element takes what the stream says as an argument (`type: item(_io.pos)` with `repeat`)
  generated a procedure `Next` of the cursor that named the stream `S` of `Parse`, which it does not have, so that the
  package did not compile (`common/utf8_string` of the format gallery). The element is now parsed by a procedure of its
  own that both call. No other format of the Kaitai Struct suite, the gallery or `compiler/diff-formats` changes.
  `compiler/diff-formats/x_rep_io_arg.ksy` compares such repetitions with the Python target.
- The compiler generates `s.substring(from, to)`. Of a string that is a field it is a slice of the input without a copy
  (`Kaitai.Strings.Substring`), usable in `Parse` (`size`, `valid`, `if`, `switch-on`, comparisons); of a made value it
  is one more part of the made value (`Kaitai.Composing.Keep_Substring`); of a constant with constant offsets it is
  folded. ASCII, UTF-8 (the offsets count characters) and the encodings of one byte per character; UTF-16, UTF-32 and
  the other multi-byte encodings are rejected. An offset outside the string gives what Python gives (negative counts
  from the end, beyond the end is the end, empty if `to <= from`); see "What differs" in `docs/codegen.md`.
  `expr_str_ops` and `expr_ops_parens` of the Kaitai Struct suite are generated; `compiler/rejected/` loses
  `str_substring_const` and has `str_substring_utf16`, `str_substring_shift_jis` and `str_substring_made_utf16`.
  `examples/substring_values`, `compiler/diff-formats/x_substr_*.ksy`. The `!=` of a `valid` expression is now
  translated as the negation of `==`, so that a comparison of a parent's string with a literal can be passed whole.
  The Python target slices only the last piece of an f-string that has `substring` (a known difference of
  `scripts/diff-python.sh`).
- `Kaitai.Strings.Substring`, `Clamp_Offset`, `Substring_Size` and `Kaitai.Composing.Keep_Substring`; proven.
- `==` and `!=` of two boolean literals are decided when the code is generated, as for integers: `false == true` gave
  the condition `False = True`, which the Ada compiler warns about. No format that was generated before changes.
- The compiler generates `c ? a : b` where `a` and `b` are bytes or strings that do not lie in the same place: two
  slices of the input stay a slice (`Kaitai.Types.Slice'(if C then A else B)`, no copy, usable in `Parse`), a slice and
  a literal, a made value or the processed bytes of a field make a value that the accessor copies into `Storage`, and
  a use that needs part of it (`.length`, `.first`, `[i]`, a comparison) is evaluated on the chosen branch where it
  lies, which takes 3 to 47 instead of 123 to 211 instructions and saves 276 bytes of text in a description of six such
  uses. A condition that is known when the code is generated chooses its branch, and the branch that is not chosen is
  not translated. Processed branches: `xor` with a literal, an integer or bytes that the description gives, `rol` and
  `ror`; a choice between two fields of one user type of which one has `process` is an accessor that parses the chosen
  one. `combine_bytes`, `combine_str`, `process_coerce_bytes`, `process_coerce_usertype1` and `process_coerce_usertype2`
  of the Kaitai Struct suite and `archive/xar` of the format gallery are generated; `type_ternary` (`.value` of a
  processed user type that is chosen), `process_coerce_switch` and `type_ternary_opaque` with `--read-write` stay
  rejected. `not` of a literal is folded (`expr_3`: `(not False)` is `(True)`). `compiler/rejected/` loses
  `made_ternary_slice` and `bytes_ternary_const` and has `cond_user_types`, `cond_strings_encodings`,
  `cond_process_zlib`, `cond_process_key_field`, `cond_process_user_attr` and `cond_process_switch`.
  `examples/cond_values`, `compiler/diff-formats/x_cond_slice.ksy`, `x_cond_types.ksy`, `x_cond_process.ksy`,
  `x_cond_parse.ksy`.
- `Kaitai.Composing.Append_Xor_One`, `Append_Xor_Many` and `Append_Rotated`: append a slice after a cursor with the
  `xor` or the rotation of `Kaitai.Processing` applied, with the contract of `Append_Slice`; proven.
- `Kaitai.Arithmetic.Bit_And`, `Bit_Or`, `Bit_Xor` and `Bit_Shift_Right` have postconditions that bound the result for
  operands that are not negative (see "Masks and shifts" in `docs/codegen.md`), proven in a new body that converts with
  `Ada.Unchecked_Conversion`; they are `Inline_Always`, so that the instruction count is the same as before, with and
  without `-gnatn`.
  A value instance such as the digits and the sum of a packed decimal number (`(b & 0xF0) >> 4`, `digit * 10_000_000`
  and eight such products added) proves now; before, 42 of its 151 checks stayed open.
- The compiler generates `a << n` as `Multiply (A, 2**N)` where `n` is a literal and the range that it knows for `a`
  keeps the result in `S64`; the value is the same.
- `compiler/diff-formats/x_mask_shift.ksy`: masks, shifts, `|`, `^` and products of bytes, compared with the Python
  target.
- New package `Kaitai.Composing`: what bytes and strings need that a description makes and the input does not hold.
  `Append_Bytes`, `Append_Slice`, `Append_Copy`, `Append_Literal` and `Append_Integer` write after a cursor in an array
  of the caller with a flag `OK` that stays `False` after the first append that does not fit, so that the code for a
  value is a list of appends and one test. `Decimal_Size` gives the length of `x.to_s` (`-5` is `-5`, the least `S64`
  has 20 bytes, as in Python). `Reverse_Characters` reverses a UTF-8 or ASCII string in place by characters, and
  gives the same units for bytes that are not well formed UTF-8 without a failure.
- New package `Kaitai.Texts`: `Text (Capacity)`, a byte array or string of bounded size as a value (`Assign`,
  `Content`, `=`, `Equal`, `Equal_Literal`, `Compare`). A function that returns it as a constrained subtype needs no
  secondary stack, also on a light run-time library.
- Both are proven (no unproved check), tested on the host and on the target, including 310 reverse strings from Python
  (`scripts/gen-reverse-vectors.py`) and every malformed string of up to five bytes from a set of six.
  `docs/codegen.md` has the section "Made bytes and strings".
- The compiler generates value instances whose value is a constant array of bytes or a constant string (`expr_0`,
  `expr_bytes_cmp`, `expr_bytes_ops`, `str_literals`, `str_literals2` of the Kaitai suite). The constant is in the
  generated package once; the instance is a procedure `(This, Storage : in out Bytes; Last : out Length; Outcome :
  out Status_Kind)` and, up to 1024 bytes, a function that returns `Kaitai.Texts.Text (N)`. Uses in expressions read the
  constant; what is constant is folded when the code is generated (`+`, `.reverse`, `.to_s`, f-strings, `length`,
  `first`, `last`, `min`, `max`). Escapes and characters that are not ASCII are bytes of the array. Instances that are
  made from fields are generated too (next entry).
  A constant with `if` takes the `Buffer` where its condition reads a field; what is made of it is defined only where the
  condition holds. `examples/const_values`, `compiler/diff-formats/x_const.ksy`, `x_const_cond.ksy`, `x_const_alias.ksy`.

- The compiler generates value instances of bytes and strings that the description makes from fields: `x.to_s` of an
  integer, `a + b` of strings, f-strings, `s.reverse` (by characters for ASCII and UTF-8, by bytes for the encodings of
  one byte per character), `[a, b, 0x4b].as<bytes>`, `.to_s("ASCII")` of made bytes, a conditional expression between
  made values and constants, and their uses in comparisons, `.length`, `.size`, `.to_i`, `[i]`, `first`, `last`,
  `min`, `max`, `size`, `if`, `valid`, `repeat-expr`, `switch-on` and the parameters of a type. The accessor is a
  procedure `(This, [Buffer,] Storage, Last, Outcome)`, `Capacity_Exceeded` for an array that is too small, and where
  the description bounds the size to 1024 bytes also a function that returns `Kaitai.Texts.Text (N)`; nothing is kept in
  the parsed value, and `Parse`, `T`, `Valid` and `Belongs_To` do not change for descriptions that make nothing. A
  made string has the bytes of its parts; a mixture that needs a conversion of encoding is rejected. Newly generated and
  proven, tested and compared with the Python target: `bcd_user_type_be`, `bcd_user_type_le`, `enum_to_i`,
  `enum_to_i_invalid`, `expr_3`, `expr_bytes_non_literal`, `expr_fstring_0` of the Kaitai suite, and
  `android_bootldr_asus`, `lzh`, `dos_datetime`, `vfat` of the format gallery. `examples/made_values` and
  `examples/made_limits`, `compiler/diff-formats/x_made_*.ksy`; `compiler/rejected/` has five descriptions fewer
  (`str_concat_field`, `str_fstring_field`, `str_int_to_s_field`, `str_reverse_field`, `cast_bytes_list` are generated)
  and six more (`made_*`). `docs/codegen.md` "Made from fields" has the numbers that decided the design (a comparison of
  a concatenation with a slice piece by piece takes 61 instructions instead of 254) and what a caller must reckon with
  on the stack.
- `x >> n` of a value that is not negative by a literal is generated as `Divide (X, 2**N)`: the same instructions, the
  same text size, and the range of the result is known. The generated code of `js_signed_right_shift`, `android_img`,
  `swf` and `x_mask_shift` changes in this line.
- Library: `Kaitai.Composing.Append_Byte` and `Reverse_Bytes`, `Decimal_Size` as a visible function with bounds of the
  number of digits, `Kaitai.Byte_Arrays.Equal_At`, `Kaitai.Texts.Compare` with bytes and slices, `First_Byte`,
  `Last_Byte`, `Min_Byte`, `Max_Byte`, `To_Integer_OK`, `To_Integer`; `Bit_Or` and `Bit_Xor` of two bytes or two
  16-bit values are bounded by 255 and 65535. All proven.
- The programs for the simulated STM32F4 report their stack use and fail when too little is left.
  `scripts/renode-run.sh` fills the stack of the environment task with a pattern, reads it back and prints `stack: N of
  M bytes` (also `interrupt stack:` and `secondary stack:`); it fails if less than 2 KiB of the stack are left (the
  embedded run-time library needs 1.8 KiB to report an unhandled exception). `tests/target/run.sh` uses it: 3972, 1996
  and 4396 of 8192 bytes with the light run-time library, 4032, 1984 and 4400 with the embedded one; with
  `STACK_SIZE=0x1000` it fails, as it should. `bench/target` was measured the same way, all 105 programs of both
  run-time libraries in the three modes, and its stack was too small: `target_instance` used all 4096 bytes and
  `target_repeat` with 1000 elements needs 24.7 KiB, so the benchmark programs link 32 KiB now (the next deepest
  program uses under 0.5 KiB). The time limit of the test programs is 4 simulated seconds: Renode runs 100 million
  instructions per second, not 200, so the 2 seconds were room for 200 million and `target_tests_1` took 181 million;
  that, not the stack, is why a program with more tests failed with "did not print DONE". `docs/target-tests.md` is new
  and says what an integrator has to provide.

## 0.5.0 (2026-12-06)

The compiler backend writes late fields of types that contain each other, generates parse instances that read
nothing beyond the end of the data, `_io` in value instances, strings in UTF-32 and comparisons with literals in
Shift_JIS and IBM437. An error of 0.4.0 in the accessor of a field with `process` in a cycle is fixed. A release has
the compiler and the crate as files, and the documentation of the library is published.

### Results

- The compiler generates parsers for 282 of the 334 formats of the Kaitai Struct test suite (0.4.0: 280) and rejects
  the others with an error that names the construct (`compiler/SURVEY.md`). All 282 parsers are proven free of
  run-time errors. With `--read-write` it generates 262 (260), all proven.
- Of the 320 tests of that suite 266 pass (264) and none fails unexpectedly (`compiler/SUITE.md`). With parsing,
  writing and comparing, 224 tests pass (222) and 24 give a documented canonical form (24); none fails.
- On 64320 inputs of 320 formats the Ada parsers and the Python parsers give the same result or both fail, except
  for 581 inputs with a documented difference (`compiler/DIFF.md`).
- The library and the parsers under `examples/` are proven (2781 and 7562 checks), and so are all 52 descriptions of
  our own that are compared with Python (0.4.0: 44).
- All tests but those of `Kaitai.Files` run on the simulated STM32F4 as well, in three programs (19116 checks on the
  host, 19101 on the target with each run-time library).

### Changes that break

None for callers. Every format of the test suite that 0.4.0 generates is generated by 0.5.0 with the same
specification, without and with `--read-write` (572 and 532 files compared). Four bodies differ in one line: a
parse instance that can read nothing calls `Seek_Or_End` instead of `Seek`, so it succeeds at a position beyond the
end of the data where it failed before (`enum_to_i_class_border_1`, `instance_io_user`, `position_abs`,
`valid_fail_repeat_inst`). The library only gains an operation (`Seek_Or_End` in `Kaitai.Streams`).

### Changes to the proof

- The results of this release were proven with the answers of the provers from earlier runs (the cache of
  GNATprove). A workflow of the CI proves the library and the examples without them once a week.

### Fixed

- **The accessor of a field with `process` in a cycle at `Depth` 0.** For a type that contains itself or is part of
  a cycle, where the field with `process` is kept as bytes and its value is parsed by an accessor of the type itself,
  the accessor parsed the value with `Depth - 1` also where `Depth` is 0: a range check that GNATprove could not prove,
  and a `Constraint_Error` with run-time checks on instead of the status `Limit_Exceeded` that the other accessors of
  a cycle give. The accessor now fails with `Limit_Exceeded` there. `Parse` of such a type no longer has a
  `Subprogram_Variant` where it does not call itself (a field of a user type with `process` is not parsed by `Parse`),
  which GNATprove reported as a warning. `examples/process_cycle` shows the type and its test checks the status at
  `Depth` 0; `compiler/diff-formats/x_cycle_process` compares it with Python. The generated code of every other format is
  unchanged.

### Known limits

The limits of 0.4.0 hold, with these changes:

- With `--read-write`, a late field of types that contain each other with `size`, `size-eos`, `terminator` or
  `process` is written now. Still rejected are a late repetition whose elements are cut from bytes and a late field
  cut with a `size` and a terminator or padding.
- The stack that a level of types that contain themselves or each other needs was measured on the Cortex-M4
  (`docs/codegen.md`): at most 368 bytes for a level of `Write`. The proof still does not cover the size of the stack.
- `_root` in a description whose top-level type contains itself stays rejected, as do the previous element of a
  repetition (`x[_index - 1]`) and the order, the length and the comparison across encodings of strings in Shift_JIS
  and IBM437.
- A parse instance beyond the end of the data whose type asks `_io.pos` fails where the other targets succeed.

### Details

- **`--read-write` for a late field cut out of bytes.** In types that contain each other, a late field with `size`,
  `size-eos` or `terminator` is written now: the value is parsed again from the bytes the record keeps (or the ones the
  accessor is given), written into a `Subwriter` of the size of the field and joined, so a byte of the size that the
  value inside does not use is written as zero, as outside a cycle. A late field with `process` is written as the
  processed bytes the record keeps. Where `Deferred.<Type>_Write` is put together, a `Write_Open_<Field>` procedure of
  the type evaluates the size. Still rejected, with a message and a description under `compiler/rejected/`: a late
  repetition whose elements are cut from bytes and a late field cut with a `size` and a terminator or padding.
  `examples/cut_chain` has `--read-write` and a test of `Write`; `compiler/diff-formats/x_cycle_write_cut` has a
  round trip against Python. Code generated without `--read-write` and for other types is unchanged.
- **Stack per level of a cycle.** `docs/codegen.md` gives what a level of `Depth` costs on a Cortex-M4 for `Write`
  and for the late fields and instances, measured as frame sums and by running the examples on the simulated
  STM32F4: `Write` 256 to 368 bytes per level (`examples/tree` directories 368, links 288; `circular_a` 256),
  `Parse` of a late field with `size` 200, a late field with `process` and a late instance none (the operation is
  called by the program, one level at a time). Nested directories written at 9 levels, what `Max_Depth` 8 accepts,
  take 3.6 KiB of the 4 KiB of a light run-time library. No code changes.
- **The step `target` fails on warnings.** `tests/target/run.sh` builds the programs with `-gnatwe`, as the other
  steps do, and shows the output of the build if it fails. The reports of the last chance handler on a light run-time
  library (`-gnatw.X` in the project file) stay out of it.
- **All tests run on the simulated STM32F4.** The flash of the board (1 MiB) was full with the embedded run-time
  library, so the 17 test packages added since had run only on the development machine. The tests are now split into
  three parts (`Tests_Part_1` to `Tests_Part_3` in `tests/src/`, which now has all test packages except
  `tests/host/files_tests`), and `tests/target/run.sh` builds and runs one program for each part. Each uses at most
  64 percent of the flash with the embedded run-time library. It prints the use of the flash, fails if a program
  needs more than 1 MiB (the linker does not check the initial values of the variables; the old single program
  needed 1052208 bytes), and prints the sum of the checks of the programs (19079, those of the host program
  without the 15 of `files_tests`). `scripts/check.sh test` fails if a test package is in no part.
- **Documentation as HTML.** `DOC_HTML=DIR scripts/check.sh doc` also writes the documentation that GNATdoc makes
  of the library, the file streams and the parsers under `examples/` to `DIR` as HTML, with an `index.html` that
  leads to the three. The CI keeps it as the artifact `documentation` of every run and says on the page of the run
  what GNATdoc reports; the workflow `pages.yml` publishes the documentation of `main` as the GitHub Pages site of the
  repository.
- **Parse instances that read nothing, beyond the end of the data.** A parse instance of a single value that can read
  nothing (`size: 0`, `size: len` with a length of zero, a type whose fields are all absent) at a position at the end of
  the data or beyond it no longer fails: the other targets do not look at the position of a seek, only a read from it
  fails. `Kaitai.Streams` has a new procedure `Seek_Or_End`. A negative position still fails. Instances that always read
  something have the same code as before, and so has an instance whose type asks `_io.pos`: it still fails beyond the
  end, because the stream would stand at the end and not at the position that was asked for.
- **`_io` in a value instance.** `_io.size`, `_io.pos` and `_io.eof` of a value instance are the size, the position and
  the end of the stream as `Parse` left it: the record of such a type has the component `Io_End`, a copy of the stream
  (`expr_io_eof`). `_io.pos` and `_io.eof` are rejected where the other targets would give another value: in a type that
  is also read in the stream of its parent, and in an instance that an expression of the same type uses. Code of
  types without such an instance does not change.
- **Strings in UTF-32LE and UTF-32BE.** The compiler maps the two encodings to the validity check and the character
  count that `Kaitai.Strings` has for them, and encodes literals in them (four bytes for each character). A string in
  UTF-32 that is not made of whole groups of four bytes, holds a surrogate or a value above U+10FFFF fails, as in
  Python. `.to_i` of such a string is rejected, as for UTF-16.
- **String literals in Shift_JIS and IBM437.** `s == "こんにちは"` of a string in Shift_JIS, and `s == "░▒▓"` of one
  in IBM437, compile to a comparison of bytes: the compiler encodes the literal with the Java it runs in, for the
  characters that Java and Python map to the same bytes (checked for all one- and two-byte sequences). The library has
  no table of either encoding. A literal with the yen sign, the overline, U+2014 or U+2015, or with a character that the
  encoding lacks, is rejected, as are the order and `.length` of such strings (`valid_eq_str_encodings` is generated).
  Bytes of a field that are not a character of the encoding are still accepted where Python refuses them.
- **Files of a release.** A release has the Kaitai Struct compiler with the Ada backend as an archive that runs with
  Java alone (`kaitai-struct-compiler-ada-VERSION.zip`), the crate as an archive (`kaitai_struct-VERSION.tgz`) with
  its manifest for an Alire index, and their SHA-512 sums. `scripts/package-release.sh` makes them; the workflow
  `release.yml` runs it when a release is published, checks that the compiler from the archive generates the parsers
  under `examples/` and that the crate from the archive builds, and attaches the files.

## 0.4.0 (2026-12-06)

The compiler backend generates casts, parameters of a user type that are kept as a whole, parse instances that read
from the window of a field, repetitions whose elements depend on a value or have `process`, parse instances with
`repeat`, and types and descriptions that contain each other, with `Write` for them. GNATprove runs with a time limit
of five seconds for a check. Code generated by 0.3.0 does not change, and the library only gains operations
(`Min_Float` and `Max_Float` in `Kaitai.Decoding`).

### Results

- The compiler generates parsers for 280 of the 334 formats of the Kaitai Struct test suite (0.3.0: 262) and rejects
  the others with an error that names the construct (`compiler/SURVEY.md`). All 280 parsers are proven free of
  run-time errors. With `--read-write` it generates 260 (243), all proven. The proofs were run without answers of the
  provers from earlier runs.
- Of the 320 tests of that suite 264 pass (250) and none fails unexpectedly (`compiler/SUITE.md`). With parsing,
  writing and comparing, 222 tests pass (209) and 24 give a documented canonical form (24); none fails.
- On 62310 inputs of 310 formats the Ada parsers and the Python parsers give the same result or both fail, except
  for 421 inputs with a documented difference (`compiler/DIFF.md`).
- The library and the parsers under `examples/` are proven without answers of the provers from earlier runs (2772
  and 7440 checks).
- All 44 descriptions of our own that are compared with Python are proven (0.3.0: 21 of 23).

### Changes that break

None. Every format of the test suite that 0.3.0 generates is generated by 0.4.0 with the same text, specification
and body, without and with `--read-write` (262 and 243 formats, compared file by file), and so are the examples that
0.3.0 has. Nothing is removed from the library or changed in it.

### Changes to the proof

- GNATprove runs with `--level=1 --timeout=5` instead of `--level=1`, which is a limit of one second. Generated code
  is promised to be proven with these switches (`docs/codegen.md`); a project that proves generated parsers with
  `--level=1` alone can meet a postcondition of `Parse` that is not proved within one second.

### Known limits

- Constructs that are rejected: among others `to_s`, string concatenation, division of floats, value instances that
  are arrays, bytes or strings as a whole value from outside, a cast of a value to another type, and `_root` in a
  description whose top-level type contains itself (`compiler/SURVEY.md` has all of them for the test suite).
- With `--read-write`, a field of types that contain each other that is parsed late and has `size`, `terminator` or
  `process` is rejected.
- `Write` of types that contain themselves or each other parses the nested value again at every level, so the cost
  of a round trip grows with the square of the nesting (`docs/codegen.md`, "Writing types that contain themselves").
- A cast of the field of a `switch-on` to a case that the value is not has no value, and an argument outside the
  range of its parameter fails before the call; a float expression is not defined where a result would be infinity
  or an operand is an infinity or a not-a-number, and an integer expression where it leaves 64 bits. The other
  targets compute on in these cases (`compiler/DIFF.md`, "Known differences").
- The comparison with the Python parsers covers parsing only, not `Write`.
- There are no operations that change a parsed value or build one from nothing.
- The proof does not cover the size of the stack. A light run-time library does not notice a stack overflow; the
  depth of types that contain themselves or each other is limited to 8 by default for that reason. The stack that
  `Write` of such types and a late field cut out of bytes need for a level was not measured on the target.
- Only the zero-copy variant of generated code exists. Repetitions are parsed again when they are asked for.

### Details

- **A parse instance that closes a cycle.** Where no repetition and no field with `if` can open a cycle of types, an
  instance without `repeat` can: `Parse` does not read it, so the procedure that parses it moves to `Deferred`
  (`<Type>_<Instance>`), after the types, and a procedure of the type (`<Instance>_Open`) works out the stream at its
  `pos`. The types are one group with those that `Parse` goes through, so a walk through the instances is bounded by
  `Depth`; a type with no loop of `Parse` has no `Subprogram_Variant`. Rejected with a message that names the instance:
  `repeat`, `process`, `valid`, `io`, arguments, a type that depends on a value, an instance that an expression reads
  (`compiler/rejected/cycle_instance_*.ksy`). `nav_root_recursive` stays rejected; `docs/codegen.md` says what it
  needs. `compiler/diff-formats/x_cycle_inst*`, `examples/late_instance`.
- **A late field with `size`, `terminator` or `process`.** In types that contain each other, the field that is parsed
  late may be cut out of the bytes (`size`, `size-eos`, `terminator`, `size` with `terminator`) or have `process` with a
  key that reads no value. The record keeps the cut bytes as a slice (`X_Raw`, 16 bytes, where the stream that a late
  field without `size` keeps is 32); `Parse` parses the nested value from them with one level less, and the operation of
  `Deferred` parses it again. For `process` the operation takes `Storage`, undoes the processing into it and parses from
  there. A type whose only loop goes through a late field with `process` has no `Subprogram_Variant`. A key that reads a
  field is rejected (`compiler/rejected/cycle_process_key.ksy`); `cycle_size.ksy` is generated now, and `--read-write`
  still rejects these fields. `examples/cut_chain`, `compiler/diff-formats/x_cycle_cut`.
- **`--read-write` for types that contain themselves or each other.** `Write` of a type that contains itself or is
  part of a cycle has the parameter `Depth` and the variant of `Parse`; a field that `Parse` does not hold (a field of
  its own type, a late field, an element of a late repetition) is parsed again from the buffer and written one level
  down, and at zero the writer fails with `Limit_Exceeded`. The types of `Deferred` write themselves in pieces
  (`Write_Part_N`, `Deferred.<Type>_Write`); the `Write` of the top-level type is declared after `Deferred`, or is
  `<Description>.Deferred.Write` for descriptions that import each other. `examples/tree`, `circular_a` and
  `circular_b` have `--read-write`. A late field or repetition with `size`, `terminator`, `process` or a type that
  depends on a value, and a late repetition with `_index` or elements that can read nothing, are rejected with
  messages that name them (`compiler/rejected/write_cycle_*.ksy`). The cost of a round trip grows with the square of
  the nesting (516 instructions for one level of `examples/tree`, 7624 for nine, against 353 and 1481 for `Parse`);
  see "Writing types that contain themselves" in `docs/codegen.md`.
- **Time limit of the provers.** GNATprove runs with `--level=1 --timeout=5`
  (`kaitai_struct.gpr`, `tests/kaitai_struct_tests.gpr`, `scripts/survey.sh`):
  level 1 alone gives each prover one second for a check, and a few
  postconditions of `Parse` reached that limit, some of them only on a loaded
  machine (`x_kept`, `x_rep_self`, `x_rep_minmax`, `switch_cast`). Measured
  without the proof cache on the state before the casts: with five seconds all
  34 descriptions of `compiler/diff-formats` are proved instead of 31, and the
  library, the examples and the 272 and 250 surveyed parsers are proved as
  before. A check that is proved within a second takes no longer.
- **Whole values from outside.** A parameter of a user type, or of the type
  `struct` that is cast to one, that the type uses as a whole (`hw_param.as<hello_world>`)
  is a parameter of `Parse` and is copied into the record (`cast_to_imported2`,
  `imports_cast_to_imported2`); the precondition is `Valid` of the value where the
  stream has not failed and `Belongs_To` of it. An argument that may not exist is
  rejected. A parameter of a user type that is only read member by member is no
  edge of the graph of types that contain each other, so
  `enum_to_i_class_border_1` and `_2` generate (their value instance with `enum`
  is passed as an S64 enumeration). Bytes and strings as a whole stay rejected with
  messages that name them. See `examples/shared_header` and "A parameter of a user
  type that is used as a whole" in `docs/codegen.md`.
- **`io` of a field.** A parse instance with `io: X._io` or `io: _root.X._io`
  (`instance_io_user`) reads from the window of the field `X`, a field of a type
  with `size` or `size-eos`: `Parse` keeps the window in a component and gives it
  as `X_Window`; the procedure of an instance of another type takes it as the
  argument `Root_X_Window`. An `io` of `_parent`, an element, an instance or an
  expression, `if` or `repeat` on the field, and `_io` in an expression of the
  instance are rejected with messages. See `examples/string_table` and
  "The window of a field as `io`" in `docs/codegen.md`.
- **Casts.** `x.as<t>` is generated where it is the identity (`cast_to_top`) or
  picks a case: the field of a `switch-on` cast to the type of one of its cases
  (`cast_nested`, `switch_cast`) is `X_As_<Case>` and has no value where the field
  is another case (a known difference from Python, which returns the object of
  the other case; `compiler/diff-formats/x_cast_wrong.ksy`). An integer cast is
  accepted where its range lies within the type. A value instance that is a value
  of a type (a field, a kept element, a case, another value instance) is a
  function that returns it; one that is a parse instance that `Parse` does not
  keep is a procedure that parses it at every call. A parse instance of the
  top-level type in its own package no longer generates `.T`. A list made of
  values cast to `bytes` (`expr_bytes_non_literal`) and a cast of a value to
  another type are rejected with messages that name them. See `examples/casts`.
- **Known difference of `scripts/diff-python.sh`:** an argument outside the range
  of its parameter (`Arithmetic_Error` before the call in Ada,
  `compiler/diff-formats/x_param_range.ksy`).
- **Elements whose type depends on a value.** A repeated field with `switch-on`
  is generated (`switch_repeat_expr`, `switch_repeat_expr_invalid`): the element
  is a variant record `X_Element` with `X_Case` and `X_As_<Case>`, which `Next`
  and `Get_X` deliver; the value may use `_index` (`codes[_index]`). A switch
  with no `_` case and no size, and one whose cases are all integers, are
  rejected with an error that names it. With `--read-write` the elements are
  written as they were parsed.
- **Parse instances with `repeat`.** An instance with a position and `repeat`
  is generated (`instance_std_array`, `instance_user_array`,
  `valid_fail_repeat_inst`). One that the `seq` does not need and whose elements
  are structures, bytes or strings is a procedure `X (This, Buffer, Position,
  Outcome)` that checks all elements and gives the cursor of a repeated field;
  `Remaining (Position)` is the count, and `Next` delivers the elements. One that
  the `seq` needs, with `repeat-expr` or `repeat-eos` of integers of a fixed size,
  is kept by `Parse` as a slice, with `X_Count` and `.size`. The rest is rejected
  with a message that names it.
- **`process` on a repeated field.** A repeated field of bytes or structures with
  `process` is generated (`process_repeat_bytes`, `process_repeat_usertype`).
  `Next` delivers the raw element, and a procedure `X (This, Buffer, Raw, Target,
  Last, Outcome)` (`Storage` and `Result` for structures) undoes the processing of
  one element into an array of the caller, as for a field of a single value.
  `Write` writes the raw bytes. A key that uses `_index` or `_io` is rejected.

- **Descriptions that import each other** are generated (`imports_circular_a`
  and `_b` of the Kaitai Struct tests): the late parts of such a cycle are in a
  child package `<Description>.Deferred`, since the specifications of two library
  packages cannot `with` each other. This covers cycles of three or more
  descriptions and a cycle of descriptions without a cycle of types. See
  `examples/circular_a` and `circular_b`.
- **Nested types that contain each other** are generated: directly, through one
  or more repetitions, in a cycle of three types, and with the top-level type in
  the cycle. One use in the cycle is parsed when it is asked for, in a nested
  package `Deferred`, written last in the visible part of the library-level
  package: a repetition, or else a field with `if` that no expression reads (the
  first one, taking the types in the order of their names and the fields in the
  order of `seq`). The operations are named `<Type>_<Field>` (`Deferred.B_A`);
  the package of the type that has the field gets the functions `<Field>_Start`
  and `Depth` for them. `Parse` of every type in a cycle has the parameter `Depth`
  and a `Subprogram_Variant` that proves the recursion ends; a field that is kept
  in the record passes `Depth` on, every other use costs a level. Which use is
  chosen does not depend on the order of the types in the file. A cycle that
  cannot be broken is rejected with a message that names its types and fields.
  The name `deferred` is reserved. `examples/tree` shows it; the section "Types
  that contain each other" of `docs/codegen.md` has the rules, the cost in stack
  (168 to 256 bytes per level on a Cortex-M4) and what stays rejected.
- **Floats and strings in expressions over a repetition.** `.first`, `.last` and
  `x[k]` of a repetition of floats are generated, defined if the element is
  finite. `.min` and `.max` of floats are `Kaitai.Decoding.Min_Float` and
  `Max_Float` (proven, with tests in `tests/host`) and are defined only if every
  element is finite: Python and Java disagree about a not-a-number among the
  elements. `.min` and `.max` of strings are kept by `Parse` (`X_Min_Element`,
  `X_Max_Element`) in encodings whose byte order is the order of the characters
  (`expr_array`); other encodings are rejected with a message that names the
  encoding.

## 0.3.0 (2026-12-02)

The compiler backend generates floating-point expressions, elements of
repetitions in expressions, repetitions of bit fields, parse instances that the
`seq` needs, opaque types and custom `process`, and it documents what it
generates. The order of the parameters of generated operations changes, which
breaks callers of code generated by 0.2.0. The library gains
`Kaitai.Float_Arithmetic` and a few operations; nothing of 0.2.0 is removed from
it or changed.

### Results

- The compiler generates parsers for 262 of the 334 formats of the Kaitai
  Struct test suite (0.2.0: 227) and rejects the others with an error that
  names the construct (`compiler/SURVEY.md`). All 262 parsers are proven free
  of run-time errors. With `--read-write` it generates 243 (216), all proven.
  The proofs were run without answers of the provers from earlier runs.
- Of the 320 tests of that suite 250 pass (221) and none fails unexpectedly
  (`compiler/SUITE.md`). With parsing, writing and comparing, 209 tests pass
  (187) and 24 give a documented canonical form (23); none fails.
- On 55275 inputs of 275 formats the Ada parsers and the Python parsers give
  the same result or both fail, except for 149 inputs with a documented
  difference (`compiler/DIFF.md`).
- The library and the parsers under `examples/` are proven without answers of
  the provers from earlier runs (2561 and 6192 checks), and a workflow repeats
  that once a week.

### Changes that break

- **The order of parameters.** In generated code `This` is the first parameter
  of every operation of the visible part that has it: `Parse (Buffer, S, V)`
  becomes `Parse (V, Buffer, S)`, `Write (Buffer, V, Target, W)` becomes
  `Write (V, Buffer, Target, W)`, and the same for accessors, cursors and
  instances. A caller moves the argument that is the value to the front; a call
  that was missed does not compile, and calls with named parameters are not
  affected. The entry "BREAKING" under "Details" lists every operation.
- **Descriptions that are rejected now and were generated by 0.2.0:**
  - a bit field of one bit order that is read where bits of the other bit order
    may be left in the stream (`b4be` then `b4le` in the same byte). The parser
    of 0.2.0 gave such a field other bits than the other targets do;
  - a `valid` of a repeated field that uses the field itself
    (`valid: expr: _ < x.size` on `x`). The parser of 0.2.0 compared with the
    size of the whole field, the other targets with the number of elements
    read so far;
  - `_io.pos` and `_io.eof` in the `pos`, `size`, `if` or `valid` of a parse
    instance that no expression of the `seq` needs. The accessor of 0.2.0
    evaluated them at the start of the type, the other targets where the
    instance is first used.
  No format of the test suite is affected by the three.

### Changes to generated code

Besides the order of the parameters, parsers generated by 0.2.0 change in
these ways:

- `Get_X` of a repetition with a count whose elements can be empty ends at the
  first element that read nothing, as `Parse` does since 0.2.0, and no longer
  goes through every element up to the index.
- A specification has a documentation comment before every declaration and
  begins with the call of `Parse` to use.
- A `Parse` with a loop, an `if` or a `case` that reads from the stream has
  ghost statements `Advanced (S_Entry, S)` for the proof. They are not
  executed, and the object code is the same.
- The test of the range of an argument of a type stands between two
  `pragma Warnings`, and a comparison that the ranges of its operands decide is
  a constant.

The last three do not change what a parser accepts or delivers.

### Known limits

- Constructs that are rejected: among others casts, `to_s`, string
  concatenation, division of floats, value instances that are arrays or user
  types, parse instances with `repeat`, and a change of the bit order inside a
  byte (`compiler/SURVEY.md` has all of them for the test suite).
- A float expression is not defined where a result would be infinity or an
  operand is an infinity or a not-a-number, and an integer expression where it
  leaves 64 bits; the other targets compute on in both cases
  (`compiler/DIFF.md`, "Known differences").
- Of the 23 descriptions of our own that are compared with Python, two
  (`x_kept`, `x_rep_self`) have one postcondition of `Parse` each that the
  provers do not prove within their time limit of one second.
- The comparison with the Python parsers covers parsing only, not `Write`.
- There are no operations that change a parsed value or build one from
  nothing.
- The proof does not cover the size of the stack. A light run-time library
  does not notice a stack overflow; the depth of types that contain
  themselves is limited to 8 by default for that reason.
- Only the zero-copy variant of generated code exists. Repetitions are parsed
  again when they are asked for.

### Details

- Compiler, fixed: `_io.pos` and `_io.eof` in the `pos`, `size`, `if` or `valid` of a parse instance are rejected. The
  accessor of a parse instance runs after the parser, from the stream that `T` kept at the start of the type, so
  `pos: _io.pos + 2` after two bytes read byte 2 where Python reads byte 4, with no message. (An instance that an
  expression of the `seq` needs is parsed by `Parse` and may use both; see below.) `scripts/check-rejected.sh` and
  `compiler/rejected/` are new with this change: each description names the error it must give.

- Compiler, fixed: `Get_X` of a repetition whose elements may read nothing ends at the first element that reads
  nothing, as `Parse` does. `Get_Items (N - 1)` of a 5-byte input with a count of 2**32 - 1 ran four billion
  iterations. Example `repeat_n_empty`.

- Compiler: the message for an integer literal between 2**63 and 2**64 - 1 in arithmetic says that expressions are
  computed in signed 64 bits and that such a literal is accepted only as an operand of a comparison with an unsigned
  field or another literal; it said that the literal does not fit into 64 bits.

- Library: the loop invariant of `Construct` in the body of `Kaitai.Zlib` bounds the count of free codes by a table
  of constants, so that its overflow check is proved without the proof cache on a loaded machine. The code that runs
  is the same.

- Compiler: a `Parse` with a loop, an `if` or a `case` that reads from the stream declares a ghost constant `S_Entry` and
  states `Advanced (S_Entry, S)` after each such statement and after the last statement that reads, so that its
  postcondition `Advanced (S'Old, S)` is not proved in one piece. Without the proof cache the postconditions of
  `showcase` and `write_model` took 3400 and 3900 steps, about 1 s, and failed on a loaded machine; with the statements
  they need at most 0.7 s. They are for the proof only (`Assertion_Policy (Ghost => Ignore, Assert => Ignore)`); the
  object code does not change. 27 examples and 6 benchmark parsers are regenerated. `x_kept` and `x_rep_self` are not
  helped.

- Library: `Min_Element` and `Max_Element` of `Kaitai.Decoding` prove without the proof cache at level 1 in every run.
  Their loops are generic in the width, with one instance for each of 1, 2, 4 and 8 bytes: the preconditions of
  `Element` in the loop invariants took 3700 to 4700 steps and 0.9 to 1.5 s with the width as a variable, and
  no check of the unit takes more than 4300 steps with a constant. The contracts are unchanged.

- Compiler: a bit field of one bit order that is read where the stream may hold bits that a bit field of the other
  order left (`b4be` then `b4le`, a type of the other order after bit fields of its parent, bit fields of the parent after
  such a type, also where the number of bits depends on `if`, a repetition or a `switch-on`) is rejected with an error
  that names the field. Python, Java and C++ give the field the bits that were not consumed, `Kaitai.Streams` the bits
  that were, so the Ada parser printed other values on 34 of the inputs of one description of the comparison with
  Python (and `Write` did not write the bytes that were read). The compiler counts the bits of the fields modulo 8
  through the types, so that the order can change where the bits end at a byte boundary (`b6` and `b10`, a nested type,
  a substream, a read of whole bytes). No format of the test suite, of `compiler/diff-formats` or of `examples` is
  rejected or generated differently. New descriptions `compiler/rejected/bit_order_*.ksy` and
  `compiler/diff-formats/x_bit_order.ksy`.

- Compiler: the test of the range of an argument of a type is written between
  `pragma Warnings (Off, "condition can only be False if invalid values present")` and the pragma that switches it on
  again. Where the argument is a number of an element (`_index` passed as a parameter), the test is always true on a
  target whose `Length` is narrower than the parameter (the 32-bit STM32F4: 2**31 - 1 against `u4`), and GNAT says so
  (-gnatwc); the test is the same on every target. Example `repeat_index`.

- Compiler: where an expression uses a bit field of N bits (N below 64), the test that it fits S64 is `X <= 2**N - 1`,
  as long as `Kaitai.Arithmetic.Fits (X)` was. A value instance over a bit field (`n + 1`, `m + n`, `a.n + 1`,
  `kind.to_i + 1`) was unproved: the translator knows the width and asks no overflow question, and the accessor,
  which runs after Parse, knew nothing of the field. Example `bits_arith`, differential description `x_bits_arith`.

- Compiler: an expression with a float that a procedure evaluates (`if`, `size`, `repeat-expr`, `repeat-until`,
  `valid`, `pos`, `switch-on`, an argument of a type; in `Parse`, in the parser of an element of a cursor, in the
  procedures of instances and in `Write`) is evaluated by a subprogram of its own in the body of the package
  (`Eval_<Field>_<Kind>`, with `Global => null` and no postcondition) instead of being written into the procedure.
  The proof of `Parse` does not see the float operations, so that a `Parse` with eight float steps proves at level 1 where
  it did not before, and one with four of some kinds did not reliably; the executed instructions change by less than 3
  percent on x86-64 and on a Cortex-M4. Code for descriptions without a float in such an expression is unchanged.
  Example `float_steps` (nine float steps in one `Parse`, with a host test and a fuzz target). A product is asked about
  (`Multiply_OK`) where an operand is above 2**200, not 2**500, and an expression with more than 8 operations on floats
  is rejected: longer chains were not proved at level 1.

- `scripts/survey.sh --formats DIR` surveys the descriptions of `DIR` (for example `compiler/diff-formats`, whose
  parsers the survey did not prove before) instead of the formats of the test suite, and `--no-cache` proves without
  the cache that `GNATPROVE_CACHE` names. The header of the script says what a result with the cache means.

- Compiler: an expression that uses `.size`, `.first` or `.last` of a repeated parse instance is rejected with
  "parse instance `x` with `repeat`", as it was before the elements of repetitions were used in expressions, and not
  with "repeated field `x` (only `.size` is supported)", which is wrong for `.size`. New description
  `compiler/rejected/repeat_instance_size.ksy`.

- Compiler: the invariant of the loop of a `repeat: expr` that keeps `x[1]` says `I = 1` where it said `I <= 1`, which is
  the same for a loop that starts at 1, and which GNAT warns about (`-gnatwc`, "can never be less than"). Example
  `repeat_second`.

- Compiler: `Parse` no longer starts with `This := (others => <>);` only because a `valid` has a guarded test (the
  conversion of a bit field, an arithmetic question). The statement only fails the stream, so every component is
  assigned as before, and GNATprove reported the assignment as without effect (a flow warning, which the survey
  counts as not proven) for a repetition of bit fields with `valid`. Example `repeat_bits_valid`.

- Compiler: the element of a repetition of bit fields of N bits (N below 64) has a subtype of its own, `X_Element`, a
  `U64` range `0 .. 2**N - 1`, in the visible part. `Next`, `Get_X`, the element procedure and the kept elements
  (`X_First_Element` and the others) have it. Before, the bound was lost where the element left the procedure that
  read it, and an expression such as `nib.first + 1` or `_ + 1` could not be proven. The examples `repeat_bits` and
  `repeat_bits_use` changed with it (`Element : out X_Element`; a caller that passes a `U64` still compiles).

- Compiler: the loop of `repeat: until` over bit fields has `8 * Remaining + 8` turns, as `repeat: eos` has, and not
  one more. The `+ 1` after `Length'Last` could overflow, and GNATprove did not prove it (it is not a time limit). Eight
  per byte is enough: at most `8 * Remaining + 7` elements and the turn that finds the end of the data. Example
  `repeat_bits_use`.

- Compiler: floating-point expressions. Float literals, `f4` and `f8` fields (also under `if`, in a nested value and in
  `valid`), `+`, `-` and `*` between floats and with an integer, unary minus, the six comparisons, `?:`, `to_i`
  (truncation toward zero) and value instances of float type are generated, computed in `Kaitai.Floats.F64` with
  `Kaitai.Float_Arithmetic`. An expression whose result would be infinity, or that uses an infinity or a
  not-a-number, is not defined (`Has_X` is false, `Parse` fails with `Arithmetic_Error`); the questions `Add_OK`,
  `Multiply_OK` and `Truncate_OK` are asked only where the bounds that the translator tracks do not answer them. `valid`
  on a float compares as the other targets do, also for infinity and not-a-number. `f4` is computed in 64 bits, as
  Python does, not in 32 bits as Java and C++ do for `f4` with an integer. Division of floats and `%` are rejected.
  New formats generated: `floating_points`, `float_to_i`, `valid_fail_range_float`. Example `float_reading`; the
  comparison with Python has `compiler/diff-formats/x_floats` and `x_floats_seq` and a known difference for
  expressions with infinity. See `docs/codegen.md`, "Floating-point numbers".

- Compiler: `.first`, `.last` and `x[k]` with a constant `k` of a repetition in expressions, and `.min` and `.max` of
  integers of a fixed size. For integers of a fixed size (a slice) they decode from the buffer; `.min` and `.max` walk
  all elements at every evaluation (`Kaitai.Decoding.Min_Element`, `Max_Element`, new). For the other repetitions
  `Parse` keeps the elements that the description uses (`X_First_Element`, `X_Last_Element`, `X_Element_K`) in `T`: one
  copy per element for `.last`, a test per element for each of the others, and the size of an element in `T` per kept
  element. A value instance that is a repeated field under another name has no accessor of its own, and a value
  instance that is such an element returns it. New formats generated: `repeat_until_calc_array_type`,
  `repeat_until_term_bytes`, `repeat_until_term_struct`. Example `repeat_elements`, differential descriptions
  `x_rep_elements`, `x_rep_self` (a repeat-until that uses its own field) and `x_floats_rep` (floats of kept elements).

- Compiler: `valid` and `contents` on a repetition of bytes, strings or bit fields are checked on each element in
  `Parse`. Example `repeat_valid`.

- Compiler: repetitions of bit fields (`b1`, `bN`, and enumerations over them) with a cursor, and `_index` in the
  expressions of the elements of a cursor (`size: sizes[_index]`, `type: row(_index)`, the condition of `repeat-until`);
  the element procedure takes the number, the cursor keeps it. The early exit at an element that read nothing
  does not apply to such elements; a count from the data with elements that may read nothing is rejected unless the
  size is `x[_index]` of a repetition of integers. `Next` has `Belongs_To (This, Buffer)` as a precondition where the
  elements decode a slice of `This`. Examples `repeat_bits` and `repeat_index`.
- Compiler: a parse instance (`pos`, with or without `size` or `io`) that an expression of the `seq` needs
  (`repeat-expr`, `repeat-until`, `size`, `if`, `valid`, `switch-on`, an argument of a type, a value instance, another
  such instance) is parsed once by `Parse`, where it is first needed, and kept in `T`, as the other targets do, and its
  accessor is a function that returns the value (for a user type with the postcondition that it is valid). A failure in
  the instance fails `Parse`. `_io.pos` and `_io.eof` in its expressions are the position at the first use. A value
  instance that uses one is an expression function again. An instance that no expression of the `seq` needs stays a
  procedure that parses at every call, and `_io.pos` in it stays rejected. Rejected with a message: an instance that
  may not be evaluated at all when it is first needed (under an `if` of the field, per element, in a case of a
  `switch-on`), that needs a field read later, with `if`, `repeat`, `process`, a float or another `io`, and with
  `--read-write` a type whose `seq` needs one (instances are not written). New formats generated:
  `instance_in_repeat_expr`, `instance_in_repeat_until`, `position_in_seq`, `valid_fail_contents_inst`,
  `valid_fail_inst`. See `docs/codegen.md`, "An instance that an expression of the `seq` needs", and
  `examples/instance_kept`.
- Compiler: an expression may use one byte, `x[i]`, of bytes with `process: xor`, `rol` or `ror`: it is computed from the
  byte of the input in constant time without an array (`Kaitai.Processing.Xor_Byte`, `Xor_Many_Byte`, `Rotate_Byte`).
  `expr_if_int_ops` is generated. `zlib`, a custom process and every other use of a processed value stay rejected
  (`process_coerce_*` and `type_ternary` choose between a processed and an unprocessed value, which needs an array).
- Compiler: a comparison whose result the ranges of its operands decide (`u1 >= 0`) is a constant, as for literals, so
  that an `if` on it does not make a condition that is always true in the generated code.
- Compiler: BREAKING. In generated code `This` is now the first parameter of every
  operation of the visible part that has it. This breaks every positional call of
  generated code of 0.2.0: `Parse (Buffer, S, [arguments,] V)` becomes
  `Parse (V, Buffer, S[, arguments])`, `Write (Buffer, V, Target, W)` becomes
  `Write (V, Buffer, Target, W)`, `Samples (Buffer, V, I)` becomes
  `Samples (V, Buffer, I)`, `Next (Buffer, V, Position, Element)` becomes
  `Next (V, Buffer, Position, Element)`, `Get_X (Buffer, V, I, Element)` becomes
  `Get_X (V, Buffer, I, Element)`, and the same for `X_Bits`, `Has_X`, value
  instances, parse instances, processed fields (`X (V, Buffer, Target, Last,
  Outcome)`, `X (V, Buffer, Storage, Result, Outcome)`) and a field of the type
  itself. The other parameters keep their order. Operations whose object is a
  cursor (`Belongs_To (Position, Buffer)`, `Remaining`, `Has_Element`) and
  functions without `This` are unchanged. A caller adapts by moving the argument
  that is the value (for `Parse` the last one, the result) to the front; a call
  that was missed does not compile, since the value and the buffer have different
  types. The parameters, the contracts and the
  code of the operations are the same, and the generated unit changes in no other
  way (the call at the top of a package and the `@param` lines show the new
  order). The reason is the prefixed notation `V.Parse (Buffer, S)`,
  `V.Samples (Buffer, I)`, which GNAT offers for untagged types as an extension
  that the caller switches on (`pragma Extensions_Allowed (On);` or `-gnatX`); it
  is described in `docs/codegen.md` and tried in `tests/src/prefixed_tests.adb`
  and, proven, in `tests/src/prefixed_use.adb`. Generated code stays plain
  Ada 2012. Foreign code follows: the contract of an opaque type is
  `Parse (This : out T; Buffer; S; [arguments])`, so a package written for 0.2.0
  needs its `Parse` changed. `Decode` of a custom process is unchanged. The
  generated parsers of `bench/generated` and `examples/` are regenerated; the
  hand-written parsers of `bench/src` that imitate generated code were written
  before the change and keep their order.
- Compiler: opaque types (`meta: ks-opaque-types: true` and a `type:` that no
  description defines) and custom `process` (`my_custom_fx(7, true, [0x20])`,
  `nested.deeply.custom_fx`) are generated. Both call a package that is written by
  hand: `Foo_Bar.Parse` for the opaque type `foo_bar`, `My_Custom_Fx.Decode` for the
  process `my_custom_fx`. A contract, "Foreign code" in `docs/codegen.md`, says
  what the specification of such a package has to provide, and the generated code
  is proven against it; the body of the package need not be in SPARK. The
  contract gives the arguments of the description as `S64` and `Boolean` (and
  bytes for a process), and passes nothing else. An opaque type is rejected under
  `--read-write`; a custom process is written as the bytes of the input, like the
  other processes. `examples/foreign` is a description with an opaque type and two
  custom processes and the packages written for it, proven, tested and fuzzed;
  `compiler/foreign/` has the packages of the custom processes of the tests of
  Kaitai Struct, which `scripts/run-kaitai-suite.sh` and `scripts/survey.sh` use.
  Six more formats of the test suite are generated (`opaque_external_type`,
  `opaque_external_type_02_parent`, `opaque_with_param`, `process_custom`,
  `process_custom_no_args`, `process_term_struct`; `type_ternary_opaque` is still
  rejected, for the reason of `type_ternary`). A switch whose case is the
  top-level type of another description, or an opaque type, names the variant
  `X_Is_Foo_T` and its component `Foo_T`; before, the component had the name of
  the package and the unit did not compile.
- Library: `Kaitai.Float_Arithmetic`, the arithmetic of expressions with floats, in
  `F64`. Every operation has a function that tells whether its result is finite
  (`Add_OK`, `Subtract_OK`, `Multiply_OK`) and one that computes it, as
  `Kaitai.Arithmetic` has for integers, and `Truncate_OK` and `Truncate` are the
  `to_i`. `From_F32` and `From_S64` convert f4 and integer operands. The functions
  that ask are stricter than the exact condition only where an operand is above
  2**500 (3.3E150) in magnitude, which the specification states exactly, because
  that is what GNATprove proves at level 1 with a margin. Division is not in it:
  its condition did not prove with a margin. The backend does not use the package
  yet.
- Benchmarks: `float_bench` measures what asking costs for each operation, on the host
  (`icount.sh`) and on the simulated STM32F4 (`target/run.sh`).
- Compiler: a type can get a value from outside that is not an integer, boolean or
  enumeration, where it uses only an integer, a boolean, an enumeration or a length of it.
  A parameter of a user type (`hdr.width`), of a string (`key.length`) or of an array with a
  constant index, a chain through user-typed values of `_parent` and `_root`
  (`_parent.hdr.width`), `.size` of a repetition or of a stream (`_parent._io.size`), and an
  expression of such values with a string in it (`_parent.s1 == "foo"`) become parameters of
  `Parse` that the parser of the caller computes, as `_parent.x` did. Only descriptions that
  were rejected before are affected; the code of every description that was generated before
  is the same. `examples/outside` shows this; `docs/codegen.md` has the rules.
- Library: every declaration of a visible part has a documentation comment of its
  own, directly before it, also the integer types, the record components and the
  enumeration literals. Comments that stood before a group of declarations
  documented none of them for a tool.
- Compiler: a generated specification has a comment before every declaration of its
  visible part: what `T`, `Valid`, `Belongs_To`, `Parse` and the accessors are and
  require, what `Parse` does when the data are not accepted, which fields it does not
  keep or not read, how to go through a repetition, what `Target`, `Storage`,
  `Outcome` and `Last` mean, and what `Write` guarantees. The package begins with
  the call of `Parse` to use. Every parameter of a procedure has an `@param` line
  and every enumeration literal an `@enum` line. `meta/title`, `doc` and `doc-ref`
  of the description are carried over, also `doc` of the values of an enumeration.
  Only comments change; the generated code is the same. `docs/codegen.md` has a
  section "Documentation", and the description of `examples/showcase` has `doc`
  texts that show where each ends up.
- `scripts/check.sh doc`, which the CI runs, fails if GNATdoc finds a declaration
  without documentation in a visible part of the library or of the parsers under
  `examples/`, or a parameter of a procedure of the parsers without one.
- `compiler/README.md` says in two tables what the backend generates and what it
  rejects.

- Compiler, fixed: a `valid` of a repeated field that uses the field itself (`valid: expr: _ < x.size` on `x`) was
  generated with the size of the whole field, where the other targets take the number of elements read so far, so a
  parser could accept what they refuse. Such a check is rejected now (`compiler/rejected/repeat_valid_self.ksy`).

## 0.2.0 (2026-11-25)

The compiler backend covers more of the language and is compared with the
Python target of the same compiler. The runtime library is that of 0.1.0.

### Results

- The compiler generates parsers for 227 of the 334 formats of the Kaitai
  Struct test suite (0.1.0: 213) and rejects the others with an error that
  names the construct (`compiler/SURVEY.md`). All 227 parsers are proven free
  of run-time errors. With `--read-write` it generates 216 (203), all proven.
- Of the 320 tests of that suite 221 pass (209) and none fails unexpectedly
  (`compiler/SUITE.md`). Parsing, writing and comparing gives the same bytes
  for 187 tests and a documented canonical form for 23; none fails.
- On 46431 inputs of 231 formats the Ada parsers and the Python parsers give
  the same result or both fail, except for 72 inputs with a documented
  difference (`compiler/DIFF.md`).

### Changes to generated code

Parsers generated by 0.1.0 change in three ways:

- `Parse` of a type that starts with bit fields and is only entered at a byte
  boundary has the precondition that no bits are left in the stream. A stream
  that was just opened fulfils it.
- A repetition with a count whose elements can be empty leaves its loop at the
  first element that read nothing.
- A description with an encoding name that Kaitai Struct does not know is
  rejected.

### Details

- Compiler: `switch-on` of bytes with cases that are byte arrays, and a switch that has
  only the `_` case, are generated (switch_bytearray, switch_else_only).
- Compiler: `_sizeof` and `x._sizeof` are translated (they are the size in bytes of
  the current type or of a value, a constant). They failed with "invalid ID".
- `scripts/survey.sh` and `scripts/run-kaitai-suite.sh` give the compiler the
  import path `formats/ks_path` (`imports_abs_abs` and `imports_abs_rel` generate
  with it) and, if `KSF_DIR` names a checkout of `kaitai_struct_formats`, that
  as well.
- Compiler: `valid` on a field whose type is chosen by `switch-on` is checked when
  all cases are integers and there is a `_` case (valid_switch); it was rejected.
- Compiler: a string is compared with a literal that has characters outside printable
  ASCII by encoding the literal into the bytes of the encoding of the string (ASCII,
  UTF-8, ISO-8859-1, UTF-16LE, UTF-16BE; other encodings: ASCII characters only).
  Comparison of UTF-16 strings with a literal or with each other is no longer rejected
  (str_literals_latin1). expr_str_encodings and valid_eq_str_encodings use SJIS and
  IBM437 and stay rejected.
- Compiler: `"text".to_i` of a literal is computed by the compiler (a text that is no
  number is a conversion error in every target and makes the expression undefined), and
  strings in ASCII, UTF-8 and ISO-8859-1 are ordered (`<`, `>`, `valid` with `min` and
  `max`) with `Byte_Arrays.Compare` (expr_to_i_trailing, valid_fail_range_str).
- Compiler: integers above 2**63-1 (up to 2**64-1) are compared with an unsigned
  field in `U64`, also in `valid`; an instance that is such a literal returns `U64`; an
  enumeration with such values has its functions on `U64` (valid_long, valid_short,
  yaml_ints, enum_long_range_u).
- Compiler: a type that starts with bit fields goes on in the byte that the bit fields
  before it left open, as in the other targets, where the stream may be inside a byte.
  Where it is certainly entered at a byte boundary, its `Parse` keeps the leading
  `Align_To_Byte` and has the precondition that no bits are left, which callers prove.
  Descriptions that were rejected for this, such as `default_bit_endian_mod`, are
  generated.
- `scripts/diff-python.sh` compares every generated Ada parser with the Python parser
  that the same compiler generates, on the test data and on changed copies of it
  (`compiler/DIFF.md`). What it found is corrected or documented:
  - Compiler: a repetition with a count leaves its loop at the first element that
    read nothing, in `Parse` and in `Write`. A count of billions in a file of a few
    bytes kept `Parse` busy for minutes when the elements could be empty.
  - Compiler: an encoding name that Kaitai Struct does not know is rejected. It was
    taken for an encoding of one byte per character, which accepts everything
    (str_encodings_escaping_enc is rejected now).
  - `docs/codegen.md` says that `%` with a divisor that is not positive is not defined,
    as in the Java and C++ runtimes, and that `rol` and `ror` take the amount modulo 8.

### Known limits

- Constructs that are rejected: among others parameters that are not
  integers, booleans or enumerations, parse instances used in expressions,
  casts, `to_s`, string concatenation and floating-point arithmetic.
- Bit fields that start inside a byte are read correctly, but with more
  instructions than bit fields of a type that starts at a byte boundary.
- The comparison with the Python parsers covers parsing only, not `Write`.
- There are no operations that change a parsed value or build one from
  nothing.
- The proof does not cover the size of the stack. A light run-time library
  does not notice a stack overflow; the depth of types that contain
  themselves is limited to 8 by default for that reason.
- Only the zero-copy variant of generated code exists. Repetitions are parsed
  again when they are asked for.

## 0.1.0 (2026-11-25)

First release.

### Runtime library

- `Kaitai.Streams`: a cursor over a buffer of the caller that reads integers
  in both byte orders, bit fields, floats as their bits, byte arrays with a
  size, a terminator of one or several bytes or padding, `contents`,
  substreams and the elements of repetitions. A failure is the status of the
  stream, not an exception.
- `Kaitai.Byte_Arrays`, `Kaitai.Strings`, `Kaitai.Arithmetic`,
  `Kaitai.Processing`, `Kaitai.Zlib`, `Kaitai.Arenas`: what expressions,
  strings and `process` of a description need, without heap and without
  copying input.
- `Kaitai.Writers`, `Kaitai.Encoding`: the counterpart of the stream for
  writing.
- `Kaitai.Files` in `kaitai_struct_files.gpr`: reads a file into a buffer.
- All of it is in SPARK and proven at level 1 without assumptions (2210
  checks), except the body of `Kaitai.Files`. It runs on a light run-time
  library; the tests also run on a simulated STM32F4.

### Compiler backend

- `compiler/` is an overlay over the Kaitai Struct compiler at commit
  `963fd6b3` that adds the target `ada`.
- It generates parsers for 213 of the 334 formats of the Kaitai Struct test
  suite and rejects the others with an error that names the construct
  (`compiler/SURVEY.md`). All 213 parsers are proven free of run-time errors.
- Of the 320 tests of that suite 209 pass and none fails unexpectedly
  (`compiler/SUITE.md`).
- With `--read-write` it also generates `Write`, which writes a parsed value
  again, for 203 formats. Parsing what `Write` produced gives the same value.

### Known limits

- Constructs that are rejected: among others parameters that are not
  integers, booleans or enumerations, parse instances used in expressions,
  casts, `to_s`, string concatenation and floating-point arithmetic.
- A type whose first field is a bit field is accepted as a field only where
  the stream is certainly at a byte boundary.
- There are no operations that change a parsed value or build one from
  nothing.
- The proof does not cover the size of the stack. A light run-time library
  does not notice a stack overflow; the depth of types that contain
  themselves is limited to 8 by default for that reason.
- Only the zero-copy variant of generated code exists. Repetitions are parsed
  again when they are asked for.
