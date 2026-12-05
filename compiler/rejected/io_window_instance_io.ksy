# error: `io` of `inner`, which is not a field of the type
meta:
  id: io_window_instance_io
  endian: le
seq:
  - id: pool
    type: pool
    size: 4
instances:
  inner:
    pos: 0
    type: pool
    size: 2
  byte:
    io: inner._io
    pos: 0
    type: u1
types:
  pool:
    seq:
      - id: data
        size-eos: true
