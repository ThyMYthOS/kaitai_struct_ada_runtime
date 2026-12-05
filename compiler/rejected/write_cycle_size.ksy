# error: whose type is cut from bytes (`size`, `terminator` or `process`), where the types contain each other or contain themselves
# options: --read-write
#
# `a` holds a `b` that is cut out of the stream with `size`, and `b` holds an `a` late. Parsing the field is fine, since
# `Parse` cuts the substream out. `Write` of `a` would have to write the nested value into a substream of the size that
# the field has, with the value of `b` that is written in the package Deferred.
meta:
  id: write_cycle_size
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: len
        type: u1
      - id: b
        type: b
        size: len
  b:
    seq:
      - id: kind
        type: u1
      - id: a
        type: a
        if: kind == 1
