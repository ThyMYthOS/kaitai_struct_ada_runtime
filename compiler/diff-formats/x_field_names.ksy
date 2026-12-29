meta:
  id: x_field_names
  endian: le
doc: |
  Members whose names meet the names that the generated code derives from other members, and members that have
  the name such a member is given instead: `x_raw` beside `x` with `process` becomes `X_Raw_Field`, which is
  the name of the member `x_raw_field`, so it is `X_Raw_Field_2`. The same for `y_bits` and `y_bits_field`.
seq:
  - id: num
    type: u1
  - id: x
    size: 2
    type: sub
    process: xor(0x55)
    if: num > 0
  - id: x_raw
    type: u2
    if: num > 1
  - id: y
    type: b4
  - id: y_bits
    type: b4
  - id: z
    type: u1
    repeat: expr
    repeat-expr: num
  - id: z_count
    type: u1
  - id: z_first
    type: u1
  - id: w
    type:
      switch-on: num
      cases:
        1: sub
        _: sub2
  - id: w_case
    type: u1
  - id: w_kind
    type: u1
  - id: w_is_sub
    type: u1
  - id: w_as_sub2
    type: u1
  - id: x_raw_field
    type: u1
  - id: y_bits_field
    type: u1
  - id: has_x
    type: u1
  - id: set_z_count
    type: u1
types:
  sub2:
    seq:
      - id: b
        type: u2
  sub:
    seq:
      - id: a
        type: u2
