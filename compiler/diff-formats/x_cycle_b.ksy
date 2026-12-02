meta:
  id: x_cycle_b
  endian: le
  imports:
    - x_cycle_a
doc: |
  The other description of x_cycle_a.
seq:
  - id: initial
    type: u1
  - id: back_ref
    type: x_cycle_a
    if: initial == 0x41
