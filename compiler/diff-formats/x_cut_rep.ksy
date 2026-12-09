# elements of a repetition that are cut from bytes with a size and a terminator or padding, where the type reads fewer
# bytes than the cut holds
meta:
  id: x_cut_rep
  endian: le
seq:
  - id: count
    type: u1
  - id: items
    type: one
    size: 4
    terminator: 0x7c
    repeat: expr
    repeat-expr: count
  - id: padded
    type: one
    size: 3
    pad-right: 0x20
    repeat: eos
types:
  one:
    seq:
      - id: v
        type: u1
