# error: the window of the field `pool` is not kept: it has `if`
meta:
  id: io_window_cond
  endian: le
seq:
  - id: flag
    type: u1
  - id: pool
    type: pool
    size: 4
    if: flag != 0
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
