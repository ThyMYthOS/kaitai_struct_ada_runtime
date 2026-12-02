# error: no field of the cycle can be parsed late
#
# The other description of cycle_imports_a, see there.
meta:
  id: cycle_imports_b
  imports:
    - cycle_imports_a
seq:
  - id: initial
    type: u1
  - id: back
    type: cycle_imports_a
