meta:
  id: x_build_term
  endian: le
doc: |
  Bytes and strings with a terminator, with padding and with both, inside a size and without one: the builder gives
  the value, not the terminator or the padding.
seq:
  - id: head
    type: u1
  - id: s_term
    type: strz
    encoding: ASCII
  - id: b_term
    terminator: 0x7c
  - id: padded
    size: 6
    pad-right: 0x2e
  - id: term_in_size
    type: str
    size: 6
    terminator: 0
    encoding: ASCII
  - id: both
    size: 6
    terminator: 0x40
    pad-right: 0x2b
  - id: kept
    terminator: 0x23
    include: true
  - id: left
    terminator: 0x24
    consume: false
  - id: tail
    type: u1
