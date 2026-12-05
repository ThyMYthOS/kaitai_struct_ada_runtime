# error: the window of the field `pool` is not kept: it is cut at a terminator or padding
meta:
  id: io_window_terminated
  endian: le
seq:
  - id: pool
    type: pool
    size: 8
    terminator: 0
  - id: item
    type: item
types:
  item:
    seq:
      - id: at
        type: u1
    instances:
      byte:
        io: _root.pool._io
        pos: at
        type: u1
  pool:
    seq:
      - id: data
        size-eos: true
