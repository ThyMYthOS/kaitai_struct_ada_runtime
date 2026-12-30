meta:
  id: x_root_io_reach
  endian: le
doc: |
  The ways by which `Write` reaches a parse instance that reads `_root._io`: its type is the type of a field in a
  window (`size`), of a case of a `switch-on`, of an element of a repetition, of a parse instance of the stream of the
  type that `Parse` does not keep, and of an instance that reads `_root._io` itself. The data of the last entries
  lies behind everything that the `seq` reads.
seq:
  - id: kind
    type: u1
  - id: boxed
    size: 2
    type: entry
  - id: chosen
    type:
      switch-on: kind
      cases:
        1: entry
        _: plain
  - id: num_listed
    type: u1
  - id: listed
    type: entry
    repeat: expr
    repeat-expr: num_listed
  - id: ofs_table
    type: u1
instances:
  table:
    pos: ofs_table
    type: table_type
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
  plain:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
  table_type:
    seq:
      - id: first
        type: entry
      - id: ofs_more
        type: u1
    instances:
      more:
        io: _root._io
        pos: ofs_more
        type: entry
