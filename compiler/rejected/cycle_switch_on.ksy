# error: `switch-on` in a cycle
#
# A field whose type depends on a value cannot be the one that is parsed late: its record holds one of several
# types, and the late operation would have to be generated for each. The cycle is `a` -> `b` (through the
# switch) -> `a`.
meta:
  id: cycle_switch_on
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: kind
        type: u1
      - id: item
        type:
          switch-on: kind
          cases:
            1: b
            2: c
  b:
    seq:
      - id: back
        type: a
        if: true
  c:
    seq:
      - id: x
        type: u1
