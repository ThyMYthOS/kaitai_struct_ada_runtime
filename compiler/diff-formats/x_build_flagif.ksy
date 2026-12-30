meta:
  id: x_build_flagif
  endian: be
doc: |
  An `if` that reads a flag (`b1`) and one that compares an enumeration with a label: the builder keeps both as they
  were put, and the contract of the step after them says which field comes next.
seq:
  - id: kind
    type: u1
    enum: kind
  - id: has_note
    type: b1
  - id: prio
    type: b7
  - id: note
    type: u2
    if: has_note
  - id: extra
    type: u1
    if: kind == kind::two
  - id: label
    type: strz
    encoding: ASCII
enums:
  kind:
    type: u1
    values:
      1: one
      2: two
