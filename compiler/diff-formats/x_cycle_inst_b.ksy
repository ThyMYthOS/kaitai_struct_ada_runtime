meta:
  id: x_cycle_inst_b
  endian: le
  imports:
    - x_cycle_inst_a
doc: |
  The other description of x_cycle_inst_a.
seq:
  - id: k
    type: u1
  - id: back
    type: x_cycle_inst_a
