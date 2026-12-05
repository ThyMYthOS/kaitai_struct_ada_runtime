# error: whose type depends on a value, where the types contain each other or contain themselves
# options: --read-write
#
# `holder` is not part of the cycle of `a` and `b`, but its field has a type that is chosen by a value, and one of the
# cases is `a`, whose `Write` is made in the package Deferred. A switch of types would need a `Write` for each case.
meta:
  id: write_cycle_switch
seq:
  - id: holder
    type: holder
types:
  holder:
    seq:
      - id: kind
        type: u1
      - id: item
        type:
          switch-on: kind
          cases:
            0: a
            1: c
  c:
    seq:
      - id: x
        type: u1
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
