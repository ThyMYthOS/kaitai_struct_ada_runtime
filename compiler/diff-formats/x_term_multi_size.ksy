# Strings with a size and a terminator of more than one byte (`strz` in UTF-16 or UTF-32): with `include`, with
# `pad-right` that is stripped before the terminator is looked for and with `pad-right` that is the last byte of the
# terminator (and then is not stripped), a size that is a field, a size that is as long as the terminator, and
# elements of a repetition; the window can be full, or end inside the terminator, or have no terminator
meta:
  id: x_term_multi_size
  endian: le
  encoding: UTF-16LE
seq:
  - id: len
    type: u1
  - id: plain
    type: strz
    size: 10
  - id: incl
    type: strz
    size: 10
    include: true
  - id: pad
    type: strz
    size: 9
    pad-right: 0x2b
  - id: pad_zero
    type: strz
    size: 10
    pad-right: 0
  - id: pad_incl
    type: strz
    size: 10
    include: true
    pad-right: 0x2b
  - id: counted
    type: strz
    size: len
  - id: counted_pad
    type: strz
    size: len
    pad-right: 0x2b
  - id: narrow
    type: strz
    size: 2
  - id: wide
    type: strz
    size: 12
    encoding: UTF-32LE
  - id: wide_pad
    type: strz
    size: 10
    encoding: UTF-32LE
    pad-right: 0x2b
  - id: pair
    type: strz
    size: 6
    repeat: expr
    repeat-expr: 2
  - id: pair_pad
    type: strz
    size: 6
    pad-right: 0x2b
    repeat: expr
    repeat-expr: 2
