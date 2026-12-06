# Survey of the Kaitai Struct test formats

The generator was run over all 334 `.ksy` files of `kaitai_struct_tests/formats` by `scripts/survey.sh --prove`, with the import path `formats/` and `formats/ks_path/` (what the tests call `$KS_PATH`) and, for `imports_abs`, a checkout of `kaitai_struct_formats` as `KSF_DIR`.

| Result | Formats |
|---|---|
| generated | 282 |
| rejected by the Ada backend with a clear error | 52 |
| failed before the backend (an import was not found) | 0 |
| crashed (stack trace or internal error) | 0 |

Without `KSF_DIR` the file `common/vlq_base128_le.ksy` is not found and `imports_abs` fails before the backend (1 of the 334); the other numbers do not change.

## Rejected

| Count | Reason | Formats |
|---|---|---|
| 5 | `.to_s` of an integer | bcd_user_type_be, bcd_user_type_le, enum_to_i, enum_to_i_invalid, expr_ops_parens |
| 5 | expression that depends on a processed value | process_coerce_bytes, process_coerce_usertype1, process_coerce_usertype2, type_ternary, type_ternary_opaque |
| 5 | value instance that is an array, other than a repeated field under another name | expr_calc_array_ops, params_pass_array_int, params_pass_array_str, params_pass_array_struct, type_ternary_2nd_falsy |
| 4 | value instance of bytes or string that is not a field | combine_bytes, combine_str, expr_bytes_cmp, expr_bytes_ops |
| 3 | `_io` of a value from outside other than `.size` | process_repeat_usertype_dynarg_custom, process_repeat_usertype_dynarg_rotate, process_repeat_usertype_dynarg_xor |
| 3 | a value of `_parent` or `_root` that is not an integer, a boolean or an enumeration | index_to_param_eos, index_to_param_expr, index_to_param_until |
| 2 | string concatenation | expr_0, expr_3 |
| 2 | `_root` used as a value | nav_parent2, nav_parent3 |
| 2 | subscript of a repeated member that is not a numbered element the description uses | imports_params_def_array_usertype_imported, params_pass_array_usertype |
| 2 | value instance that needs the buffer in a type without slices | str_literals, str_literals2 |
| 1 | comparison of a string in Shift_JIS with a string in UTF-8 | expr_str_encodings |
| 1 | `.reverse` of a string | expr_str_ops |
| 1 | `_root` in a description whose top-level type contains itself | nav_root_recursive |
| 1 | `process` in a field whose type depends on a value | process_coerce_switch |
| 1 | a field whose type depends on a value and can be the type itself | recursive_one |
| 1 | conditional expression that is not an integer or a boolean | expr_io_ternary |
| 1 | encoding name that Kaitai Struct does not know (`ASCII\\x`) | str_encodings_escaping_enc |
| 1 | field whose type depends on a value, used in an expression | switch_integers2 |
| 1 | method `to_s` | str_encodings_escaping_to_s |
| 1 | parse instance of a nested value | expr_2 |
| 1 | string interpolation | expr_fstring_0 |
| 1 | `_parent` in the top-level type of a description, which has no parent | nav_parent_recursive |
| 1 | `_parent` member that is parsed after the field that needs it | debug_array_user_current_excluded |
| 1 | `_parent` or `_root` followed by a member that the type does not have or that cannot be passed | instance_io_user_earlier |
| 1 | the key `parent: false` on a field of a type that uses `_parent` | nav_parent_false |
| 1 | `_io.pos` in an expression of a parse instance | instance_in_sized |
| 1 | cast to `bytes` of a list whose elements are not literal bytes | expr_bytes_non_literal |
| 1 | parse instance that cannot be kept in an expression (its type depends on a value) | io_local_var |
| 1 | subscript of a repeated member with an index that is not a constant | imports_abs |

## Formats that failed before the backend, and what happened to them

These five formats used to fail before the backend. None of them failed in the front end of the compiler.

