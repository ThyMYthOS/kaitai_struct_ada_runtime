# error: it has `process` with an argument that reads a value
#
# The only field that can be parsed late has `process`, and its key is a field of the type: the late operation is
# declared apart from the type and cannot see that field.
meta:
  id: cycle_process_key
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: key
        type: u1
      - id: len
        type: u1
      - id: b
        type: b
        size: len
        process: xor(key)
        if: key != 0
  b:
    seq:
      - id: back
        type: a
