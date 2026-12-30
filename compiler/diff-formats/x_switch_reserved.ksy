meta:
  id: x_switch_reserved
  endian: le
doc: |
  A `switch-on` whose cases are types that are named as reserved words of Ada: the component of the variant cannot
  have the name of the type.
seq:
  - id: kind
    type: u1
  - id: item
    type:
      switch-on: kind
      cases:
        1: entry
        2: record
        _: others
types:
  entry:
    seq:
      - id: a
        type: u1
  record:
    seq:
      - id: b
        type: u2
  others:
    seq:
      - id: c
        size: 2
