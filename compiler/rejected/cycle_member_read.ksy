# error: no field of the cycle can be parsed late
#
# The only field of the cycle with an `if` is read by an expression (`a.b.kind`), so it has to be kept.
meta:
  id: cycle_member_read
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
      - id: extra
        type: u1
        if: kind == 1 and a.b.kind == 2
