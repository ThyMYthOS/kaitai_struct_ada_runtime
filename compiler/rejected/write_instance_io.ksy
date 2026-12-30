# error: so it is not written, and the bytes that only the instance reads would be missing in the output
# options: --read-write
#
# `inside` reads the window of the field `box` (`io: box._io`), which is not the stream of its type and not the stream
# of the top-level value: `Write` does not write such an instance. (One that reads `_root._io` is written:
# `compiler/diff-formats/x_root_io_nested.ksy`.)
meta:
  id: write_instance_io
  endian: le
seq:
  - id: ofs
    type: u1
  - id: box
    size: 8
    type: boxed
instances:
  inside:
    io: box._io
    pos: ofs
    type: u1
types:
  boxed:
    seq:
      - id: first
        type: u1
