# a user type cut at the terminator 0 that reads fewer bytes than the cut holds, once, in a repetition of a number of
# elements and in a repetition until a condition: the bytes of the cut that are not read are not zeros in the output
meta:
  id: x_cut_zero
  endian: le
seq:
  - id: a
    type: one
    terminator: 0
  - id: count
    type: u1
  - id: items
    type: one
    terminator: 0
    repeat: expr
    repeat-expr: count
  - id: more
    type: one
    terminator: 0
    include: true
    repeat: until
    repeat-until: _.v == 0x21
  - id: tail
    type: u1
types:
  one:
    seq:
      - id: v
        type: u1
