# error: an `io` of a field of `_parent`: the window is kept in the type that has the field, and this one cannot reach its parent
meta:
  id: io_parent_window
  endian: le
seq:
  - id: pool
    type: pool
    size: 4
  - id: item
    type: item
types:
  item:
    seq:
      - id: at
        type: u1
    instances:
      byte:
        io: _parent.pool._io
        pos: at
        type: u1
  pool:
    seq:
      - id: data
        size-eos: true
