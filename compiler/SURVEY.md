# Survey of the Kaitai Struct test formats

Produced on 2026-12-11 (the acceptance of milestone M11, the write path) by `scripts/survey.sh --prove` and `scripts/survey.sh --prove --read-write`, with the compiler and the library of commit 0279352, over the 334 `.ksy` files of `kaitai_struct_tests/formats` (import path `formats/` and `formats/ks_path/`, which is what the tests call `$KS_PATH`; for `imports_abs` a checkout of `kaitai_struct_formats` as `KSF_DIR`), over the 192 formats of the gallery `kaitai_struct_formats` (one run for each of its 22 directories and 7 sub-directories, with the directory as `--formats`) and over the 126 descriptions of `compiler/diff-formats`. The proof cache `GNATPROVE_CACHE` was used (see "Compilation and proof"). The table below is the plain survey of the suite; the numbers of the surveys with `--read-write`, of the gallery and of `compiler/diff-formats` are in "Milestone M11: before and after" and in the sections they point to.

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

The table is the state at the end of M10 (tag 0.6.0). `--read-write` generates more since: see "Milestone M11: before and after" below.

No format that was generated at 070d398 is rejected now, and the generated code of every format that was generated at the end of the step before `substring` is the same as it is now (the last step added `expr_str_ops` and `expr_ops_parens` and nothing else).

The 20 formats of the suite that are generated now and were rejected at 070d398 (19 with `--read-write` when this was measured; `type_ternary_opaque` needed an opaque type that has no `Write`, which is written from its bytes since):

| Construct | Formats |
|---|---|
| `.to_s` of an integer, string concatenation, string interpolation, a string or bytes that the description makes from fields | `bcd_user_type_be`, `bcd_user_type_le`, `enum_to_i`, `enum_to_i_invalid`, `expr_0`, `expr_3`, `expr_fstring_0`, `expr_bytes_cmp`, `expr_bytes_non_literal`, `expr_bytes_ops`, `str_literals`, `str_literals2` |
| a conditional expression between bytes or strings that do not lie in the same place, `process` in a branch | `combine_bytes`, `combine_str`, `process_coerce_bytes`, `process_coerce_usertype1`, `process_coerce_usertype2`, `type_ternary_opaque` |
| `substring` (after `.reverse` and `.to_s` of an integer, which were generated earlier in M10) | `expr_str_ops`, `expr_ops_parens` |

The five formats of the gallery that are generated now are `archive/android_bootldr_asus`, `archive/lzh`, `archive/xar`, `common/dos_datetime` and `filesystem/vfat`.

## Milestone M11: before and after

M11 is the write path: `Write` for everything that parses, setters and `Check`, builders. "Before" is the tag `0.6.0` (the numbers of this document at the tag); "after" is the tree of commit 0279352, measured on 2026-12-11 by the scripts named in each row (the proof cache was used, `--level=1 --timeout=5`). The suite is the 334 formats of `kaitai_struct_tests`, the gallery the 192 of `kaitai_struct_formats` (29 runs, one for each directory), `compiler/diff-formats` has 74 descriptions at the tag and 126 now.

| | before (0.6.0) | after |
|---|---|---|
| suite with `--read-write`, generated / rejected | 281 / 53 | **302 / 32** |
| suite formats that are generated without the option and rejected with it | 21 | **0** |
| suite with `--read-write`, compiled / proved without a message | 281 of 281 / 281 of 281 | **302 of 302 / 302 of 302** |
| gallery with `--read-write`, generated / rejected | 68 / 124 | **71 / 121** |
| gallery generated without the option and rejected with it | 5 | **2** |
| gallery with `--read-write`, compiled / proved without a message | 68 of 68 / 66 of 68 | **71 of 71 / 68 of 71** (`gif`, `wmf`, `uefi_te`, see "The gallery") |
| `compiler/diff-formats` (74 descriptions before, 126 now), generated | 74 of 74 | **126 of 126** |
| `compiler/diff-formats` with `--read-write` | 67 of 74 (the table of the tag says 64) | **124 of 126** |
| `compiler/diff-formats` generated without the option and rejected with it | 7 | **2** |
| `compiler/diff-formats` with `--read-write`, compiled / proved without a message | 67 of 67 | **124 of 124** |
| round trip of the suite (`SUITE.md`), passed / canonical / failed / not generated | 242 / 24 / 0 / 51 | **240 / 45 / 0 / 32** |
| what `scripts/diff-python.sh` compares | what `Parse` reads | `Parse`, and with `--write`, `--set` and `--build` what `Write` writes, what the setters change and what the builders make (`DIFF.md`) |
| types with setters (suite, gallery, `compiler/diff-formats`) | 0 | **568** (198, 224, 146), 1701 setter procedures |
| types with a `Builder` | 0 | **687** (310 of 543, 228 of 364, 149 of 316) |

