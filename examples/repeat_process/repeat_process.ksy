meta:
  id: repeat_process
  endian: le
doc: |
  `process` on repeated fields: `bufs` are bytes and `blocks` structures that are taken from the bytes with the
  processing undone. The key of `bufs` is a field.
seq:
  - id: qty
    type: u4
  - id: key
    type: u1
  - id: bufs
    size: 3
    process: xor(key)
    repeat: expr
    repeat-expr: qty
  - id: blocks
    size: 2
    process: ror(1)
    type: block
    repeat: expr
    repeat-expr: 2
types:
  block:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
