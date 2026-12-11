# Survey of the Kaitai Struct test formats

Produced on 2026-12-08 by `scripts/survey.sh --prove` (and `--read-write`), with the compiler and the library of the commit before this document was updated, over the 334 `.ksy` files of `kaitai_struct_tests/formats` (import path `formats/` and `formats/ks_path/`, which is what the tests call `$KS_PATH`; for `imports_abs` a checkout of `kaitai_struct_formats` as `KSF_DIR`), over the 192 formats of the gallery `kaitai_struct_formats` (one run for each of its 22 directories and 7 sub-directories, with the directory as `--formats`) and over the 74 descriptions of `compiler/diff-formats`. The proof cache `GNATPROVE_CACHE` was used (see "Compilation and proof"). The surveys of the gallery and of `compiler/diff-formats` were run with a compiler that did not yet decide `==` and `!=` of two boolean literals; the code that it generates for these formats is the same (compared file by file with `generate` of both compilers), so they were not repeated.

| Result | Formats |
|---|---|
| generated | 302 |
| rejected by the Ada backend with a clear error | 32 |
| failed before the backend (an import was not found) | 0 |
| crashed (stack trace or internal error) | 0 |

Without `KSF_DIR` the file `common/vlq_base128_le.ksy` is not found and `imports_abs` fails before the backend (1 of the 334); the other numbers do not change.

## Milestone M10: before and after

"Before" is the compiler of commit 070d398 (the start of M10), "after" the tree measured here; both were run by the same scripts on the same formats (the numbers of 070d398 are those that this document had, and the formats of the gallery were generated again with that compiler).

| | before | after |
|---|---|---|
| suite, generated / rejected (334 formats) | 282 / 52 | **302 / 32** |
| suite with `--read-write` | 262 / 72 | **281 / 53** |
| gallery, generated / rejected (192 formats) | 68 / 124 | **73 / 119** |
| gallery with `--read-write` | 63 / 129 | **68 / 124** |
| `compiler/diff-formats`, generated (of 52 / of 74 descriptions) | 52 of 52 | **74 of 74** |
| `compiler/diff-formats` with `--read-write` | 44 of 52 | **64 of 74** |
| suite parsers that compile and prove without a message | 282 of 282 | **302 of 302** |
| suite tests that pass (`SUITE.md`) | 266 of 320 | **285 of 320** |

The table is the state at the end of M10. `--read-write` generates more since: the sections below have the numbers of 2026-12-10 (suite 302 / 32, gallery 71 / 121, `compiler/diff-formats` 99 of 101; measured, see "With `--read-write`").

No format that was generated at 070d398 is rejected now, and the generated code of every format that was generated at the end of the step before `substring` is the same as it is now (the last step added `expr_str_ops` and `expr_ops_parens` and nothing else).

The 20 formats of the suite that are generated now and were rejected at 070d398 (19 with `--read-write` when this was measured; `type_ternary_opaque` needed an opaque type that has no `Write`, which is written from its bytes since):

| Construct | Formats |
|---|---|
| `.to_s` of an integer, string concatenation, string interpolation, a string or bytes that the description makes from fields | `bcd_user_type_be`, `bcd_user_type_le`, `enum_to_i`, `enum_to_i_invalid`, `expr_0`, `expr_3`, `expr_fstring_0`, `expr_bytes_cmp`, `expr_bytes_non_literal`, `expr_bytes_ops`, `str_literals`, `str_literals2` |
| a conditional expression between bytes or strings that do not lie in the same place, `process` in a branch | `combine_bytes`, `combine_str`, `process_coerce_bytes`, `process_coerce_usertype1`, `process_coerce_usertype2`, `type_ternary_opaque` |
| `substring` (after `.reverse` and `.to_s` of an integer, which were generated earlier in M10) | `expr_str_ops`, `expr_ops_parens` |

The five formats of the gallery that are generated now are `archive/android_bootldr_asus`, `archive/lzh`, `archive/xar`, `common/dos_datetime` and `filesystem/vfat`.

## Rejected

