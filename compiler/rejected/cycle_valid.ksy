# error: no field of the cycle can be parsed late
#
# The only field of the cycle with an `if` has a `valid`, which the late field cannot check: the field is not kept
# in the record, and `valid` is checked while it is parsed.
meta:
  id: cycle_valid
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
        if: kind == 1
        valid:
          expr: _.b.kind != 5
