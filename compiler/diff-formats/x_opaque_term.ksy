# an opaque type cut out with a `terminator` (consumed, included, not consumed), as the elements of a repetition and
# with `size-eos`, written again from all the bytes of the cut. The type reads one byte; the bytes of the cut that it
# does not read are written as they were in the input (the Python target writes zeros for them, see
# KNOWN_WRITE_DIFFERENCES in scripts/diff-python.sh)
meta:
  id: x_opaque_term
  endian: le
  ks-opaque-types: true
seq:
  - id: first
    type: hello_world
    terminator: 0x7c
  - id: second
    type: hello_world
    terminator: 0x7c
    include: true
  - id: third
    type: hello_world
    terminator: 0x7c
    consume: false
  - id: mark
    type: u1
  - id: count
    type: u1
  - id: items
    type: hello_world
    terminator: 0x7c
    repeat: expr
    repeat-expr: count
  - id: rest
    type: hello_world
    size-eos: true
