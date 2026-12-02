meta:
  id: repeat_switch
  endian: le
doc: |
  Repeated fields whose elements are of a type that depends on a value: `items` has one of two types (or bytes, for a
  code that no case names) by the code in `kinds` with the same number, and `extras` has the type `small` or nothing
  at all, by `mode`.
seq:
  - id: num_items
    type: u4
  - id: kinds
    type: u1
    repeat: expr
    repeat-expr: num_items
  - id: items
    size: 3
    repeat: expr
    repeat-expr: num_items
    type:
      switch-on: kinds[_index]
      cases:
        1: small
        2: big
  - id: mode
    type: u1
  - id: num_extras
    type: u4
  - id: extras
    repeat: expr
    repeat-expr: num_extras
    type:
      switch-on: mode
      cases:
        1: small
        _: nothing
types:
  small:
    seq:
      - id: a
        type: u1
      - id: b
        type: u2
  big:
    seq:
      - id: v
        type: u2
      - id: rest
        size-eos: true
  nothing:
    seq: []
