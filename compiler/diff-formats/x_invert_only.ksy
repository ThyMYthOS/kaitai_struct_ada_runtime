meta:
  id: x_invert_only
doc: |
  The only computation is `~`, so nothing else makes the operators of the type of the result visible in the
  generated package.
seq:
  - id: a
    type: u1
instances:
  inv:
    value: ~a
