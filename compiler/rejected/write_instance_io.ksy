# error: so it is not written, and the bytes that only the instance reads would be missing in the output
# options: --read-write
meta:
  id: write_instance_io
  endian: le
seq:
  - id: num_entries
    type: u1
  - id: entries
    type: entry
    repeat: expr
    repeat-expr: num_entries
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
