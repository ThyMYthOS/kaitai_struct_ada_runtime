# error: it reads the window of a field (`io`) where the pass that writes such instances does not reach it
# options: --read-write
#
# `byte` reads the window of the field `pool` of the root. Its type is that of the elements of a repeated parse
# instance, which the pass that writes such instances (`Write_Root_Instances`) does not go into.
meta:
  id: write_window_io_repeated_instance
  endian: le
seq:
  - id: num_rows
    type: u1
  - id: pool
    size: 4
    type: pool
instances:
  rows:
    pos: 5
    type: row
    repeat: expr
    repeat-expr: num_rows
types:
  row:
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
