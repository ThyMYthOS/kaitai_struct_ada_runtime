# error: where the pass that writes such instances does not reach it
# options: --read-write
#
# `body` reads `_root._io` in a type under the top-level type. `Write` of the top-level type writes such an instance in
# a pass over all the values, which does not go into the elements of a repeated parse instance: the entries are
# values that the pass does not reach, so `body` would not be written, and the description is rejected.
meta:
  id: write_root_io_repeated_instance
  endian: le
seq:
  - id: num_entries
    type: u1
  - id: ofs_entries
    type: u1
instances:
  entries:
    pos: ofs_entries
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
