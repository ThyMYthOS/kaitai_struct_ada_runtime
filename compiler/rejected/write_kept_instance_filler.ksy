# error: its type writes bytes that it does not read
# options: --read-write
#
# The size of `data` is a field of the parse instance `hdr`, which `Parse` keeps since the `seq` needs it. `Write` writes
# a kept instance from its value, and the type of `hdr` has a size of 4 and reads one byte of it: the three bytes that
# it does not read are written as zeros, over the bytes that another instance of the type may read at the same
# place. The instances that `Parse` does not keep are written from the bytes of the input, and cannot disagree; this
# one has no such bytes in the value, so the type is rejected instead.
meta:
  id: write_kept_instance_filler
seq:
  - id: data
    size: hdr.n
instances:
  hdr:
    pos: 0
    size: 4
    type: head
types:
  head:
    seq:
      - id: n
        type: u1
