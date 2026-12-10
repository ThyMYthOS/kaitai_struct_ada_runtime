meta:
  id: x_set_nest_cut
  endian: le
doc: |
  Nested values that are cut from bytes: the size of the cut is a plain size (the value reads a fixed part of it), the other
  cut ends at a terminator (a value that contains the terminator would read back as a shorter one).
seq:
  - id: fixed
    type: part
    size: 6
  - id: cut
    type: part
    terminator: 0
    eos-error: false
  - id: after
    type: u1
types:
  part:
    seq:
      - id: a
        type: u2
      - id: b
        type: u1
