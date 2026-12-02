meta:
  id: circular_b
  title: Descriptions that import each other
  endian: le
  imports:
    - ../circular_a/circular_a
doc: |
  The other description of `circular_a`, see there. The field `back_ref` is not kept: it is parsed by
  `Circular_B.Deferred.Back_Ref` when it is asked for.
seq:
  - id: initial
    type: u1
  - id: back_ref
    type: circular_a
    if: initial == 0x41
    doc: The next `circular_a`, if `initial` is `A`
