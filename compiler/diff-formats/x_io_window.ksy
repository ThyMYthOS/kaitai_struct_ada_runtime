# io of a parse instance: the window of a field of the root, from a type that is parsed before it, over two levels;
# the window of an own field; a window that is empty, and ones that end inside a value
meta:
  id: x_io_window
  endian: le
seq:
  - id: rows
    type: row
    repeat: expr
    repeat-expr: 2
  - id: pool
    type: pool
    size: 7
  - id: gap
    type: pool
    size: 0
  - id: tail
    type: pool
    size-eos: true
instances:
  # the own field
  own_word:
    io: pool._io
    pos: 5
    type: u2
  # the field of the root, from the root itself
  root_first:
    io: _root.tail._io
    pos: 0
    type: u1
types:
  row:
    seq:
      - id: ofs
        type: u1
      - id: inner
        type: leaf
      - id: blob
        type: pool
        size: 1
    instances:
      blob_byte:
        io: blob._io
        pos: 0
        type: u1
      via_row:
        io: _root.pool._io
        pos: ofs
        type: u1
  leaf:
    seq:
      - id: at
        type: u1
    instances:
      byte:
        io: _root.pool._io
        pos: at
        type: u1
      text:
        io: _root.pool._io
        pos: at
        type: strz
        encoding: ASCII
      word:
        io: _root.tail._io
        pos: at
        type: u2
      none:
        io: _root.gap._io
        pos: 0
        size: 0
  pool:
    seq:
      - id: data
        size-eos: true
