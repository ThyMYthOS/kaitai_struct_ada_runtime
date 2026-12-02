# error: no field of the cycle can be parsed late
#
# The late field has a `size`: its bytes would have to be cut out again when it is asked for.
meta:
  id: cycle_size
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: b
        type: b
  b:
    seq:
      - id: kind
        type: u1
      - id: a
        type: a
        size: 4
        if: kind == 1
