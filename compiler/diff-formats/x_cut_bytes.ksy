# bytes and strings cut with a terminator, with and without it included, and with `size` and `pad-right`: they hold
# every byte of the cut, so that they are written as they were read
meta:
  id: x_cut_bytes
  endian: le
seq:
  - id: a
    terminator: 0x7c
  - id: b
    terminator: 0x7c
    include: true
  - id: c
    type: str
    encoding: ASCII
    size: 6
    terminator: 0x7c
  - id: d
    type: str
    encoding: ASCII
    size: 6
    pad-right: 0x20
    terminator: 0x7c
  - id: e
    type: str
    encoding: ASCII
    size: 6
    pad-right: 0x7c
  - id: f
    size: 4
    terminator: 0x7c
    include: true
  - id: g
    terminator: 0x7c
    consume: false
  - id: mark
    type: u1
  - id: h
    type: str
    encoding: ASCII
    size-eos: true
    terminator: 0x7c