| Count | Reason | Formats |
|---|---|---|
| 5 | value instance that is an array, other than a repeated field under another name | expr_calc_array_ops, params_pass_array_int, params_pass_array_str, params_pass_array_struct, type_ternary_2nd_falsy |
| 3 | `_io` of a value from outside other than `.size` | process_repeat_usertype_dynarg_custom, process_repeat_usertype_dynarg_rotate, process_repeat_usertype_dynarg_xor |
| 3 | a value of `_parent` or `_root` that is not an integer, a boolean or an enumeration | index_to_param_eos, index_to_param_expr, index_to_param_until |
| 2 | `_root` used as a value | nav_parent2, nav_parent3 |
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

### What stays rejected, grouped

- **`_parent` and `_root` as values (10 formats).** The parsed values have no `_parent` or `_root`: what a type needs from them is passed as a parameter, and only an integer, a boolean or an enumeration can be (`index_to_param_*` pass an array, `nav_parent2` and `nav_parent3` use `_root` as a value). `nav_root_recursive`, `nav_parent_recursive`, `nav_parent_false`, `debug_array_user_current_excluded` and `instance_io_user_earlier` need a value that the nested type cannot know or that is parsed after the field that needs it.
- **Arrays that are values or elements that are not numbered (8 formats).** A value instance that is an array (`expr_calc_array_ops`, `params_pass_array_*`, `type_ternary_2nd_falsy`), an element of a repeated member that the description does not use by number, a subscript with an index that is not a constant (`imports_abs`): the elements are parsed one by one and not kept, and finding one would parse those before it again at every use.
- **`_io` of a value from outside (4 formats).** `process_repeat_usertype_dynarg_*` need the `_io` of an element of the parent, and `instance_in_sized` the position of the stream in an instance that is evaluated before the stream is at that place.
- **Types that depend on a value (5 formats).** `process_coerce_switch`, `recursive_one`, `switch_integers2`, `io_local_var` and `expr_2` use a field or a parse instance whose type is chosen by a value, in a place where the Ada accessor would have to know the type.
- **Conditional expressions (2 formats).** `type_ternary` takes `.value` of a choice that has a processed branch; `expr_io_ternary` takes `_io` of a choice between two types.
- **Strings (3 formats).** `expr_str_encodings` compares strings in Shift_JIS and UTF-8 (the compiler does not convert), `str_encodings_escaping_enc` has an encoding name that Kaitai Struct does not know, `str_encodings_escaping_to_s` a method of bytes that the compiler does not have.

## Formats that failed before the backend, and what happened to them

These five formats used to fail before the backend. None of them failed in the front end of the compiler.

- `expr_sizeof_value_0`, `expr_sizeof_value_sized`: the backend asked the type provider for a member called `_sizeof`, which is no valid identifier; the error came from there. The other targets translate `_sizeof` before they look for a member. Both generate now.
- `imports_abs_abs`, `imports_abs_rel`: the description imports `/for_abs_imports/...`, which is a path below `$KS_PATH`. The tests keep these files in `formats/ks_path/`, a directory the survey did not give the compiler as an import path. Both generate with it.
- `imports_abs`: imports `/common/vlq_base128_le`, a file of the repository `kaitai-io/kaitai_struct_formats`, which is not part of the tests. It is found when `KSF_DIR` names a checkout of that repository. The format is then rejected by the backend like any other that uses `vlq_base128_le`: the first construct the backend does not support is a subscript of the repeated member `groups` with an index that is not a constant (its elements are parsed one by one and not kept, and finding one would parse those before it again at every use).

## Compilation and proof of the generated parsers

Every generated parser (and every imported description that came with it) was compiled with `-gnat2012 -gnata -gnatwa` and run through `gnatprove --level=1 --timeout=5`, by the same script (`scripts/survey.sh --prove`). A parser counts as compiled, or as proved, only if no message of the run names one of its files: no error, no warning, no unproved check. The proof run used the proof cache (`GNATPROVE_CACHE`): a check that an earlier run with the same switches had proved was not proved again. The weekly run of `.github/workflows/proof.yml` proves everything without the cache.

- Compiled without a message: **302 of 302**.
- Proved without a message (no unproved check, no warning): **302 of 302**.
- No parser has a message or an unproved check.

The formats that are examples (`examples/`) are proved by `scripts/check.sh prove` as well.

