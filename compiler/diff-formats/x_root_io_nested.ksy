meta:
  id: x_root_io_nested
  endian: le
doc: |
  Parse instances of a nested type that read from the stream of the top-level value (`io: _root._io`): bytes, a
  number, a user type and a repetition, and the size of that stream in a nested type.
seq:
  - id: num_entries
    type: u1
  - id: entries
    type: entry
    repeat: expr
    repeat-expr: num_entries
  - id: tail
    type: tail_info
types:
  entry:
    seq:
      - id: ofs
        type: u1
      - id: len
        type: u1
    instances:
      body:
        io: _root._io
        pos: ofs
        size: len
      first:
        io: _root._io
        pos: ofs
        type: u1
        if: len > 0
      pair:
        io: _root._io
        pos: ofs
        type: pair
        if: len >= 2
      words:
        io: _root._io
        pos: ofs
        type: pair
        repeat: expr
        repeat-expr: len / 2
  pair:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
  tail_info:
    seq:
      - id: skip
        type: u1
      - id: rest
        size: _root._io.size - _root.num_entries * 2 - 2
    instances:
      left:
        value: _root._io.size - skip
