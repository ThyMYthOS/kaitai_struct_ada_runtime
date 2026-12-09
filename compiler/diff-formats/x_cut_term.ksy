# a user type cut out with a `terminator` that reads fewer bytes than the cut holds: the terminator consumed,
# included and not consumed; the bytes of the cut that the type does not read are written again
meta:
  id: x_cut_term
  endian: le
seq:
  - id: a
    type: one
    terminator: 0x7c
  - id: b
    type: one
    terminator: 0x7c
    include: true
  - id: c
    type: one
    terminator: 0x7c
    consume: false
  - id: mark
    type: u1
  - id: d
    type: two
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
        type: u1
      - id: w
        type: u1
