meta:
  id: x_set_nest_if
  endian: le
doc: |
  A nested value that is there only under a condition, three levels deep, with bit fields and a terminated string in
  the innermost type (a value that is written inline may change its size).
seq:
  - id: present
    type: u1
  - id: opt
    type: outer
    if: present != 0
  - id: end
    type: u1
types:
  outer:
    seq:
      - id: tag
        type: u1
      - id: mid
        type: mid
  mid:
    seq:
      - id: lo
        type: b4
      - id: hi
        type: b4
      - id: leaf
        type: leaf
  leaf:
    seq:
      - id: n
        type: s2
      - id: name
        type: strz
        encoding: ASCII