- `expr_sizeof_value_0`, `expr_sizeof_value_sized`: the backend asked the type provider for a member called `_sizeof`, which is no valid identifier; the error came from there. The other targets translate `_sizeof` before they look for a member. Both generate now.
- `imports_abs_abs`, `imports_abs_rel`: the description imports `/for_abs_imports/...`, which is a path below `$KS_PATH`. The tests keep these files in `formats/ks_path/`, a directory the survey did not give the compiler as an import path. Both generate with it.
- `imports_abs`: imports `/common/vlq_base128_le`, a file of the repository `kaitai-io/kaitai_struct_formats`, which is not part of the tests. It is found when `KSF_DIR` names a checkout of that repository. The format is then rejected by the backend like any other that uses `vlq_base128_le`: the first construct the backend does not support is a subscript of the repeated member `groups` with an index that is not a constant (its elements are parsed one by one and not kept, and finding one would parse those before it again at every use).

## Compilation and proof of the generated parsers

Every generated parser (and every imported description that came with it) was compiled with `-gnat2012 -gnata -gnatwa` and run through `gnatprove --level=1 --timeout=5`, by the same script (`scripts/survey.sh --prove`). A parser counts as compiled, or as proved, only if no message of the run names one of its files: no error, no warning, no unproved check. The proof run used the proof cache (`GNATPROVE_CACHE`): a check that an earlier run with the same switches had proved was not proved again. The weekly run of `.github/workflows/proof.yml` proves everything without the cache.

- Compiled without a message: **282 of 282**.
- Proved without a message (no unproved check, no warning): **282 of 282**.
- No parser has a message or an unproved check.

The formats that are examples (`examples/`) are proved by `scripts/check.sh prove` as well.

The 52 descriptions of our own that are compared with the Python target (`compiler/diff-formats`) were surveyed the same way (`scripts/survey.sh --prove --formats compiler/diff-formats`): all 52 generate, compile without a message and are proved without a message. `x_kept`, `x_rep_self` and `x_rep_minmax` needed more than the one second per check that the earlier runs gave the provers (each reached the time limit on one postcondition of `Parse`), and `switch_cast` did too in a run with one second; with five seconds all of them are proved. With `--read-write`, 44 of the 52 generate (`x_cycle_cut`, `x_inst_beyond`, `x_inst_rep`, `x_kept`, `x_kept_valid`, `x_kept_valid_cursor`, `x_switch_size` and `x_utf32` are rejected), and all 44 compile and are proved without a message.

## With `--read-write`

`scripts/survey.sh --read-write --prove` gives the compiler the
option that makes it generate `Write` for every type.

| Result | Formats |
|---|---|
| generated | 262 |
| rejected by the Ada backend with a clear error | 72 |
| failed before the backend | 0 |
| crashed | 0 |

All 262 parsers, with their `Write`, compile without a message (262 of 262) and are
proved without a message (262 of 262; no unproved check, no warning). Of the 282 formats that generate without
the option, 20 are rejected with it:

| Count | Reason | Formats |
|---|---|---|
| 6 | `Write` of a type whose `seq` needs a parse instance (it is not written, so what is written would not agree with the count, size or condition that was computed from it) | instance_in_repeat_expr, instance_in_repeat_until, position_in_seq, valid_fail_contents_inst, valid_fail_inst, valid_fail_repeat_inst |
| 5 | a terminator of more than one byte | str_pad_term_utf16, term_strz_utf16_v1, term_strz_utf16_v2, term_strz_utf16_v3, term_strz_utf16_v4 |
| 4 | a field whose type is an integer of different kinds, chosen by a value | non_standard, switch_integers, switch_multi_bool_ops, valid_switch |
| 3 | an opaque type whose package has no `Write` in the contract | opaque_external_type, opaque_external_type_02_parent, opaque_with_param |
| 2 | a value cut from bytes with a size and a terminator or padding | struct_pad_term, struct_pad_term_equal |

Three formats that are rejected without the option are rejected with another
message: `type_ternary_opaque` (an opaque type without `Write`),
`switch_integers2` (an integer of different kinds, chosen by a value) and
`instance_in_sized` (a `seq` that needs a parse instance, as in the table above).
The others keep the reason of the table "Rejected" above. `Write` is generated for types that contain themselves or
each other, so `cast_to_top`, `imports_circular_a` and `imports_circular_b` generate with the option.
