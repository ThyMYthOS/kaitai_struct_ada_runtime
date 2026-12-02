# error: `_root` in a description whose top-level type
#
# The top-level type is part of a cycle, so a nested value would need the `_root` of the outermost value, which
# it does not know.
meta:
  id: cycle_root
seq:
  - id: x
    type: u1
  - id: a
    type: a
types:
  a:
    seq:
      - id: y
        type: u1
        if: _root.x == 1
      - id: back
        type: cycle_root
        if: y == 1
