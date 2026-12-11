meta:
  id: x_build_rep
  endian: le
doc: |
  A count and that many nested values, each with a string whose size it holds itself, then a field that keeps the
  repeated values apart from what follows. The builder counts the elements that were put.
seq:
  - id: num_items
    type: u4
  - id: items
    type: item
    repeat: expr
    repeat-expr: num_items
  - id: tail
    type: u1
types:
  item:
    seq:
      - id: len
        type: u1
      - id: name
        type: str
        size: len
        encoding: ASCII
      - id: v
        type: u1
