# error: needs the parse instance `last`
# options: --read-write
#
# The size of `data` is the value of the parse instance `last`, which lies at the last byte of the stream
# (`_io.size - 1`). `Parse` keeps its value, since the `seq` needs it, but `Write` would have to write it at a position
# that it computes from the size of the stream, which `Write` does not know before the output is complete, and the
# type keeps no stream. If the instance were not written, the output would hold the bytes of `data` with a size that
# the byte at the end does not give, so the type is rejected instead.
meta:
  id: write_seq_needs_instance_eof
seq:
  - id: head
    type: u1
  - id: data
    size: last
instances:
  last:
    pos: _io.size - 1
    type: u1
