meta:
  id: x_write_cycle
  endian: le
doc: |
  Types that contain themselves and each other, for `--read-write`: `a` holds a repetition of `b`, `b` holds a `c`
  if its `kind` is 1, `c` holds an `a` if its `val` is not 0 (a cycle of three types), and `a` holds an `a` again
  after its items if its `tag` is not 0. The data file nests three levels with one following `a`, so that `Write`
  goes through every kind of late field; the inputs of the tests reach depth 0, `Max_Depth` and one beyond.
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: tag
        type: u1
      - id: n
        type: u1
      - id: items
        type: b
        repeat: expr
        repeat-expr: n
      - id: next
        type: a
        if: tag != 0
  b:
    seq:
      - id: kind
        type: u1
      - id: c
        type: c
        if: kind == 1
  c:
    seq:
      - id: val
        type: u1
      - id: again
        type: a
        if: val != 0
