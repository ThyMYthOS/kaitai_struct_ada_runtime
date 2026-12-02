meta:
  id: circular_a
  title: Descriptions that import each other
  endian: le
  imports:
    - ../circular_b/circular_b
doc: |
  `circular_a` and `circular_b` import each other, and a `circular_a` holds a `circular_b`, which holds a
  `circular_a` again if its `initial` is `A`. A library package cannot use one that uses it, so the compiler does not
  declare the field `back_ref` of `circular_b` in its package: `Circular_B.Deferred.Back_Ref`, a child package of
  `circular_b` that comes after both, parses it when it is asked for. See "Types that contain each other" in
  docs/codegen.md. The two descriptions are two examples, each with the files of its own description.
seq:
  - id: code
    type: u1
  - id: two
    type: circular_b