The 74 descriptions of our own that are compared with the Python target (`compiler/diff-formats`) were surveyed the same way (`scripts/survey.sh --prove --formats compiler/diff-formats`): all 74 generate, compile without a message and are proved without a message. With `--read-write`, 67 of the 74 generate (`x_cycle_cut`, `x_inst_beyond`, `x_inst_rep`, `x_kept`, `x_kept_valid`, `x_kept_valid_cursor` and `x_utf32` are rejected), and all 67 compile and are proved without a message. `x_rep_io_arg` was added after this survey and surveyed on its own: it is generated, compiled and proved without a message, plain and with `--read-write`. `x_write_switch` and `x_write_switch_ctx` were added after it too, with the same result, plain and with `--read-write`.

## The gallery

The formats of the repository `kaitai_struct_formats` (192 in its directories, at the commit that the checkout `KSF_DIR` has) are not part of the tests; they show what real descriptions need. The survey was run once for each of the 22 directories and 7 sub-directories that hold descriptions (`scripts/survey.sh --prove --formats DIR` with `KSF_DIR` for the imports between directories), plain and with `--read-write`:

| | plain | `--read-write` |
|---|---|---|
| generated | 73 | 71 |
| rejected by the Ada backend | 119 | 121 |
| failed before the backend, crashed | 0 | 0 |
| compiled without a message | 72 of 73 | 69 of 69 |
| proved without a message | 69 of 73 | 67 of 69 |

Four formats that are generated were not clean. These are findings of this survey; the generated code of all four was the same as it was before M10 (compared file by file), so none of them was caused by a change of this milestone:

- `common/utf8_string` did not compile in this survey: a repetition `repeat: eos` of a type with the argument `_io.pos` generated `Next` with `Kaitai.Streams.Pos (S)`, where `S` is not declared in that procedure. This is fixed since (the element is parsed by a procedure of its own); the format compiles and is proved without a message, and gives the same values as the Python target on 301 inputs. The table above is that of the survey, before the fix.
- `image/gif` has two checks that the provers do not prove in five seconds (`gif.adb:287`, a division by a value that is not known to be positive, and `gif.adb:403`, `Same_Window`), with `--read-write` three.
- `image/webp` and `image/wmf` have a flow warning "unused assignment" in the generated code (`webp.adb:251`, `wmf.adb:205`); with `--read-write` `wmf` has it and `webp` is proved.

What the gallery formats that stay rejected need is the same as for the suite, with the weights of a real corpus (119 formats): `_root` and `_parent` as values and values from outside that are not integers, booleans or enumerations (46), a field whose type depends on a value inside a cycle of types, or a cycle that no field can break (31), parse instances of nested values, used in expressions, whose type depends on a value or without `pos` (17), fields and repetitions whose type depends on a value (7), a subscript of a repeated member with an index that is not a constant (5), `_io` and windows of fields of the parent (4), mixed types in a `switch-on` (4), division of floats (3), and two single cases (a cast of an integer that can lie outside the type, a conditional expression between UTF-16 strings of two byte orders). `image/nitf` and `image/png` use `substring`, which is generated now; the first construct that the compiler rejects in them is another one (`nitf`: a value of `_parent` that is an array, `_parent.header.ldnfo`; `png`: `_root` as a value and a parse instance whose type depends on a value), so it is not known what else they would need after that.

## With `--read-write`

`scripts/survey.sh --read-write --prove` gives the compiler the
option that makes it generate `Write` for every type.

| Result | Formats |
|---|---|
| generated | 300 |
| rejected by the Ada backend with a clear error | 34 |
| failed before the backend | 0 |
| crashed | 0 |

The table and the text of this section are derived from the survey of 2026-12-08 for the step that writes opaque types
(`opaque_external_type`, `opaque_external_type_02_parent`, `opaque_with_param` and `type_ternary_opaque`, which were
rejected before, are generated with the option): the generated files of the other 285 formats are byte for byte the
same (`generate` with both compilers, compared with comments and white space left out), and
`scripts/survey.sh --prove --read-write` over the four, the packages of the opaque types they name
(`hello_world`, `params_def`, `opaque_external_type_02_child`) and `x_opaque_field` and `x_opaque_term` of
`compiler/diff-formats` compiles and proves 9 of 9 without a message. All 289 parsers, with their `Write`, compile
without a message and are proved without a message (285 of 285 in the survey, 4 of 4 in the second one). Of the 302
formats that generate without the option, 6 were rejected with it (none is now; see the steps of 2026-12-10 below) (see below for the 5 of the last row of the table that are generated now):

