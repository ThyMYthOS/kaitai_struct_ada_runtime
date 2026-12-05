# error: an `io` that is not `_root._io`, `X._io` or `_root.X._io` of a field `X`
meta:
  id: io_window_element
  endian: le
seq:
  - id: pools
    type: pool
    size: 2
    repeat: expr
    repeat-expr: 2
instances:
  byte:
    io: pools[0]._io
    pos: 0
    type: u1
types:
  pool:
    seq:
      - id: data
        size-eos: true
