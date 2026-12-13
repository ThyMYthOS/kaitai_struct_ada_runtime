meta:
  id: x_root_io_imported
  endian: le
doc: |
  A parse instance of the top-level type that reads from `_root._io`. `compiler/rejected/root_io_imported.ksy` imports
  this description, where the stream of the top-level value is the one of a field.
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
