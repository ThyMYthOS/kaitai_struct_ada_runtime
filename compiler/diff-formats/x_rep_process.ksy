# `process` on repeated fields: bytes and a structure, a key that is a number or comes from the data, a rotation, `eos`,
# an `if`, and the number of elements in a later expression
meta:
  id: x_rep_process
  endian: le
seq:
  - id: qty
    type: u1
  - id: bufs
    size: 3
    process: xor(0x5a)
    repeat: expr
    repeat-expr: qty
  - id: keyed
    size: 2
    process: xor(qty)
    repeat: expr
    repeat-expr: 2
  - id: blocks
    size: 4
    process: xor(0x9e)
    type: block
    repeat: expr
    repeat-expr: 2
  - id: late
    size: 2
    process: rol(3)
    type: block2
    repeat: expr
    repeat-expr: 2
    if: bufs.size > 1
  - id: tail
    size: 2
    process: ror(1)
    repeat: eos
instances:
  num_bufs:
    value: bufs.size
types:
  block:
    seq:
      - id: a
        type: u2
      - id: b
        type: u1
        valid:
          max: 250
  block2:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
