# Write of parse instances that read less than their window and overlap: the value of an instance whose type has a
# `size` reads its first bytes only, so the bytes of the rest of the window are not in the value; instances whose
# windows overlap each other (a second instance of the same bytes, one that starts inside the window of the other,
# the elements of two repetitions that are shifted against each other) must give the same values after parse, write
# and parse again, whatever bytes lie in the rest of the windows
meta:
  id: x_inst_clash
  endian: le
seq:
  - id: count
    type: u1
  - id: pos_a
    type: u1
  - id: pos_b
    type: u1
  - id: pos_c
    type: u1
  - id: body
    size: 20
instances:
  two_first:
    pos: pos_a
    size: 4
    type: two
  one_wide:
    pos: pos_a
    size: 4
    type: one
  late_first:
    pos: pos_b
    size: 4
    type: late
  one_after:
    pos: pos_b + 1
    size: 4
    type: one
  victims:
    pos: pos_c + 1
    size: 3
    type: one
    repeat: expr
    repeat-expr: count
  aggressors:
    pos: pos_c
    size: 3
    type: one
    repeat: expr
    repeat-expr: count
  probe:
    pos: pos_a + 1
    type: u2
types:
  one:
    seq:
      - id: x
        type: u1
  two:
    seq:
      - id: x
        type: u2
  late:
    seq:
      - id: pad
        type: u2
      - id: x
        type: u1
