meta:
  id: x_set_nest_valid
  endian: le
doc: |
  The valid of a field of the parent reads a field of a nested value, and the valid of a field of the nested value
  reads the field before it.
seq:
  - id: pair
    type: pair
  - id: hi
    type: u1
    valid:
      expr: _ >= pair.lo
types:
  pair:
    seq:
      - id: lo
        type: u1
      - id: other
        type: u1
        valid:
          min: lo
