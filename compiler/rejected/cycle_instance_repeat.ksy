# error: it is a parse instance
#
# An instance is never parsed late: a cycle that only an instance (here with `repeat`)
# could open is rejected.
meta:
  id: cycle_instance_repeat
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: k
        type: u1
      - id: b
        type: b
  b:
    seq:
      - id: x
        type: u1
      - id: back
        type: a
        if: x == 1
    instances:
      many:
        pos: 0
        type: a
        repeat: expr
        repeat-expr: 2
