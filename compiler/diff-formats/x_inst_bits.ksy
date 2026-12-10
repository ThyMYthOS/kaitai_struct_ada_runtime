# A type with bit fields and parse instances that lies in the stream of its parent: its fields end in the middle of a
# byte, which a bit field of the parent continues, and `n`, which the fields need, and `word` lie at positions of the
# stream of the parent. `Write` writes the instances after all of the fields of the stream, so the byte that is open
# is not left before the parent has written its bit field
meta:
  id: x_inst_bits
  endian: le
seq:
  - id: first
    type: u1
  - id: h
    type: hdr
  - id: more
    type: b4
  - id: z
    type: u1
types:
  hdr:
    seq:
      - id: items
        type: u1
        repeat: expr
        repeat-expr: n
      - id: flags
        type: b4
    instances:
      n:
        pos: 0
        type: u1
      word:
        pos: 1
        type: u2
