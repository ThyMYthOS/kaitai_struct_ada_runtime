meta:
  id: x_cycle_bits
  endian: le
doc: |
  Nested types that hold each other, where the type that is parsed late starts with bit fields: `a` is entered at
  a byte boundary from the top-level type, and from the late field of `b`, which does not know where the stream is
  then. The data file has two `a`.
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: hi
        type: b4
      - id: lo
        type: b4
      - id: b
        type: b
  b:
    seq:
      - id: kind
        type: u1
      - id: a
        type: a
        if: kind == 1