All three surveys of the suite with the option (302 of 334 generated, 302 compiled, 302 proved without a message) are as in "With `--read-write`" below. The 32 formats that are rejected with the option are the 32 that are rejected without it, for the same reasons (the table "Rejected" and its groups): `--read-write` rejects no format of the suite that the plain run generates. The 21 that were rejected only with the option at the tag, and the step that made each generated (all in "With `--read-write`"): a `seq` that needs a parse instance (6: `instance_in_repeat_expr`, `instance_in_repeat_until`, `position_in_seq`, `valid_fail_contents_inst`, `valid_fail_inst`, `valid_fail_repeat_inst`), a terminator of more than one byte (5: `str_pad_term_utf16`, `term_strz_utf16_v1` to `v4`), an integer of different kinds chosen by a value (4: `non_standard`, `switch_integers`, `switch_multi_bool_ops`, `valid_switch`), an opaque type (4: `opaque_external_type`, `opaque_external_type_02_parent`, `opaque_with_param`, `type_ternary_opaque`) and a value cut from bytes with a size and a terminator or padding (2: `struct_pad_term`, `struct_pad_term_equal`).

What changed for a user who does not use the option (from `CHANGELOG.md`; for the release the compiler of the tag was built again and the generated code compared):

- **Generated code.** None of it changed. The code that the compiler of the tag 0.6.0 generates without `--read-write` for the suite (616 files) and for the gallery (150 files) is the same, byte for byte, as that of this compiler. The fix of a `switch-on` over a Boolean with both cases changes the code of a description that has one; no format of the suite or of the gallery does (`x_switch_bool` of `compiler/diff-formats` does). With the option, of the 574 files of the suite and the 140 of the gallery that the tag generates, 509 and 140 differ; no subprogram or type of a specification of the tag is gone or has another profile.
- **Library.** New subprograms: `Kaitai.Writers.Seek_Zeroed`, `Write_Bytes_Term_Multi` (with the ghost `Reads_Back_Multi` of its body), the ghost `Window_First` and `Window_Last`, and `Kaitai.Streams.Span`. One existing declaration changed: the postcondition of the ghost function `Same_Window` of `Kaitai.Writers` says in addition what it means (equal `Window_First` and `Window_Last`). Nothing that a parser of the plain run calls changed (`git diff 0.6.0 HEAD -- src`: three files, 138 lines added, 1 removed); the library and the examples are proved again by `scripts/check.sh prove` (3454 and 10706 checks).
- **Scripts.** `scripts/diff-python.sh` has the options `--write`, `--set` and `--build`; without them it compares what `Parse` reads, as before. `scripts/survey.sh --formats DIR` and `--no-cache` are older (0.6.0).
- **Everything else in 0.7.0 is `--read-write` only:** `Write` of parse instances, of cut values, of terminators of more than one byte, of integers of different kinds, of opaque types; setters and `Check`; builders; the `Parse` postcondition that gives `Check`.

What `--read-write` still rejects that the plain run generates, and why, grouped (4 formats of the three sets):

- **`contents` with a condition (2 formats of the gallery: `archive/cpio_old_le`, `image/webp`).** `Write` of a `contents` field that is optional is not generated (`not supported by the Ada backend: `contents` with a condition`).
- **A value cut from bytes with a size and a terminator or padding, in types that contain each other (1 format of `compiler/diff-formats`: `x_cycle_cut`).** The types of the cycle are written in several parts, and the extent of the cut is not known to the part that writes the field.
- **A `seq` that needs a parse instance with an `io` other than the stream of its type (1 format of `compiler/diff-formats`: `x_kept`).** The instance is not written, so what is written would not agree with the count, size or condition that was computed from it.

The limits of what is generated with the option (not rejected, but not covered) are in "Open limits of the write path" at the end of the section "With `--read-write`".

## Rejected

| Count | Reason | Formats |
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

