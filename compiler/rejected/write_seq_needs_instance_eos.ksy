# error: needs the parse instance `len`
# options: --read-write
#
# `rest` has no `size`: it is the rest of the stream, a stream of its own that begins where the field begins, so the
# position of `len` is counted from there. `Parse` keeps `len`, since the `seq` needs it as a size. `Write` writes `rest`
# into the writer of its parent, which does not know where the stream of `rest` ends (a writer over the rest would make
# the output as long as the target), so it cannot write `len` at a position counted from the start of the field, and the
# type is rejected instead of written without it.
meta:
  id: write_seq_needs_instance_eos
seq:
  - id: head
    type: u1
  - id: rest
    type: tail
    size-eos: true
types:
  tail:
    seq:
      - id: data
        size: len
    instances:
      len:
        pos: 0
        type: u1
