# error: `--read-write` for the opaque type `hello_world` where it is a case of a `switch-on`
# options: --read-write
#
# `Write` writes an opaque type from the bytes that `Parse` parsed it from, which `Parse` keeps for a field of its
# own, not for a case of a `switch-on`.
meta:
  id: write_opaque_switch
  endian: le
  ks-opaque-types: true
seq:
  - id: kind
    type: u1
  - id: body
    type:
      switch-on: kind
      cases:
        1: hello_world
        2: other
types:
  other:
    seq:
      - id: x
        type: u1
