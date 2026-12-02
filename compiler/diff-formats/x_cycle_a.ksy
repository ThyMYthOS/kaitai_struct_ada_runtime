meta:
  id: x_cycle_a
  endian: le
  imports:
    - x_cycle_b
doc: |
  Two descriptions that import each other and contain each other's types (imports_circular_a and _b of the Kaitai
  Struct tests). The field `back_ref` of `x_cycle_b` is parsed late.
seq:
  - id: code
    type: u1
  - id: two
    type: x_cycle_b
