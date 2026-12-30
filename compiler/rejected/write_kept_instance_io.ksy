# error: it reads the stream of the top-level value (`io: _root._io`) where the pass that writes such instances does not reach it
# options: --read-write
#
# The size of `data` is the value of the parse instance `len`, which `Parse` keeps since the `seq` needs it. It is read
# from the stream `_root._io` (the whole input) in a type under the top-level type, which `Write` does not write
# instances into: an instance with an `io` is not written, and if it were left out, the output would hold the bytes of
# `data` with a size that no byte gives, so the type is rejected instead. (In the top-level type `_root._io` is the
# stream of the type, and the instance is written: `root_top` of `compiler/diff-formats/x_kept.ksy`.)
meta:
  id: write_kept_instance_io
  endian: le
seq:
  - id: head
    type: u1
  - id: body
    type: body_type
types:
  body_type:
    seq:
      - id: data
        size: len
    instances:
      len:
        io: _root._io
        pos: 0
        type: u1
