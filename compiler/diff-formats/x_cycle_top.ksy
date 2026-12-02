meta:
  id: x_cycle_top
  endian: le
doc: |
  The top-level type is in the cycle: `a`, a nested type, has a field of the type of the description. That field
  is parsed late, in a package that comes after the top-level type.
seq:
  - id: tag
    type: u1
  - id: a
    type: a
types:
  a:
    seq:
      - id: kind
        type: u1
      - id: back
        type: x_cycle_top
        if: kind == 1
