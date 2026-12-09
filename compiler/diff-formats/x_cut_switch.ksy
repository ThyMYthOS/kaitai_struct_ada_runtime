# a field cut at a terminator whose type is chosen by a value
meta:
  id: x_cut_switch
  endian: le
seq:
  - id: kind
    type: u1
  - id: body
    type:
      switch-on: kind
      cases:
        1: one
        2: two
    terminator: 0x7c
  - id: tail
    type: u1
types:
  one:
    seq:
      - id: v
        type: u1
  two:
    seq:
      - id: v
        type: u2
