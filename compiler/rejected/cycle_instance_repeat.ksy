# error: it is a parse instance with `repeat`
#
# An instance without `repeat` that closes a cycle is parsed late (see `x_cycle_inst`). One with `repeat` has a cursor
# over its elements, which is declared with the type: a cycle that only such an instance could open is rejected.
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
