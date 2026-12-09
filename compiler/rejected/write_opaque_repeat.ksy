# error: `hello_world` where it is a case of a `switch-on` or an element of a repetition
# options: --read-write
#
# `Write` writes an opaque type from the bytes that `Parse` parsed it from, which `Parse` keeps for a field of its
# own. The elements of a repetition are parsed again to be written, and nothing tells where one of them lay.
meta:
  id: write_opaque_repeat
  endian: le
  ks-opaque-types: true
seq:
  - id: count
    type: u1
  - id: items
    type: hello_world
    repeat: expr
    repeat-expr: count