Every generated parser (and every imported description that came with it) was compiled with `-gnat2012 -gnata -gnatwa` and run through `gnatprove --level=1 --timeout=5`, by the same script (`scripts/survey.sh --prove`). A parser counts as compiled, or as proved, only if no message of the run names one of its files: no error, no warning, no unproved check. The proof run used the proof cache (`GNATPROVE_CACHE`): a check that an earlier run with the same switches had proved was not proved again. The weekly run of `.github/workflows/proof.yml` proves everything without the cache. The runs of 2026-12-11:

| Set | Run | Generated | Compiled without a message | Proved without a message |
|---|---|---|---|---|
| suite (334 formats) | `scripts/survey.sh --prove` (339 s) | 302, 32 rejected | **302 of 302** | **302 of 302** |
| suite | `scripts/survey.sh --prove --read-write` (400 s) | 302, 32 rejected | **302 of 302** | **302 of 302** |
| `compiler/diff-formats` (126) | `--prove` (168 s) | 126 | **126 of 126** | **126 of 126** |
| `compiler/diff-formats` | `--prove --read-write` (184 s) | 124, 2 rejected | **124 of 124** | **124 of 124** |
| gallery (192) | `--prove`, 29 runs (3038 s) | 73, 119 rejected | **73 of 73** | 70 of 73 |
| gallery | `--prove --read-write`, 29 runs (7995 s) | 71, 121 rejected | **71 of 71** | 68 of 71 |

No format of the suite or of `compiler/diff-formats` has a message or an unproved check, with the option and without it; the three formats of the gallery that have one are in "The gallery". These runs used the cache: they say that every check was proved at some time with these switches, not that every one is proved within five seconds now (a survey of 123 descriptions of `compiler/diff-formats` with an empty cache took 6497 s in the step of the builders). `uefi_te` of the gallery, the one finding that is new in this acceptance, was proved again with `--no-cache` (829 s for its directory) and has the same two messages.

The formats that are examples (`examples/`) and the library are proved by `scripts/check.sh prove` (3454 checks of the library and of the examples, 10706 of the tests, all proved, in the run of 2026-12-11).

## The gallery

The formats of the repository `kaitai_struct_formats` (192 in its directories, at the commit that the checkout `KSF_DIR` has) are not part of the tests; they show what real descriptions need. `GALLERY.md` is the inventory of them: every reason of every rejected format, the groups, the order in which they free the most formats, the three formats that are not clean, and the comparison with the Python target. The survey was run once for each of the 22 directories and 7 sub-directories that hold descriptions (`scripts/survey.sh --prove --formats DIR` with `KSF_DIR` for the imports between directories), plain and with `--read-write`:

| | plain | `--read-write` |
|---|---|---|
| generated | 73 | 71 |
| rejected by the Ada backend | 119 | 121 |
| failed before the backend, crashed | 0 | 0 |
| compiled without a message | 73 of 73 | 71 of 71 |
| proved without a message | 70 of 73 | 68 of 71 |

These are the runs of 2026-12-11 (tree 0279352; the same 29 runs for the two columns, 3038 s and 7995 s). The two formats that are rejected only with the option are `archive/cpio_old_le` and `image/webp` (`contents` with a condition). Four formats that are generated are not clean. `gif`, `webp` and `wmf` were found by the survey of M10 and are not caused by M11 (the plain code is the same, and the messages are the same ones); `uefi_te` is new with the write path:

- `image/gif` has two checks that the provers do not prove in five seconds (`gif.adb:287`, the overflow check of a multiplication whose left operand is a shift, see `GALLERY.md`, and `gif.adb:403`, `Same_Window`). With `--read-write` it has four: the same two (now `gif.adb:591` and `635`, `gif.adb:861`; the multiplication appears twice), and `gif.ads:2720`, the postcondition `Kaitai.Writers.Is_Valid (W, Target)` of `Write` (both reach the time limit; the second also the memory limit).
- `image/webp` and `image/wmf` have a flow warning "unused assignment" in the generated code (`webp.adb:251`, `wmf.adb:205` plain; with `--read-write` `wmf.adb:697`, and `webp` is rejected with the option, see above).
- `executable/uefi_te` is proved without the option and not with it: in the package `Te_Header_Type` the postcondition of `Parse` (`uefi_te.ads:773`, `Kaitai.Streams.Pos (S) = Kaitai.Streams.Pos (S'Old) + 40` and its overflow check) reaches the time limit. The plain `Parse` has no statement about the number of bytes it consumed; with the option, the `Parse` of a type of a fixed length that another type cuts from a window of a plain size says it (`CHANGELOG.md`, Changed), and for this type of 40 bytes the provers do not show it in five seconds. A survey of the directory without the cache (829 s) gives the same two messages. This was a finding of the acceptance (it was proved before the step of the setters, when the gallery was 69 of 71); it was fixed after the run: the types of the fields of such a type did not say how much they read, so the type could not show its own statement; now they do (`x_set_nest_deep` of `compiler/diff-formats`, which the compiler before the fix does not prove). With the fix the survey of the directory proves 3 of 3, which makes the gallery 69 of 71 with the option; the tables keep the numbers of the run. The generated code changed in `uefi_te` and `network/hccap` of the gallery, `eof_exception_sized`, `eos_exception_bytes` and `eos_exception_sized` of the suite and `x_made_nested`; the surveys with `--prove --read-write` were repeated for the suite (302 of 302) and `compiler/diff-formats` (now 127 descriptions, 125 generated, 125 of 125).

