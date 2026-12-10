meta:
  id: x_set_rep
  endian: le
doc: |
  A repetition next to numbers that it does not read.
seq:
  - id: a
    type: u1
  - id: n
    type: u1
  - id: items
    type: item
    repeat: expr
    repeat-expr: n
  - id: nums
    type: u2
    repeat: expr
    repeat-expr: n
  - id: b
    type: u1
types:
  item:
    seq:
      - id: p
        type: u1
      - id: q
        type: u1
