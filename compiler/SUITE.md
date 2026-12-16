# The Kaitai Struct test suite against the Ada backend

Result of `scripts/run-kaitai-suite.sh` (see `compiler/README.md`, "Running
the Kaitai Struct test suite") on the 320 tests of `kaitai_struct_tests` at
commit `4108136c807f8df88df843de6571f1a7bf29c74e`, with the backend and the
runtime library of commit 0279352 (the acceptance of milestone M11). The run was made
on 2026-12-11 (`scripts/run-kaitai-suite.sh`, 265 s,
and again with `--round-trip`, 303 s, see "Round trip" below). The test programs were built with
`-gnat2012 -gnata -gnatwa` and with the contracts of the library executed;
no program raised an exception, so no precondition or postcondition of a
generated parser was violated by any of these tests. The build log of this
run has no warnings (the round trip run below is different).

First run (before the backend learned `process`, `_parent`/`_root`, recursion,
imports and the fixes below): 167 passed, 8 failed, 145 not generated, 175
parsers. This run: 288 parsers (the formats of the tests that are generated), 286 test programs.

| Result | Tests |
|---|---|
| passed | 285 |
| failed | 0 |
| error | 0 |
| known difference | 1 |
| build failed | 0 |
| not generated | 32 |
| not translated | 2 |
| total | 320 |

The table is the same as at the start of M11 (tag 0.6.0): the write path of M11 does not change what the plain run
generates, and the plain run has no warning in its build log. At the start of M10 (commit 070d398) the table was 266 passed, 51 not generated and otherwise as here: the 19 tests
that pass now and were not generated are `bcd_user_type_be`, `bcd_user_type_le`, `combine_bytes`, `combine_str`,
`enum_to_i`, `enum_to_i_invalid`, `expr_0`, `expr_3`, `expr_bytes_cmp`, `expr_bytes_non_literal`, `expr_bytes_ops`,
`expr_fstring_0`, `expr_ops_parens`, `expr_str_ops`, `process_coerce_bytes`, `process_coerce_usertype1`,
`process_coerce_usertype2`, `str_literals2` and `type_ternary_opaque`; `str_literals` is generated as well and has no
test that this suite runs.


The seven tests that failed in the first run for four reasons (`sizeof` of a
type, rounding of integer division, padding equal to the terminator,
`_io.eof` with unread bits) all pass now: `expr_sizeof_type_0`,
`expr_sizeof_type_1`, `expr_int_div`, `bytes_pad_term_equal`,
`str_pad_term_equal`, `str_eos_pad_term_equal`, `expr_io_eof_bits`.

`known difference` is the list `KNOWN_DIFFERENCES` of the script: a test that
fails for a documented reason. It is reported but does not make the script
fail. The exit status of this run is 0.

## What is not green

| Test | Class | Verdict |
|---|---|---|
| `nav_root_recursive` | not generated | rejected since this suite showed that it was translated wrongly |
| `str_encodings_escaping_enc` | not generated | rejected since the comparison with the Python parsers showed that its test passed without testing |
| `debug_array_user_eof_exception` | known difference | documented difference (assumption of the test) |
| `nested_types_import` | not translated | AdaSG limit, by design |
| `params_pass_struct` | not translated | AdaSG limit: a value of the type `struct` |

### `_root` in a recursive top-level type (`nav_root_recursive`)

```yaml
seq:
  - {id: value, type: u1}
  - {id: next, type: nav_root_recursive, if: value == 0xff}
instances:
  root_value:
    value: _root.value
```

`next.root_value` is expected to be `0xff`, the value of the root
(kaitai_struct issue 1089, which the test is about). In the top-level type
the backend takes `_root.x` as the field `x` of the value itself. That is
wrong for a value that the top-level type parsed as a field of its own type:
the nested value would need the field of the outermost value, which it does
not know. An earlier state of the backend generated this format, and this
suite showed the wrong value (the `value` of the nested record instead of that
of the root). The backend now rejects `_root` in a description whose
top-level type contains itself.

### A test that passed without testing (`valid_switch`)

`valid_switch` has `valid` on a field whose type is chosen by `switch-on`. An
earlier backend generated the parser without the check, and the test passed,
because its data satisfies the check. A review of what the backend reads of a
description found this, not the suite, and the backend rejected the construct
for a while. It now generates the check (after the cases, on the value that was
read), when all cases are integers and there is a `_` case, and the test passes
with the check in place; `examples/valid_switch` tests that another value is
rejected. A passed test says that the asserts hold for its data, not that every
key of the description has its effect.

The same review found that a type whose first field is a bit field started at
a byte boundary here, while the other targets go on in the open byte. The
backend rejected such a type where the stream may be inside a byte, and
`default_bit_endian_mod`, which uses one as the first field of another type,
was `not generated` for a while (its test had passed, since nothing is read
before the bit field). A type that starts with bit fields goes on in the open
byte now, so `default_bit_endian_mod` is generated again and passes.

### An encoding name that nothing knows (`str_encodings_escaping_enc`)

The format is about escaping the names of encodings in generated code; its
encodings are `ASCII\\x`, `UTF-8\'x`, `SJIS\"x` and `IBM437\nx`. The Ada
parser took a name that it did not know for an encoding of one byte per
character, which accepts every byte, so the test passed. The Python parser
fails there at run time (`LookupError: unknown encoding`), and so does any
other target; the comparison with the Python parsers (`DIFF.md`) found the
difference. The backend now rejects an encoding name that Kaitai Struct does
not know, so the format is `not generated` and its test is no longer run.

### Partial results after a failed parse (`debug_array_user_eof_exception`)

The test is for `ks-debug` visualisers: the input is too short for
`array_of_cats[2].chirp`, and everything parsed before the error is expected to
be readable. The Ada parsers have no partial results: after a failed `Parse`,
`Valid (R)` is false and no accessor may be called (`docs/codegen.md`, "Shape
of a type"). All eight asserts are `FAIL ... (not defined)`; the parse itself
reports `END_OF_STREAM`, the expected error. A documented difference, listed in
`KNOWN_DIFFERENCES`.

### `nested_types_import` (not translated)

The test asserts that `_parent` and `_root` of types of an imported
description are `null`. Parsed values of the Ada backend have no `_parent` or
`_root` members at all, so there is nothing to compare with `null`; `AdaSG`
reports the reason and generates no program, so the five ordinary asserts of
the test are not run either (a limit of `AdaSG`, which does not translate
tests partially).

### `params_pass_struct` (not translated)

The type `struct_type` has a parameter `foo` of the type `struct`, and the test
asserts `one.foo.as<params_pass_struct::block>.foo`. `AdaSG` has no value of
the type `struct` to compare with (`value of type CalcKaitaiStructType(false)`), reports
the reason and generates no program, so the other three asserts of the test (`first.foo`,
`one.bar.qux`, `one.bar.foo.as<...>.foo`) are not run either. The backend generates the
format.

### passed

bcd_user_type_be, bcd_user_type_le, bits_byte_aligned, bits_byte_aligned_eof_be, bits_byte_aligned_eof_le, bits_enum, bits_seq_endian_combo, bits_shift_by_b32_le, bits_shift_by_b64_le, bits_signed_res_b32_be, bits_signed_res_b32_le, bits_signed_shift_b32_le, bits_signed_shift_b64_le, bits_simple, bits_simple_le, bits_unaligned_b32_be, bits_unaligned_b32_le, bits_unaligned_b64_be, bits_unaligned_b64_le, buffered_struct, bytes_eos_pad_term, bytes_pad_term, bytes_pad_term_empty, bytes_pad_term_equal, bytes_pad_term_roundtrip, bytes_pad_term_zero_size, cast_nested, cast_to_top, combine_bool, combine_bytes, combine_enum, combine_str, debug_0, debug_array_user, debug_enum_name, debug_switch_user, default_big_endian, default_bit_endian_mod, default_endian_expr_exception, default_endian_expr_inherited, default_endian_expr_is_be, default_endian_expr_is_le, default_endian_mod, docstrings, docstrings_docref, docstrings_docref_multi, enum_0, enum_1, enum_deep, enum_deep_literals, enum_fancy, enum_if, enum_import_literals, enum_import_seq, enum_int_range_s, enum_int_range_u, enum_invalid, enum_long_range_s, enum_long_range_u, enum_negative, enum_of_value_inst, enum_to_i, enum_to_i_class_border_1, enum_to_i_invalid, eof_exception_bits_be, eof_exception_bits_be2, eof_exception_bits_le, eof_exception_bits_le2, eof_exception_bytes, eof_exception_sized, eof_exception_switch_user, eof_exception_u4, eos_exception_bytes, eos_exception_sized, eos_exception_u4, expr_0, expr_1, expr_3, expr_array, expr_bits, expr_bytes_cmp, expr_bytes_non_literal, expr_bytes_ops, expr_enum, expr_fstring_0, expr_if_int_eq, expr_if_int_ops, expr_int_div, expr_io_eof, expr_io_eof_bits, expr_io_pos, expr_io_pos_bits, expr_mod, expr_ops_parens, expr_sizeof_type_0, expr_sizeof_type_1, expr_sizeof_value_0, expr_sizeof_value_sized, expr_str_ops, expr_to_i_trailing, fixed_contents, fixed_struct, float_to_i, floating_points, hello_world, if_instances, if_struct, if_values, imports0, imports_abs_abs, imports_abs_rel, imports_cast_to_imported, imports_cast_to_imported2, imports_circular_a, imports_params_def_enum_imported, imports_params_def_usertype_imported, imports_rel_1, index_sizes, instance_in_repeat_expr, instance_in_repeat_until, instance_io_user, instance_std, instance_std_array, instance_user_array, integers, integers_double_overflow, integers_min_max, js_signed_right_shift, meta_tags, meta_xref, multiple_use, name_clash_import_vs_inst, nav_parent, nav_parent_false2, nav_parent_override, nav_parent_switch, nav_parent_switch_cast, nav_parent_vs_value_inst, nav_root, nested_same_name, nested_same_name2, nested_type_param, nested_types, nested_types2, nested_types3, non_standard, opaque_external_type, optional_id, params_call, params_call_extra_parens, params_enum, params_pass_array_io, params_pass_bool, params_pass_io, params_pass_usertype, position_abs, position_in_seq, position_to_end, process_bytes_pad_term, process_coerce_bytes, process_coerce_usertype1, process_coerce_usertype2, process_custom, process_custom_no_args, process_repeat_bytes, process_repeat_usertype, process_rotate, process_struct_pad_term, process_term_struct, process_to_user, process_xor4_const, process_xor4_value, process_xor_const, process_xor_value, repeat_eos_bits_b1, repeat_eos_bits_b4, repeat_eos_bytes, repeat_eos_bytes_pad, repeat_eos_bytes_pad_term, repeat_eos_struct, repeat_eos_term_bytes, repeat_eos_term_struct, repeat_eos_u4, repeat_n_bytes, repeat_n_bytes_pad, repeat_n_bytes_pad_term, repeat_n_struct, repeat_n_strz, repeat_n_strz_double, repeat_n_term_bytes, repeat_n_term_struct, repeat_until_bytes, repeat_until_bytes_pad, repeat_until_bytes_pad_term, repeat_until_calc_array_type, repeat_until_complex, repeat_until_s4, repeat_until_sized, repeat_until_term_bytes, repeat_until_term_struct, str_encodings, str_encodings_default, str_encodings_utf16, str_eos, str_eos_pad_term, str_eos_pad_term_empty, str_eos_pad_term_equal, str_literals2, str_literals_latin1, str_pad_term, str_pad_term_empty, str_pad_term_equal, str_pad_term_roundtrip, str_pad_term_utf16, str_pad_term_zero_size, struct_pad_term, struct_pad_term_equal, switch_bytearray, switch_else_only, switch_integers, switch_manual_enum, switch_manual_enum_invalid, switch_manual_enum_invalid_else, switch_manual_int, switch_manual_int_else, switch_manual_int_size, switch_manual_int_size_else, switch_manual_int_size_eos, switch_manual_str, switch_manual_str_else, switch_multi_bool_ops, switch_repeat_expr, switch_repeat_expr_invalid, term_bytes, term_bytes2, term_bytes3, term_bytes4, term_struct, term_struct2, term_struct3, term_struct4, term_strz, term_strz2, term_strz3, term_strz4, term_strz_utf16_v1, term_strz_utf16_v2, term_strz_utf16_v3, term_strz_utf16_v4, term_u1_val, ts_packet_header, type_int_unary_op, type_ternary_opaque, user_type, valid_eq_str_encodings, valid_fail_anyof_int, valid_fail_contents, valid_fail_contents_inst, valid_fail_eq_bytes, valid_fail_eq_int, valid_fail_eq_str, valid_fail_expr, valid_fail_in_enum, valid_fail_inst, valid_fail_max_int, valid_fail_min_int, valid_fail_range_bytes, valid_fail_range_float, valid_fail_range_int, valid_fail_range_str, valid_fail_repeat_anyof_int, valid_fail_repeat_contents, valid_fail_repeat_eq_int, valid_fail_repeat_expr, valid_fail_repeat_inst, valid_fail_repeat_max_int, valid_fail_repeat_min_int, valid_long, valid_not_parsed_if, valid_optional_id, valid_short, valid_switch, yaml_ints, zlib_surrounded, zlib_with_header_78

### not generated: why the backend rejects the format

| Count | Reason | Tests |
|---|---|---|
| 5 | value instance that is an array, other than a repeated field under another name | expr_calc_array_ops, params_pass_array_int, params_pass_array_str, params_pass_array_struct, type_ternary_2nd_falsy |
| 3 | `_io` of a value from outside other than `.size` | process_repeat_usertype_dynarg_custom, process_repeat_usertype_dynarg_rotate, process_repeat_usertype_dynarg_xor |
| 3 | a value of `_parent` or `_root` that is not an integer, a boolean or an enumeration | index_to_param_eos, index_to_param_expr, index_to_param_until |
| 2 | parse instance whose type depends on a value | nav_parent2, nav_parent3 |
| 2 | subscript of a repeated member that is not a numbered element the description uses | imports_params_def_array_usertype_imported, params_pass_array_usertype |
| 1 | `.value` of a choice between a field and a field with `process`: the value of the second exists only when it is asked for | type_ternary |
| 1 | `_io.pos` in an expression of a parse instance | instance_in_sized |
| 1 | `_io` of a conditional expression between values of two types | expr_io_ternary |
| 1 | `_parent` in the top-level type of a description, which has no parent | nav_parent_recursive |
| 1 | `_parent` member that is parsed after the field that needs it | debug_array_user_current_excluded |
| 1 | `_parent` or `_root` followed by a member that the type does not have or that cannot be passed | instance_io_user_earlier |
| 1 | `_root` in a description whose top-level type contains itself | nav_root_recursive |
| 1 | `process` in a field whose type depends on a value | process_coerce_switch |
| 1 | a field whose type depends on a value and can be the type itself | recursive_one |
| 1 | comparison of a string in Shift_JIS with a string in UTF-8 | expr_str_encodings |
| 1 | encoding name that Kaitai Struct does not know (`ASCII\\x`) | str_encodings_escaping_enc |
| 1 | field whose type depends on a value, used in an expression | switch_integers2 |
| 1 | method `to_s` (of bytes, with an encoding that the test builds) | str_encodings_escaping_to_s |
| 1 | parse instance of a nested value | expr_2 |
| 1 | parse instance that cannot be kept in an expression (its type depends on a value) | io_local_var |
| 1 | subscript of a repeated member with an index that is not a constant | imports_abs |
| 1 | the key `parent: false` on a field of a type that uses `_parent` | nav_parent_false |


## Notes on the generator

- `AdaSG` takes names and rules from `AdaClassCompiler` (`memberName`,
  `memberBase`, `presenceName`, `isStored`, `base`, `hasBelongs`,
  `fullPackageOf`, `switchVariants`, `switchIntType`, `valueInstanceUsesBuffer`,
  `valueInstanceHasGuard`, `encodingName`) and `AdaTranslator` (`aggregate`,
  `hasProcess`, literals of expected values); it keeps no copy of them any more.
- Processed fields: the accessor is a procedure; the program allocates the target
  array on the heap (the size of the input, plus 1; for `zlib` 256 times the input
  plus 4 KiB), compares `Target (First .. Last)` or reads `Result`, and frees
  the array. Values inside a processed type refer to that array (`Work.all`),
  not to the input.
- Imports: the program has a `with` for each package that it uses; types of an
  imported description are `Foo.T` and `Foo.X_Type`.
- Types that contain themselves: a top-level type that does is parsed with
  `<Pkg>.Max_Depth`; a field of that type is read with its procedure and
  checked with `Valid`.
- An assert with `exception` for the access to a value is translated only for
  `ConversionError` (`"9173abc".to_i`): the instance is not defined, which is
  what the parsers report for a value that cannot be computed. Any other
  exception on an access is reported as `not translated`. A switch that has one
  type of case, and an enumeration value above 2**63-1, are read by `AdaSG` as
  the compiler generates them (`switch_else_only`, `enum_long_range_u`).
- Not covered because no test needs it: parameters of
  the top-level type (a `.kst` has no way to give them; `ADA_SG_TOP_ARGS` is an
  escape for experiments).
- `--round-trip` (see `compiler/README.md`) is described in "Round trip"
  below.

## Round trip

`scripts/run-kaitai-suite.sh --round-trip` generates the parsers with
`--read-write`, and each test program writes the parsed value again with
`Write` into an array of 2 x input + 16 bytes. C is the number of bytes `Parse`
consumed (a begun byte counts as whole), N the number that `Write` produced:

- `round trip: same`: N = C and the bytes are the first C bytes of the input.
  The test is `passed`.
- otherwise the output (N bytes) is parsed again, the value is written again,
  and the second output must equal the first byte for byte; the asserts of
  the test must also hold for the value parsed from the output. Then it is
  `canonical`: `Write` does not give the input back, but something that means
  the same. It is not a failure and has a class of its own.
- otherwise `round trip: differs at <offset> (wrote N of C)`, or `not written
  (<status>)`: `failed`.

Totals of the run:

| Result | Tests |
|---|---|
| passed | 240 |
| canonical | 45 |
| failed | 0 |
| error | 0 |
| build failed | 0 |
| known difference | 1 |
| not generated | 32 |
| not translated | 2 |
| total | 320 |

35 of the 286 test programs of this run print no `round trip` line: the input
of the test makes `Parse` fail, so there is no value to write. 34 of them are
among the 240 that passed, because the failure is what the test expects; the
other 206 printed `round trip: same` (and 45 printed `round trip: canonical`). The table and these numbers are those of the
run of 2026-12-11 (acceptance of M11, `scripts/run-kaitai-suite.sh --round-trip`, tree 0279352). The steps below have the runs of their days.
Since 2026-12-16 a description with a parse instance that `Write` does not write is rejected with `--read-write`
(`SURVEY.md`, "After 0.7.0: no `Write` that leaves an instance out"): `cast_to_top` and `instance_io_user` are not
generated in this run any more, and it gives passed 238, canonical 45, failed 0, known difference 1, not generated 34,
not translated 2.
The build log of this run is not free of warnings, unlike
that of the plain run: all 286 test programs have `-gnatwu` or `-gnatwk`
warnings about helper declarations that the program does not use (`S`,
`Undefined_Again`, `Values_Hold`, `Num`, `Values_Differ`); no generated
parser has a warning.

`--read-write` rejects as many tests as the plain run now (32; 6 before the step that writes parse instances, 11 before the
step that writes a terminator of more than one byte, 2 more than plain before the step that writes the instances a
`seq` needs, which generates `instance_in_repeat_expr` and `instance_in_repeat_until`).

### Milestone M11: before and after

"Before" is the tag `0.6.0` (the totals of this section at the tag), "after" the run of 2026-12-11 on the tree of 0279352:

| | before (0.6.0) | after |
|---|---|---|
| tests generated with `--read-write` | 269 of 320 | **288 of 320** |
| passed | 242 | **240** |
| canonical | 24 | **45** |
| failed, error, build failed | 0 | **0** |
| known difference | 1 | **1** |
| not generated | 51 | **32** |
| not translated | 2 | **2** |
| test programs that ran | 267 | **286** |
| programs that print `round trip: same` | 211 | **206** |
| programs that print no `round trip` line (the parse is expected to fail) | 32 | **35** |

The 19 tests that were rejected only with the option at the tag are generated now, and `--read-write` rejects as many tests
as the plain run (32). Of them 12 pass and 7 are canonical (by the totals of the table, then, 14 tests that passed at the
tag are canonical now: 242 + 12 - 14 = 240 and 24 + 7 + 14 = 45; seven of the 14 are the tests whose parse instances
`Write` writes, listed in the step of 2026-12-10 below; the tag has no list of its canonical tests, so the other seven were
not identified by name). The plain run is the same as at the tag (285 passed, 1 known difference, 32 not generated, 2 not
translated). The setters, `Check` and the builders do not change a result of this suite (its programs call `Parse` then
`Write`); they are compared with the Python target by `scripts/diff-python.sh --set` and `--build` (`DIFF.md`).

### The step that writes parse instances (2026-12-10)

`Write` writes the parse instances now, from the bytes of the input that they occupy, so the output of a type with
instances is as long as the furthest instance reaches. Compared with ed67c51 (the same script, the same 320 tests, once
with each compiler, one at a time):

| | ed67c51 | now |
|---|---|---|
| passed | 244 | 240 |
| canonical | 35 | 43 |
| failed, error, build failed | 0 | 0 |
| not generated | 38 | 34 |
| test programs that ran | 280 | 284 |
| `round trip: same` | 213 | 206 |

The tests that changed, and nothing else: `valid_fail_contents_inst`, `valid_fail_inst` and `valid_fail_repeat_inst` are
generated and pass (they expect that the parse fails); `position_in_seq` is generated and canonical; seven tests that
passed are canonical now (`fixed_struct`, `instance_std`, `instance_std_array`, `instance_user_array`,
`name_clash_import_vs_inst`, `position_abs`, `position_to_end`), because `Write` produced no bytes for the instances and
now does, so that N is larger than C (`instance_std` printed `wrote 7 of 0`): the value that is parsed from the output
is the value of the input, and a second `Write` gives the same bytes, which is what `canonical` asks. No test fails.

### The step that writes the instances a `seq` needs (2026-12-10)

Same script and tests, one compiler at a time: passed 240 (240), canonical 45 (43), failed 0 (0), known difference 1 (1),
not generated 32 (34), not translated 2 (2). The two tests that are generated now, `instance_in_repeat_expr` and
`instance_in_repeat_until`, are canonical: `Write` writes the kept instance from its value at the position that `Parse`
read it from, so N is larger than C (`wrote 20 of 16`, `wrote 16 of 10`), and a second `Write` gives the same bytes.

### The step that writes setters and `Check` (2026-12-10)

Same script and tests, with the compiler of a85202e and with the one that generates the setters and `Check`: passed 240
(240), canonical 45 (45), failed 0 (0), error 0 (0), known difference 1 (1), build failed 0 (0), not generated 32 (32),
not translated 2 (2). The test programs do not call a setter, so the step changes nothing in the round trip; what the
run shows is that the generated packages with the setters and `Check` compile and
that `Write` with the added precondition `Check (This)` is still called correctly by the programs, which call `Parse` and
then `Write`, where `Parse` promises `Check`. The setters themselves are compared with the Python target by
`scripts/diff-python.sh --set` (see `compiler/README.md`), not by the suite, which has no test that changes a value.

### The step that sets nested values (2026-12-10)

Same script and tests, with the compiler of 11f413a and with the one of this step (nested setters, the `Check` of a nested
value in the `Check` of its parent, the narrowed shapes): passed 240 (240), canonical 45 (45), failed 0 (0), error 0 (0),
known difference 1 (1), build failed 0 (0), not generated 32 (32), not translated 2 (2). As in the step before, the test
programs call no setter; the run shows that the packages with the new `Check` and the consumed-bytes postcondition of a
type that another type cuts from a window compile and that `Parse` then `Write` still hold together. The setters of nested
values are compared with the Python target by `scripts/diff-python.sh --set` (`compiler/README.md`).

### The canonical tests, by cause

All causes are listed in "Writing" of `docs/codegen.md`. In every one of
these tests but the eight of the row for the terminator that stays and the ten of the row for parse instances `Write` produced as many bytes
as `Parse` consumed.

| Cause | Tests |
|---|---|
| bits that no field reads are written as zero | `bits_byte_aligned`, `bits_enum`, `bits_seq_endian_combo`, `combine_bool`, `expr_bits`, `params_pass_bool` |
| padding, and what follows a terminator in a field with a size, is written with the padding byte | `bytes_pad_term`, `bytes_pad_term_empty`, `bytes_pad_term_equal`, `bytes_eos_pad_term`, `str_pad_term`, `str_pad_term_empty`, `str_pad_term_equal`, `str_eos_pad_term`, `str_eos_pad_term_empty`, `str_eos_pad_term_equal`, `process_bytes_pad_term`, `process_struct_pad_term`, `str_pad_term_utf16`, `struct_pad_term`, `struct_pad_term_equal`, `repeat_eos_bytes_pad_term`, `repeat_n_bytes_pad_term`, `repeat_until_bytes_pad_term` |
| the unused rest of a substream is written as zeros | `buffered_struct`, `expr_sizeof_value_sized`, `nav_parent_switch_cast` |
| the terminator that the last field leaves in the stream (`consume: false`) is written, one byte more than `Parse` consumed; the output is the input | `repeat_n_term_bytes`, `repeat_n_term_struct`, `repeat_until_term_bytes`, `repeat_until_term_struct`, `term_bytes2`, `term_struct2`, `term_strz2`, `term_strz_utf16_v2` (two bytes more) |
| the bytes of the parse instances are written (the output is as long as the furthest instance reaches, so longer than what `Parse` consumed) | `fixed_struct`, `instance_in_repeat_expr`, `instance_in_repeat_until`, `instance_std`, `instance_std_array`, `instance_user_array`, `name_clash_import_vs_inst`, `position_abs`, `position_in_seq`, `position_to_end` |

### What the first round trip found

The first version of the generated `Write` was proved and passed the tests of
the examples, and this run still found four defects in it: 12 tests failed.
In each of them a parse of the output read a value other than the one that
was written, or the output did not fit. They are fixed, and the rule that they
broke is now the first rule of "Writing": parsing what `Write` produced gives
the same value.

1. A terminator was written although the value had none (`term_bytes4`,
   `term_struct4`, `term_strz4`). A type in a `size: 3` field whose only
   field has `terminator: 0x7c, eos-error: false` reads `foo` from
   `foo|bar|baz@` without a terminator; `Write` wrote `foo|` into the 3 byte
   substream. Now a terminator that may be missing is written only if the
   writer has room.
2. A processed field with `size` and `pad-right` or `terminator`
   (`process_bytes_pad_term`, `process_struct_pad_term`) was written as the
   cut bytes, not with its size, so every later field moved. Now it is padded
   like any bytes.
3. `terminator: 0x40, pad-right: 0x2b, size: 20` (`bytes_pad_term`,
   `bytes_pad_term_roundtrip`, `str_pad_term`, `str_pad_term_roundtrip`): the
   value `str+++3bar+++` was written with padding but without the terminator,
   so the output parsed to `str+++3bar`. Now the terminator is written before
   the padding.
4. `size-eos: true, pad-right: 0x40` in a type inside a `size: 20` field
   (`bytes_eos_pad_term`, `str_eos_pad_term`, `str_eos_pad_term_empty`): the
   value `str1` was followed by zero bytes instead of the padding byte, so the
   output parsed to `str1` and 16 NULs. Now the field pads to the end of its
   window.

The comparison replays the asserts of the test on the value parsed from the
output; defects that these asserts do not see would not show here.
### The step that builds a value (2026-12-11)

The builders add a package `Builder` to the types that can have one and change nothing in `Parse`, `Write` or `Check`:
the run of `scripts/run-kaitai-suite.sh --round-trip` gives the same totals as the step before it (240 passed, 45
canonical, 0 failed, 0 error, 1 known difference, 0 build failed, 32 not generated, 2 not translated, 320 in all), measured
again with the builders in their final form.
