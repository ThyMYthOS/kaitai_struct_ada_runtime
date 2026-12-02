meta:
  id: x_cycle_if
  endian: le
doc: |
  Two nested types that hold each other: `a` holds a `b`, which has an `a` if its `kind` is 1. The field `a` of
  `b` is the one that is parsed late. The data file nests two levels, the second has no `a`.
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: tag
        type: u1
      - id: b
        type: b
  b:
    seq:
      - id: kind
        type: u1
      - id: a
        type: a
        if: kind == 1
