# error: `_io` in an expression of a parse instance that has an `io` of a field
meta:
  id: io_window_io_in_expr
  endian: le
seq:
  - id: pool
    type: pool
    size: 4
instances:
  last:
    io: pool._io
    pos: _io.size - 1
    type: u1
types:
  pool:
    seq:
      - id: data
        size-eos: true
