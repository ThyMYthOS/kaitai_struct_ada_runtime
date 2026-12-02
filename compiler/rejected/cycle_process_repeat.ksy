# error: its elements are cut out of the stream
#
# The repetition that would be parsed late has `process`: the bytes of each element
# would have to be cut out and processed again.
meta:
  id: cycle_process_repeat
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: n
        type: u1
      - id: bs
        type: b
        repeat: expr
        repeat-expr: n
        size: 2
        process: xor(5)
  b:
    seq:
      - id: k
        type: u1
      - id: back
        type: a
        if: k == 1
