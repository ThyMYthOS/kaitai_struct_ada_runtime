# error: `switch-on` in a cycle
#
# A repetition whose elements depend on a value, in a cycle: the cases are not parsed late.
meta:
  id: cycle_switch_repeat
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: n
        type: u1
      - id: items
        repeat: expr
        repeat-expr: n
        type:
          switch-on: n
          cases:
            1: b
            _: b
  b:
    seq:
      - id: back
        type: a
        if: true