| Count | Reason | Formats |
|---|---|---|
| 2 | `Write` of a type whose `seq` needs a parse instance whose position or size depends on `_io.pos` or `_io.eof` (the instance cannot be written before the `seq`; generated since the last step of 2026-12-10 below) | instance_in_repeat_expr, instance_in_repeat_until |
| 5 | a terminator of more than one byte (generated since the step below) | str_pad_term_utf16, term_strz_utf16_v1, term_strz_utf16_v2, term_strz_utf16_v3, term_strz_utf16_v4 |

The step that writes a value cut with a size and a terminator or padding changed the generated files of 9 suite formats
and 2 of `compiler/diff-formats` with the option (`term_struct` to `term_struct4`, `repeat_eos_term_struct`,
`repeat_n_term_struct`, `repeat_until_term_struct`, `struct_pad_term` and `struct_pad_term_equal`, which are new,
`x_cycle_write_cut` and `x_opaque_term`) and none without it, except `x_opaque_term`, whose description was rewritten. `scripts/survey.sh --prove --read-write` over these, the eight new descriptions `x_cut_*` and `x_cycle_cut`
generates 23 of 24 (`x_cycle_cut` is rejected) and compiles and proves 23 of 23 without a message.

The step that writes a terminator of more than one byte generates the five formats of the last row of the table. The
numbers above (296 and 38) are derived from it: the generated files of the other 1024 formats of the suite, the gallery
and `compiler/diff-formats` that were generated before are the same as before (`generate` with both compilers, compared
file by file, with the option and without it, 0 changed), and the six formats of the first row stay rejected.
`scripts/survey.sh --prove --read-write` over the five, `x_utf32` and the four new descriptions
`x_term_multi`, `x_term_multi_size`, `x_term_multi_eos` and `x_term_multi_cycle` of `compiler/diff-formats` compiles and
proves 11 of 11 without a message; `compiler/diff-formats` has 92 descriptions now, and 86 of them are generated with
the option (81 of 88 before).

One format that is rejected without the option is rejected with another
message: `instance_in_sized` (a `seq` that needs a parse instance, as in the table above).
The others keep the reason of the table "Rejected" above. `Write` is generated for types that contain themselves or
each other, so `cast_to_top`, `imports_circular_a` and `imports_circular_b` generate with the option.

### The step that writes parse instances (2026-12-10)

`Write` writes the parse instances of a type after all of the `seq` of the stream, from the bytes of the input that
the instance occupies (an instance that the `seq` needs, a kept one, from its value, before them). Measured on the tree
of this step with `scripts/survey.sh --read-write` over the 334 formats of the suite, the 192 of the gallery and the 99
of `compiler/diff-formats`, and compared with ed67c51 (the commit before the step; `generate` with both compilers,
comments and white space left out):

| | ed67c51 | now |
|---|---|---|
| suite, generated with `--read-write` (334 formats) | 296 | **300** |
| gallery, generated with `--read-write` (192 formats) | 69 | **71** |
| `compiler/diff-formats`, generated with `--read-write` (99 descriptions) | 90 | **95** |

The 11 formats that are generated now and were rejected are `position_in_seq`, `valid_fail_contents_inst`,
`valid_fail_inst` and `valid_fail_repeat_inst` of the suite, `common/utf8_string` and `firmware/uimage` of the gallery,
and `x_inst_beyond`, `x_inst_bits`, `x_inst_names`, `x_inst_rep` and `x_inst_span` of `compiler/diff-formats`. No format
that was generated is rejected now. The output of the 39 formats whose `Write` changed (80 files) differs in the code
of `Write` only. Without the option the generated files of all 626 formats (334 + 192 + 99, 1046 files) are the same
as at ed67c51, byte for byte (`diff -r`).

`scripts/survey.sh --prove --read-write` over the 99 descriptions of `compiler/diff-formats` generates 95 and compiles
and proves 95 of 95 without a message; without the option it compiles and proves 99 of 99. Over 20 suite formats
and 16 gallery formats whose generated code with the option changed (copies in a scratch directory; `name_clash_import_vs_inst`
and `windows_lnk_file` need an import that the copy does not have, and were not generated; the first is compared with
the Python target by `diff-python.sh`) it compiles and proves 19 of 19 and 15 of 15 without a message. The
proofs were done with the cache and `--level=1 --timeout=5`.

