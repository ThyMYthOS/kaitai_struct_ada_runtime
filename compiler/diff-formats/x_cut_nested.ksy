# types that are written inside a cut: a type with a string that ends at the end of its stream if its terminator is
# missing, and a type with a `size-eos` field, both cut at a terminator and from a repetition
meta:
  id: x_cut_nested
  endian: le
seq:
  - id: count
    type: u1
  - id: items
    type: item
    terminator: 0x7c
    repeat: expr
    repeat-expr: count
  - id: last
    type: item
    terminator: 0x7c
    include: true
  - id: mark
    type: u1
types:
  item:
    seq:
      - id: name
        type: str
        encoding: ASCII
        terminator: 0x21
        eos-error: false
      - id: more
        type: tailed
        size-eos: true
        if: not _io.eof
  tailed:
    seq:
      - id: first
        type: u1