What the gallery formats that stay rejected need is the same as for the suite, with the weights of a real corpus (119 formats): `_root` and `_parent` as values and values from outside that are not integers, booleans or enumerations (46), a field whose type depends on a value inside a cycle of types, or a cycle that no field can break (31), parse instances of nested values, used in expressions, whose type depends on a value or without `pos` (17), fields and repetitions whose type depends on a value (7), a subscript of a repeated member with an index that is not a constant (5), `_io` and windows of fields of the parent (4), mixed types in a `switch-on` (4), division of floats (3), and two single cases (a cast of an integer that can lie outside the type, a conditional expression between UTF-16 strings of two byte orders). `image/nitf` and `image/png` use `substring`, which is generated now; the first construct that the compiler rejects in them is another one (`nitf`: a value of `_parent` that is an array, `_parent.header.ldnfo`; `png`: `_root` as a value and a parse instance whose type depends on a value), so it is not known what else they would need after that.

### After 0.7.0: `_root._io` in a nested type (2026-12-13)

The first step of `GALLERY.md` ("What to do first"): `io: _root._io` on a parse instance of a nested type and `_root._io.size` in a nested type are generated as in the top-level type. Measured by generating every description of the suite, of `compiler/diff-formats` and of the gallery with the compiler before and after the step, plain and with `--read-write`:

| | before | after |
|---|---|---|
| gallery, generated plain / with `--read-write` | 73 / 71 | **81 / 79** |
| generated files of the suite, of `compiler/diff-formats` and of the 73 (71) gallery formats | | the same, byte for byte |
| suite, generated | 302 | 302 (`nav_parent2` and `nav_parent3` have a parse instance whose type depends on a value as well) |

The eight formats are the ones that the inventory names for the step: `archive/android_bootldr_huawei`, `archive/android_dto`, `archive/mozilla_mar`, `filesystem/gpt_partition_table`, `font/grub2_font`, `game/fallout_dat`, `game/quake_pak` and `serialization/microsoft_cfb`. All eight are proved without a message, plain and with `--read-write` (`scripts/survey.sh --prove`, with the cache). On a synthetic input of each and 200 mutations of it (1608 inputs, 970 parsed) the Ada parsers and the Python parsers agree on every value (`scripts/diff-python.sh`, 77765 values compared, no difference). With `--write`, what Ada writes is read back as the same value by both parsers; the bytes differ from those that Python writes in `mozilla_mar` and `quake_pak` (228 inputs), where the bytes that only an instance with `io: _root._io` reads lie between the fields: `Write` does not write such an instance and leaves zeros there (`docs/codegen.md`, "Writing"; the same limit as `network/hccap` in `GALLERY.md`). In the other formats these bytes lie after the fields, the case that the comparison knows.

Two uses of `_root._io` are rejected with the step, because the buffer of the type is not the input there: in a type that is read from processed bytes, and in a description that is imported (`compiler/rejected/root_io_processed.ksy`, `root_io_imported.ksy`). The second was generated before for the top-level type of the imported description and read from the whole input (85 of 201 inputs of a description of four fields gave other bytes than Python); `image/jpeg` and `image/png`, which import `image/exif`, are rejected for it now where they had other reasons before. `GALLERY.md` is the inventory before the step and is not changed.

### After 0.7.0: no `Write` that leaves an instance out (2026-12-16)