What stays rejected, and why, is listed in the table above and in "Rejected" (`Write` of an instance that the `seq`
needs with `_io.pos` or `_io.eof`, of an instance with `io:`, and of types that contain each other).

### The instances that `--read-write` does not write, and the step that writes two more kinds (2026-12-10)

Inventory with the compiler of 9e48e42 and `--read-write` over the 334 formats of the suite, the 192 of the gallery and
the 99 of `compiler/diff-formats` (suite 300 generated / 34 rejected, gallery 71 / 121, `compiler/diff-formats` 95 / 4;
without the option 302 / 32, 73 / 119, 99 / 0). A description is listed where a parse instance of it is rejected by
`Write` (where the `seq` needs the instance) or generated and not written (the instance is not in the output, and the
comparison with the Python target leaves it out). Instances that the backend rejects without the option too (a type
that depends on a value, an instance of a nested value, a cycle that no field can break: `riff`, `wav`, `zip`, `ds_store`,
`systemd_journal` of the gallery, `expr_2`, `io_local_var`, `instance_in_sized`) are not in the table; no description of
the three sets reaches the rejections that `Write` alone has for an instance with `process`, whose type depends on a
value, or that is cut from bytes at a terminator or padding.

| Class | Descriptions | Instances | Which | After this step |
|---|---|---|---|---|
| (a) the `seq` needs an instance with `_io.pos` or `_io.eof` in its `pos` (rejected) | 5 | 5 | `instance_in_repeat_expr`, `instance_in_repeat_until`, `x_kept`, `x_kept_valid`, `x_kept_valid_cursor` | 4 written (`X_At`); `x_kept` stays rejected for its `io: _root._io` |
| (b) an `io` other than the stream of the type (not written) | 5 | 13 | `instance_io_user` (`entry.name`), `hccap` of the gallery (`eapol`), `x_inst_beyond` (2), `x_instances` (`head`), `x_io_window` (8) | not written |
| (c1) the type of the instance reaches the type that has it only through a parameter (not written) | 2 | 2 | `enum_to_i_class_border_1`, `enum_to_i_class_border_2` (`checker`) | written |
| (c2) the type of the instance contains itself, or is part of a cycle (not written) | 5 | 6 | `cast_to_top` (`header`), `lvm2` of the gallery (`metadata`), `x_cycle_inst` (`far`, `whole`), `x_cycle_inst_a` and `x_cycle_inst_b` (`far`) | not written |

Class (c2), `cast_to_top`: the instance has the type of the description at `pos: 1`, so every input of 2 bytes or more has
an instance that has an instance at the same position again, without end; the Python target raises `RecursionError` in
`_fetch_instances` for inputs of 2 and 3 bytes and `EndOfStreamError` for 1 byte (run on the generated Python class).
Written with a depth limit `Write` would fail for all of them, so there is nothing to compare; the other types of the
class are written in several parts (the package `Deferred`) and the writer of an instance would have to be built for them.
Class (b) needs, for an instance of a window of a field of an ancestor (`_root.strings._io` from `entry`, the case of
`instance_io_user` and of most of `x_io_window`), the output position of that window, which only the type that owns the
field knows, and a writer for it that `Write_Instances` of the nested type is not given; the instances with the window
of an own field (`hccap`, `win._io` of `x_inst_beyond`) lack only the offset of the window in the stream of the type. Neither
was built or measured.

After the step: suite generated with `--read-write` 302 of 334 (300 before), gallery 71 of 192 (71), `compiler/diff-formats`
99 of 101 (95 of 99 before; `x_kept_valid`, `x_kept_valid_cursor`, `x_inst_pos` and `x_inst_param_back` are generated, and
`x_kept` and `x_cycle_cut` are rejected). Compared with the compiler of 9e48e42, the generated files of the formats are the same
(comments and white space left out) except those of `enum_to_i_class_border_1` (4 files: the two that the compilation of
`enum_to_i_class_border_1` writes, and the same two that the compilation of `enum_to_i_class_border_2`, which imports it,
writes) and the four newly generated formats; without the option all 1046 files are byte for byte the same.

