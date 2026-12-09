# a user type cut from the bytes of a field with a size, shortened at a terminator or stripped of padding, where
# the type reads fewer bytes than the cut holds
meta:
  id: x_cut_size
  endian: le
seq:
  - id: pad
    type: one
    size: 6
    pad-right: 0x20
  - id: term
    type: one
    size: 6
    terminator: 0x7c
  - id: both
    type: one
    size: 6
    terminator: 0x7c
    pad-right: 0x2b
  - id: incl
    type: one
    size: 6
    terminator: 0x7c
    include: true
  - id: same
    type: one
    size: 6
    terminator: 0x7c
    pad-right: 0x7c
  - id: blk1
    type: block1
    size: 8
  - id: blk2
    type: block2
    size: 8
  - id: blk3
    type: block3
    size: 8
  - id: n
    type: u1
  - id: var
    type: one
    size: n
    terminator: 0
    pad-right: 0x2a
types:
  block1:
    seq:
      - id: eos
        type: one
        size-eos: true
        pad-right: 0x20
  block2:
    seq:
      - id: eos
        type: one
        size-eos: true
        terminator: 0x7c
  block3:
    seq:
      - id: eos
        type: one
        size-eos: true
        terminator: 0x7c
        pad-right: 0x2b
  one:
    seq:
      - id: v
        type: u1