`Write` did not write a parse instance with an `io` other than the stream of its type, or one whose type contains itself or is part of a cycle of types, and said so only in the documentation. The comparison with the Python target over the gallery showed what that means for a real format: `network/hccap`, `game/quake_pak` and `archive/mozilla_mar` were written with zeros where the data that the instances read is (`GALLERY.md`, and the step above). The compiler rejects a description with such an instance with `--read-write` now, after everything else, so that a description that is rejected without the option keeps its message. Measured by generating every description with `--read-write` before and after:

| with `--read-write` | before | after | rejected for it |
|---|---|---|---|
| suite (334) | 302 | **300** | `cast_to_top` (cycle), `instance_io_user` (`io`) |
| `compiler/diff-formats` (130) | 128 | **120** | `x_cycle_inst`, `x_cycle_inst_a`, `x_cycle_inst_b` (cycle), `x_inst_beyond`, `x_instances`, `x_io_window`, `x_root_io_imported`, `x_root_io_nested` (`io`) |
| gallery (192) | 79 | **69** | `filesystem/lvm2` (cycle), `network/hccap`, `archive/android_bootldr_huawei`, `archive/android_dto`, `archive/mozilla_mar`, `filesystem/gpt_partition_table`, `font/grub2_font`, `game/fallout_dat`, `game/quake_pak`, `serialization/microsoft_cfb` (`io`) |