Checked on the final tree, all with `--level=1 --timeout=5` and the cache: `survey.sh --prove --read-write` over the four
suite tests that changed (`instance_in_repeat_expr`, `instance_in_repeat_until`, `enum_to_i_class_border_1` and `_2`)
compiles and proves 4 of 4 without messages; over `compiler/diff-formats` 99 of 99 (101 formats, 2 rejected) and the later
`x_inst_pos_nest` 1 of 1; `survey.sh --prove` without the option over `compiler/diff-formats` 102 of 102. The
`diff-python.sh --write --inputs 40` run over all 436 formats (385 dump programs, 15785 inputs) gives write ok 10831,
known 269 (before 10631 and 260), different 0 in all five checks; the new known entries are `instance-not-parsed` (9 more)
and the `parsed` count rises from 10891 to 11100. The round trip of the suite gives passed 240, canonical 45 (43), failed
0, known difference 1, not generated 32 (34), not translated 2; the two new canonical tests are `instance_in_repeat_expr`
and `instance_in_repeat_until`, which write 20 of 16 and 16 of 10 bytes (the instances reach beyond the `seq`).


### The step that writes setters and `Check` (2026-12-10)

Same surveys with `--prove --read-write` and `--level=1 --timeout=5` (cache), the compiler of this step, over the suite, the
gallery (one run for each of its 29 directories and sub-directories) and `compiler/diff-formats` (now 106 descriptions with
the four new `x_set_*`). The compiler of this survey differs from the final one in one line (a label setter of a field
that is stored as `S64` had a precondition that holds for every value and drew the compiler warning "explicit membership
test may be optimized away" in `enum_long_range_s` and ten more formats); the 11 formats whose generated files differ
from it were compiled and proved again with the final compiler (11 of 11 without a message).

| | before (a85202e) | after |
|---|---:|---:|
| suite, generated with `--read-write` | 302 of 334 | **302 of 334** (32 rejected, the same) |
| suite, compiled without a message | 302 | **302** |
| suite, proved without a message | 302 | **302** |
| gallery, generated with `--read-write` | 71 of 192 | **71 of 192** |
| gallery, proved without a message | 69 of 71 | **69 of 71** (`gif` four messages, `wmf` one warning; both measured with the compiler of a85202e and of this step, the same messages at other lines) |
| `compiler/diff-formats`, generated | 99 of 101 | **104 of 106** (`x_kept`, `x_cycle_cut` rejected; four new) |
| `compiler/diff-formats`, proved without a message | 99 | **104** |

Counts of what gets a setter (a temporary inventory in the compiler, one line per number field, over the same formats; 477 formats generated with
`--read-write`, 1250 types, 2073 number fields): 1376 fields have a setter (integer 952, bit field 170, enumeration 116,
Boolean 93, float 45, the last as `Set_X_Bits`), 88 of them with a relation that `Check` states (`if` condition or
`size`); 480 of the 1250 types have at least one setter. The 697 fields without a setter, by cause: the type is not of the covered shape 636 (repetition 222, parse instances 184,
cycle 70, `switch-on` field 59, nested type with parse instances 44, values from outside 28, `process` 18, byte order from
a value 8, field of a late or opaque type 3); the field is read elsewhere (by another field's repeat, `switch-on` or
`size`, by a read through `_parent` or `_root`, by an argument, or it is the terminator that a `consume: false` field leaves
in the stream) 58 (the comment of the accessor says which); the `valid` of the field cannot be stated 3. Suite alone:
446 of 576 fields (195 of 584 types); gallery: 717 of 1017 (193 of 399 types); diff-formats: 213 of 480 (92 of 267 types,
59 of the fields without a setter are in types in cycles).

Without the option the generated files of all 1052 formats (suite, gallery, `compiler/diff-formats`) are byte for byte
those of a85202e; with it 567 files change (35567 lines added, 4876 removed, which are lines of `Pre` and `Post` that
are wrapped differently, the `@param This` line and the `Parse` postcondition) and no format is lost.

### The step that sets nested values and narrows the shapes without setters (2026-12-10)

`--prove --read-write`, `--level=1 --timeout=5`, cache, the compiler of this step (11f413a and the changes of this step): the suite
302 of 334 generated (32 rejected, as before), 302 compiled and **302 proved without a message**; `compiler/diff-formats`
111 of 113 generated (`x_kept`, `x_cycle_cut` rejected), 111 compiled and **111 proved without a message** (it had 106
descriptions before this step: `x_set_nest`, `x_set_nest_size`, `x_set_nest_valid`, `x_set_nest_cut`, `x_set_nest_if`,
`x_set_nest_arg` and `x_set_rep` are new; `x_set_model` has a nested value now). The gallery was not surveyed again (the
frame measurements below used its largest format with setters, `shapefile_main`, which has 46 setters and 5777 lines; it
was proved on its own in three forms of the frame, two messages in each, as before). The parsers under `examples/` and
the library are proved by `scripts/check.sh prove`.

The inventory of the fields that say `It has no setter` in the comment of their accessor, counted over the generated
packages of the same formats with the compiler of 11f413a and with this one (484 formats generated with `--read-write`:
302 of the suite, 71 of the gallery, 111 of `compiler/diff-formats`; one line per field with a setter):

| | before | after |
|---|---:|---:|
| fields with a setter | 1506 | 1774 |
| number fields that say why they have none | 662 | 584 |
| the type has parse instances | 182 | 182 |
| the type has repetition | 162 | 0 |
| the type has `switch-on` field | 73 | 90 |
| the type is part of a cycle | 71 | 71 |
| a nested type has parse instances | 50 | 50 |
| the type reads values of other types | 26 | 26 |
| read by a construct that `Check` does not state (`repeat-expr`, `switch-on`, an argument, a `valid`, a terminator that stays, `_parent` or `_root`) | 63 | 130 |
| `process` | 18 | 18 |
| byte order from a value | 8 | 8 |
| `Check` cannot state the `valid` | 6 | 6 |
| late or opaque type | 3 | 3 |

The 162 fields in types with a repetition got a setter, or the reason moved to the field that reads them (the count of
the repetition is read by `repeat-expr`: those now say so, and the `switch-on` row hid behind the repetition row before). The classes that remain, and why, are in "No setter" of `docs/codegen.md` and in the
notes of the step: a parse instance reads the stream by position and could overlap the bytes of a field that is set (the
first run of the harness found `x_inst_bits`), and `Write` does not write parse instances, so there is no `Check` that
keeps them; a `switch-on` field would need the case that was parsed in `Check` and in the frame; the cycles, the values from
outside, `process` and the byte order from a value are not covered by the form of `Check` at all (it has no loop and no
re-parse).

Without the option the generated files are byte for byte those of 11f413a: 639 descriptions (suite, gallery, `compiler/diff-formats`),
488 of them generated by both compilers, 1106 files, none different.

### The step that builds a value (2026-12-11)

`--read-write` generates a package `Builder` in every type that can have one (docs/codegen.md, Building a value): 310
of the 544 types of the test suite (234 carry the comment `There is no Builder:` with the reason), and a builder at the
root of 158 of its 298 packages. `scripts/survey.sh --prove --read-write` over the suite: 334 descriptions, 302
generated, 32 rejected (the same 32 as before), 302 of 302 compiled without a message, and 302 of 302 proved without a
message (the proof cache of the machine, 1969 s). Over `compiler/diff-formats` (126 descriptions, with the thirteen
`x_build_*`): 124 generated, 2 rejected, 124 of 124 compiled and proved without a message (the proof cache, 1099 s; the
survey of the 123 descriptions before the three new ones took 6497 s with an empty cache). Without the option the same
survey of the suite compiles and proves 302 of 302 and that of `compiler/diff-formats` 126 of 126 without a message.

With the option, the generated files differ from those of 0a186c5 by additions only: the packages `Builder` with their
comments, the functions `X_Elements` and context clauses in the specifications. Without it they are the same, byte for
byte, for the 652 descriptions of the suite, the gallery and `compiler/diff-formats` (501 generated by both compilers,
1132 files).

The first survey of `compiler/diff-formats` left one description unproved, `x_term_multi_size`: a `Write` of about fifteen
writes in a row whose postcondition `Same_Window (W'Old, W)` could not be shown in five seconds with the runtime that
described a window by a record (`Window_Key`). The runtime describes it by two ghost functions, `Window_First` and
`Window_Last`, now, and the description is proved.
