# Survey of the Kaitai Struct test formats

The generator was run over all 334 `.ksy` files of `kaitai_struct_tests/formats` by `scripts/survey.sh --prove`, with the import path `formats/` and `formats/ks_path/` (what the tests call `$KS_PATH`) and, for `imports_abs`, a checkout of `kaitai_struct_formats` as `KSF_DIR`.

| Result | Formats |
|---|---|
| generated | 272 |
| rejected by the Ada backend with a clear error | 62 |
| failed before the backend (an import was not found) | 0 |
| crashed (stack trace or internal error) | 0 |

Without `KSF_DIR` the file `common/vlq_base128_le.ksy` is not found and `imports_abs` fails before the backend (1 of the 334); the other numbers do not change.

## Rejected

| Count | Reason | Formats |
|---|---|---|
| 6 | cast (`.as<...>`) | cast_nested, cast_to_top, expr_bytes_non_literal, imports_abs, io_local_var, switch_cast |
| 5 | expression that depends on a processed value | process_coerce_bytes, process_coerce_usertype1, process_coerce_usertype2, type_ternary, type_ternary_opaque |
| 5 | `.to_s` of an integer | bcd_user_type_be, bcd_user_type_le, enum_to_i, enum_to_i_invalid, expr_ops_parens |
| 4 | value instance of bytes or string that is not a field | combine_bytes, combine_str, expr_bytes_cmp, expr_bytes_ops |
| 4 | `_io` of a value from outside other than `.size` | instance_io_user, process_repeat_usertype_dynarg_custom, process_repeat_usertype_dynarg_rotate, process_repeat_usertype_dynarg_xor |
| 4 | value instance that is an array, other than a repeated field under another name | expr_calc_array_ops, params_pass_array_int, params_pass_array_str, params_pass_array_struct |
| 3 | a value of `_parent` or `_root` that is not an integer, a boolean or an enumeration | index_to_param_eos, index_to_param_expr, index_to_param_until |
| 2 | types that contain each other | enum_to_i_class_border_1, enum_to_i_class_border_2 |
| 2 | parameter of a type other than integer, boolean or enumeration | cast_to_imported2, imports_cast_to_imported2 |
| 2 | string concatenation | expr_0, expr_3 |
| 2 | value instance that needs the buffer in a type without slices | str_literals, str_literals2 |
| 2 | `_root` used as a value | nav_parent2, nav_parent3 |
| 2 | string literal with a character that a string in Shift_JIS cannot hold or that the Ada backend cannot encode in it (it encodes ASCII, UTF-8, ISO-8859-1, UTF-16LE and UTF-16BE, and for other encodings only ASCII characters) | expr_str_encodings, valid_eq_str_encodings |
| 2 | subscript of a repeated member that is not a numbered element the description uses | imports_params_def_array_usertype_imported, params_pass_array_usertype |
| 1 | `.reverse` of a string | expr_str_ops |
| 1 | `_io` in a value instance | expr_io_eof |
| 1 | `_root` in a description whose top-level type contains itself | nav_root_recursive |
| 1 | `process` in a field whose type depends on a value | process_coerce_switch |
| 1 | a field whose type depends on a value and can be the type itself | recursive_one |
| 1 | conditional expression that is not an integer or a boolean | expr_io_ternary |
| 1 | encoding name that Kaitai Struct does not know (`ASCII\\x`) | str_encodings_escaping_enc |
| 1 | field whose type depends on a value, used in an expression | switch_integers2 |
| 1 | method `to_s` | str_encodings_escaping_to_s |
| 1 | parse instance of a nested value | expr_2 |
| 1 | string interpolation | expr_fstring_0 |
| 1 | value instance of a user type | type_ternary_2nd_falsy |
| 1 | `_parent` in the top-level type of a description, which has no parent | nav_parent_recursive |
| 1 | `_parent` member that is parsed after the field that needs it | debug_array_user_current_excluded |
| 1 | `_parent` or `_root` followed by a member that the type does not have or that cannot be passed | instance_io_user_earlier |
| 1 | the key `parent: false` on a field of a type that uses `_parent` | nav_parent_false |
| 1 | `_io.pos` in an expression of a parse instance | instance_in_sized |

## Formats that failed before the backend, and what happened to them

These five formats used to fail before the backend. None of them failed in the front end of the compiler.

