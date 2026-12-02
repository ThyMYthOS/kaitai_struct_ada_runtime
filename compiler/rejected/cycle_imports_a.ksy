# error: no field of the cycle can be parsed late
#
# Two descriptions that import each other, and no use in the cycle can be parsed when it is asked for: neither
# field has an `if`, and neither is a repetition. The description cycle_imports_b has the same text and the same
# error.
meta:
  id: cycle_imports_a
  imports:
    - cycle_imports_b
seq:
  - id: code
    type: u1
  - id: two
    type: cycle_imports_b
