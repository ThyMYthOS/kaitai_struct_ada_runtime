meta:
  id: x_build_nestopt
  endian: le
doc: |
  A nested value with a conditional field of its own, and a condition in the parent that reads a value of the parent:
  the rebuild must ask the nested value, not the parent, whether the field is there.
seq:
  - id: flag
    type: u1
  - id: inner
    type: inner_t
  - id: late
    type: u2
    if: flag == 7
types:
  inner_t:
    seq:
      - id: has_opt
        type: u1
      - id: opt
        type: u2
        if: has_opt != 0
      - id: tail
        type: u1