- `expr_sizeof_value_0`, `expr_sizeof_value_sized`: the backend asked the type provider for a member called `_sizeof`, which is no valid identifier; the error came from there. The other targets translate `_sizeof` before they look for a member. Both generate now.
- `imports_abs_abs`, `imports_abs_rel`: the description imports `/for_abs_imports/...`, which is a path below `$KS_PATH`. The tests keep these files in `formats/ks_path/`, a directory the survey did not give the compiler as an import path. Both generate with it.
- `imports_abs`: imports `/common/vlq_base128_le`, a file of the repository `kaitai-io/kaitai_struct_formats`, which is not part of the tests. It is found when `KSF_DIR` names a checkout of that repository. The format is then rejected by the backend like any other that uses `vlq_base128_le`: the first construct the backend does not support is a cast (`.as<u8>`) in the type `group`; the type `vlq_base128_le` also has a repeated field that its instance uses.

## Compilation and proof of the generated parsers

Every generated parser (and every imported description that came with it) was compiled with `-gnat2012 -gnata -gnatwa` and run through `gnatprove --level=1`, by the same script (`scripts/survey.sh --prove --no-cache`). A parser counts as compiled, or as proved, only if no message of the run names one of its files: no error, no warning, no unproved check. The proof run used no answers of provers from an earlier run (`--no-cache`).

- Compiled without a message: **272 of 272**.
- Proved without a message (no unproved check, no warning): **272 of 272**.
- No parser has a message or an unproved check.

The formats that are examples (`examples/`) are proved by `scripts/check.sh prove` as well.

The 34 descriptions of our own that are compared with the Python target (`compiler/diff-formats`) were surveyed the same way (`scripts/survey.sh --prove --no-cache --formats compiler/diff-formats`): all 34 generate and compile without a message, and 31 are proved without a message. In `x_kept` and in `x_rep_self` the provers reach their time limit of one second on one postcondition of `Parse` each, as before; in the run above these were `Kaitai.Streams.Is_Valid (This.Io, Buffer)` (`x_kept.ads:203`) and `Next_Index (Before) <= Next_Index (After)` (`x_rep_self.ads:110`, with an assertion `Same_Window (Before, After)` at `x_rep_self.adb:130`). The third, new in this run, is `x_rep_minmax`: a postcondition of `Parse` (`x_rep_minmax.ads:67`), "provers reached time limit". In single runs the conjunct that is reported changes: `Size (This.D) mod 8 = 0` or `Within (This.D, Buffer)`; with `--timeout=10` the unchanged unit proved completely in two runs of 2 min 40 s and 2 min 50 s. No check of these three is refuted.

## With `--read-write`

`scripts/survey.sh --read-write --prove --no-cache` gives the compiler the
option that makes it generate `Write` for every type.

| Result | Formats |
|---|---|
| generated | 250 |
| rejected by the Ada backend with a clear error | 84 |
| failed before the backend | 0 |
| crashed | 0 |

All 250 parsers, with their `Write`, compile without a message (250 of 250) and are
proved without a message (250 of 250; no unproved check, no warning). Of the 272 formats that generate without the option,
22 are rejected with it:

| Count | Reason | Formats |
|---|---|---|
| 6 | `Write` of a type whose `seq` needs a parse instance (it is not written, so what is written would not agree with the count, size or condition that was computed from it) | instance_in_repeat_expr, instance_in_repeat_until, position_in_seq, valid_fail_contents_inst, valid_fail_inst, valid_fail_repeat_inst |
| 5 | a terminator of more than one byte | str_pad_term_utf16, term_strz_utf16_v1, term_strz_utf16_v2, term_strz_utf16_v3, term_strz_utf16_v4 |
| 4 | a field whose type is an integer of different kinds, chosen by a value | non_standard, switch_integers, switch_multi_bool_ops, valid_switch |
| 3 | an opaque type whose package has no `Write` in the contract | opaque_external_type, opaque_external_type_02_parent, opaque_with_param |
| 2 | a value cut from bytes with a size and a terminator or padding | struct_pad_term, struct_pad_term_equal |
| 2 | types that contain each other (`Write` is not generated for them) | imports_circular_a, imports_circular_b |

Seven formats that are rejected without the option are rejected with another
message: `cast_to_top`,
`nav_parent_recursive`, `nav_root_recursive` and `recursive_one` (the type contains itself, so
`Write` is not generated for it), `type_ternary_opaque` (an opaque type without `Write`) and
`switch_integers2` (an integer of different kinds, chosen by a value) and
`instance_in_sized` (a `seq` that needs a parse instance, as in the table above).