The generated files of all other descriptions are the same, byte for byte, and without the option nothing changes (302, 130 and 81 generated). Whether the bytes of an instance are lost depends on the input: an instance that reads the window of a field whose type reads all of the window loses nothing, and the round trips of the test descriptions above did compare equal. The compiler cannot see that from the description, so it rejects all of them. The step that writes these instances is planned (issue #31); it gives the formats back.

Checked on the final tree: `scripts/check-rejected.sh` 111 of 111 (two new cases, `write_instance_io` and `write_instance_cycle`), the round trip of the suite passed 238, canonical 45, failed 0, not generated 34 (240, 45, 0 and 32 before), and `scripts/diff-python.sh --write --set --build` skips the rejected descriptions.

### After 0.7.0: `Write` of the instances that read the stream of the top-level value (2026-12-30)

The first three steps of the way that gives the formats of the section above back (issue #31). An instance with `io: _root._io` in the top-level type is an instance of the stream of that type, in `Parse` and in `Write`; one in a type under it, and one that reads the window of a field (`io: x._io`, `io: _root.x._io`), is written by a pass of its own at the end of `Write` of the top-level type (`Write_Root_Instances`, `docs/codegen.md`, Writing). Measured by generating every description with the compiler before and after, plain and with `--read-write`:

| with `--read-write` | before | after | given back |
|---|---|---|---|
| suite (334) | 298 | **299** | `instance_io_user` (window) |
| `compiler/diff-formats` (133 before, 137 after) | 123 | **133** | `x_instances`, `x_kept`, `x_root_io_imported` (top-level type), `x_root_io_nested` (pass), `x_io_window`, `x_inst_beyond` (window); new: `x_root_io_reach`, `x_io_window_write`, `x_inst_from_end`, `x_switch_reserved` |
| gallery (195, at `41667e5`) | 65 | **73** | `archive/android_bootldr_huawei`, `archive/android_dto`, `archive/mozilla_mar`, `filesystem/gpt_partition_table`, `font/grub2_font`, `game/fallout_dat`, `game/quake_pak` (pass), `network/hccap` (window) |

Still rejected for an instance: `serialization/microsoft_cfb` (`io: _root._io` in a type that contains itself, which the pass does not reach), `filesystem/lvm2` (a cycle); of our own the three `x_cycle_inst`; of the suite `cast_to_top`. Without the option the generated code changes only where the top-level type has such an instance (it reads `This.Io` now, and the type has `Io` and `Belongs_To`).

Before the pass was built, the outputs of `Write` were compared with their inputs field by field: no field starts at another offset in the output (249 tests of the suite, 13221 outputs of 123 descriptions of `compiler/diff-formats`), so the position of the input is the position in the output. The comparison with the Python target on inputs made for the seven formats (1407 inputs, 991 parsed by both, 416 rejected by both) found one defect, which is older than the step: an instance at a position counted from the end of the stream (`pos: _io.size - 512` in `gpt_partition_table`) that does not reach the end left the output shorter than the input, and all 153 outputs read back as another value. Zeros follow such an instance up to the size of the stream of the input now (`x_inst_from_end`: 150 of 171 outputs before, none after). After it: `write` 991 the same and 155 known (`instance-not-parsed`), read back by Ada and by Python and written twice 991 of 991 the same, bytes equal to those of Python 793, known 194 (`quake_pak` 41, `gpt_partition_table` 153), skipped 4.

The instances over the window of a field were compared with the Python target on `hccap` (a synthetic input of three records), `instance_io_user`, `x_io_window`, `x_inst_beyond` and `x_io_window_write` (1005 inputs, 494 parsed by both): every output reads back as the input in Ada and in Python, and a second `Write` gives the same bytes; the bytes differ from those of Python for 51 inputs of `x_io_window_write`, where an instance lies in the window of a field and Python writes the window over it (`python-window-over-instance`).

All descriptions that have the pass are proved without a message with `--read-write` at `--level=1 --timeout=5` (13 minutes without the cache for the seven gallery formats of the first kind, 3 minutes for nine with it; 6 minutes for the four of the window). `Write` of a `quake_pak` file takes 1925 instructions for each entry with the pass, with 1000 entries as with 10000, and 749 for the same description without the bodies.

Checked on the final tree: `scripts/check-rejected.sh` 112 of 112, `compiler/diff-formats` proved 137 of 137 and with `--read-write` 133 of 133, the round trip of the suite passed 239, canonical 45, failed 0 (238, 45 and 0 before: `instance_io_user`).

### After 0.7.0: `Write` of the instances whose type holds the type that has them (2026-12-31)

The fourth step (issue #31). A type that contains itself only in a parse instance that `Parse` does not read is written as any other type; `Write_Instances` and `Write_Root_Instances` call themselves for the value of the instance, with a parameter `Depth` that ends the calls (`docs/codegen.md`, Writing). Generated with the compiler before and after, plain and with `--read-write`: the files of two descriptions change, both with the option, and both were rejected before.

| with `--read-write` | before | after | given back |
|---|---|---|---|
| suite (334) | 299 | **300** | `cast_to_top` |
| `compiler/diff-formats` (137 before, 138 after) | 133 | **134** | new: `x_inst_self` |
| gallery (195, at `41667e5`) | 73 | **74** | `serialization/microsoft_cfb` |

Measured first: `filesystem/lvm2`, the other format of the gallery that was rejected for a cycle, is rejected rightly. Its type `metadata_area_header` has as its first field a value of the type itself, without a condition, so no input can be parsed; it is a defect of the description and no aim of the step. Still rejected for an instance: `lvm2`, and of our own the three `x_cycle_inst`, whose instance has a type of a cycle that the generator breaks (the procedure of the instance is in the package `Deferred`). Neither the gallery nor the suite has another such description.

Compared with the Python target (`scripts/diff-python.sh --write`): `microsoft_cfb` on a file made for it (a header, a table, a directory of four entries with two siblings and the mini stream) and 200 mutations of it, 149 parsed by both and 52 rejected by both, every output read back as the input by Ada and by Python, a second `Write` the same bytes, the bytes equal to those of Python for all 149; `x_inst_self` (a chain of three nodes, a tree of four in the stream of the top-level value) 77 parsed by both, 124 rejected by both, the same four results for all 77; `cast_to_top` is parsed by neither for any input, since its instance is a value of the type at a fixed position, and `Write` of it fails with `Limit_Exceeded`. The three descriptions are proved without a message with `--read-write` at `--level=1 --timeout=5` (4 minutes for `cast_to_top` and `microsoft_cfb` without the cache).

The end of the recursion can also be proved from the depth that `Parse` stores in the value, without a parameter: tried by hand on `cast_to_top` (`Decreases => Depth (This)`, a new postcondition of `Parse`), proved. The parameter was kept, since it changes no `Parse`.

Checked on the final tree: `scripts/check.sh`, `scripts/check-rejected.sh` 112 of 112, `compiler/diff-formats` proved 138 of 138 and with `--read-write` 134 of 134, the suite 285 passed and 1 known difference, its round trip passed 239, canonical 45, failed 0, known differences 2: the round trip of `cast_to_top` is one now (`KNOWN_ROUND_TRIP` of `scripts/run-kaitai-suite.sh`, which holds for the round trip only), since `Write` of its endless chain fails with `Limit_Exceeded`.

## With `--read-write`

`scripts/survey.sh --read-write --prove` gives the compiler the
option that makes it generate `Write` (and the setters, `Check` and the builders) for every type. The survey of the
suite on 2026-12-11 (tree 0279352):

| Result | Formats |
|---|---|
| generated | 302 |
| rejected by the Ada backend with a clear error | 32 |
| failed before the backend | 0 |
| crashed | 0 |

All 302 parsers, with their `Write`, setters and builders, compile without a message (302 of 302) and are proved
without a message (302 of 302; no unproved check, no warning). These are the same 302 formats that generate without the
option, and the 32 that are rejected are the same 32 and have the reasons of the table "Rejected" above, with the same message with the option and without it (compared line by line in the two `survey.tsv`). No format of
the suite is rejected only with the option any more (21 were at the tag 0.6.0, see "Milestone M11: before and after").
The steps that got there are below, each with the numbers of its day; the first subsection is what the step that writes the terminators, the opaque types and the cut values left (derived from the survey of 2026-12-08).

### The steps before the parse instances (2026-12-09)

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

### Acceptance of the write path (2026-12-11)

The runs of the acceptance of M11, on commit 0279352 with a compiler built from it (all with the proof cache and `--level=1 --timeout=5`; the numbers are in "Milestone M11: before and after", "Compilation and proof of the generated parsers" and "The gallery" above, and in `SUITE.md` and `DIFF.md`):

| Run | Result |
|---|---|
| `scripts/check.sh` (all steps: format, build, test, fuzz, prove, target, bench, doc) | passed; tests 19481 checks, 0 failed (host), 18461 + 565 + 415 on the simulated STM32F4 with the light and with the embedded run-time library, 0 failed; proof 3454 + 10706 checks, all proved |
| `scripts/check-rejected.sh` | 107 of 107 descriptions rejected with the message that their first line names |
| `scripts/generate-examples.sh --check` | the examples under `examples/` are up to date |
| `scripts/survey.sh --prove`, `--prove --read-write` | suite 302 / 302 / 302 and 302 / 302 / 302 (generated, compiled, proved), `compiler/diff-formats` 126 and 124 of 124, gallery 73 (70 proved) and 71 (68 proved) |
| `scripts/run-kaitai-suite.sh`, `--round-trip` | 285 passed, 1 known difference, 32 not generated, 2 not translated; round trip 240 passed, 45 canonical, 0 failed |
| `scripts/diff-python.sh` | 410 formats compared, 82410 inputs, 0 unexplained differences, 1 format that does not build in this mode (see `DIFF.md`) |
| `scripts/diff-python.sh --write --inputs 40` | 409 formats, 11652 inputs written, 0 different in the five checks |
| `scripts/diff-python.sh --set --inputs 40` | 92081 combinations, 84956 written, 0 different in the six checks |
| `scripts/diff-python.sh --build --inputs 40` | 5664 values built through the builders of 188 formats, 0 different |

Two findings of these runs were fixed after them, and the numbers above are those before the fixes (see "The gallery" and `DIFF.md`): `executable/uefi_te` with `--read-write` had two unproved checks in the postcondition of the `Parse` of `Te_Header_Type` (the gallery counted 68 of 71 proved instead of 69 of 71), and the dump program of `x_opaque_field` did not compile in `scripts/diff-python.sh` without `--write`.

### Open limits of the write path

What `--read-write` generates and what it does not, with the number of formats that it touches (a format is a generated package, counted as in the surveys of this document: the suite 302 generated, the gallery 71, `compiler/diff-formats` 124; counts for the three sets are given in this order). A count of types is of the types of the generated packages (543, 364 and 316 types).

- **A parse instance that does not parse makes `Write` fail.** `Write` of a type with a parse instance reads the instance from the bytes of the input, and fails with the reason of the instance (`END_OF_STREAM` for a position or size beyond the data, `Validation_Expr` for a `valid` that does not hold) where the Python target fails too (docs/codegen.md, Writing). Packages with `Write_Instances`: 23, 16 and 19 (58 in all). Of the 11652 inputs that `diff-python.sh --write` parses, 269 fail in `Write` for this reason, in 20 formats (the known difference `instance-not-parsed`).
- **Parse instances that are not written.** An instance with an `io` other than the stream of its type, and instances of a type that contains itself or is part of a cycle, are not in the output (the comment of `Write` says so): 2, 1 and 3 formats (6 in all: `cast_to_top`, `instance_io_user`, `hccap`, `x_cycle_inst`, `x_cycle_inst_a`, `x_io_window`). Where the `seq` needs such an instance the format is rejected with the option (`x_kept`, 1 format). `scripts/diff-python.sh --write` leaves the lines of these instances out of the comparison (783 dump lines in the run) and counts the length of the Python bytes as `instances-not-written` (50 inputs, 3 formats).
- **Rejected with the option and generated without it (4 formats):** `contents` with a condition (gallery, 2), a value cut from bytes with a size and a terminator or padding in types that contain each other (`x_cycle_cut`, 1), a `seq` that needs a parse instance with another `io` (`x_kept`, 1).
- **No setters for a number that something reads, and for the shapes below.** Bytes, strings and the elements of a repetition have no setters, and a float has `Set_X_Bits` only. Types with at least one setter: 198 of 543, 224 of 364, 146 of 316 (568 of 1223). The number fields without a setter, by the cause that the comment of the accessor names (fields, with the formats in brackets; suite, gallery, `compiler/diff-formats`):

| Cause | suite | gallery | `compiler/diff-formats` |
|---|---|---|---|
| the type has parse instances | 34 (12) | 68 (12) | 72 (17) |
| a nested type has parse instances | 2 (2) | 38 (5) | 4 (2) |
| the type has a `switch-on` field | 23 (17) | 31 (12) | 34 (12) |
| read by a construct that `Check` does not state (`repeat-expr`, `switch-on`, an argument, a `valid`, the terminator of a `consume: false` field, `_parent` or `_root`) | 25 (17) | 57 (29) | 38 (29) |
| the type is part of a cycle | 3 (3) | 7 (2) | 54 (13) |
| the type reads values of other types | 1 (1) | 15 (6) | 5 (3) |
| the type has `process` | 7 (7) | 4 (1) | 6 (2) |
| the byte order depends on a value | 7 (3) | 0 | 0 |
| `Check` cannot state the `valid` of the field | 1 (1) | 0 | 3 (1) |
| the type has a field of a late, opaque type, or of itself | 0 | 0 | 3 (2) |
| **all** | **103 (58)** | **220 (44)** | **219 (77)** |

- **No builders.** Types with a builder: 310 of 543, 228 of 364, 149 of 316 (687 of 1223); at the root of a package: 158 of 308, 17 of 71, 49 of 129. The types without one, by the reason that the comment `There is no Builder:` names (types, with the formats in brackets; a type that has a field of a type without a builder says so and is counted under the reason of that type):

| Reason | suite | gallery | `compiler/diff-formats` |
|---|---|---|---|
| values from outside (a parameter that is used as a whole, or a value of an enclosing type) | 46 (21) | 19 (9) | 14 (7) |
| parse instances | 28 (24) | 33 (17) | 33 (20) |
| `process` | 34 (31) | 2 (1) | 4 (4) |
| bytes or a string with a terminator of several bytes, or `size-eos` with a terminator or padding | 28 (9) | 2 (1) | 14 (5) |
| a repetition whose elements are not numbers of a fixed size or nested values | 26 (22) | 9 (7) | 9 (8) |
| `repeat-until` | 14 (12) | 15 (8) | 6 (5) |
| a byte order from a value | 12 (5) | 0 | 0 |
| a `switch-on` whose cases are not integers or not nested values | 12 (6) | 25 (14) | 4 (2) |
| a type cut from bytes with a terminator or padding | 9 (6) | 0 | 9 (6) |
| a parameter that is not a number or a Boolean | 7 (4) | 0 | 0 |
| `_io` in an `if`, size or count | 6 (4) | 13 (7) | 7 (4) |
| a size, `if` or argument that reads more than the integers before it | 0 | 10 (7) | 7 (6) |
| an opaque or foreign type | 4 (3) | 0 | 2 (1) |
| a type in a cycle | 3 (3) | 4 (2) | 53 (13) |
| the first field has an `if` | 3 (3) | 0 | 3 (2) |
| a `valid` that the builder cannot state | 1 (1) | 0 | 2 (2) |
| a field named like a member of the builder (`chs_end`, `ofs_end`) | 0 | 4 (2) | 0 |
| **all** | **233 (149)** | **136 (54)** | **167 (78)** |

The counts of the two tables are those of the generated specifications of this run (`scripts/survey.sh --read-write`, the files of every package once; the comment of an accessor that says "It has no setter" and the comment "There is no Builder:" counted by cause). `scripts/diff-python.sh --build` has no input for the formats whose top-level type has no builder (5719 inputs of 207 formats in the run), and `--set` sets only the fields that have setters.
