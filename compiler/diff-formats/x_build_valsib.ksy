meta:
  id: x_build_valsib
  endian: le
doc: |
  A nested value whose `valid` reads a sibling field: the builder cannot state the condition of `hi` without the
  value of `lo`, and says so by not offering a builder for the type.
seq:
  - id: head
    type: u1
  - id: range
    type: range_t
types:
  range_t:
    seq:
      - id: lo
        type: u1
      - id: hi
        type: u1
        valid:
          expr: _ >= lo
