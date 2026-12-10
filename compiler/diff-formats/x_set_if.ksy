meta:
  id: x_set_if
  endian: le
seq:
  - id: has_a
    type: u1
  - id: a
    type: u2
    if: has_a != 0
  - id: mode
    type: u1
  - id: b
    type: u1
    if: mode == 2 and has_a == 0
  - id: c
    type: u1
