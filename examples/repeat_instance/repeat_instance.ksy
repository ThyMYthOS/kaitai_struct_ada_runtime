meta:
  id: repeat_instance
  endian: le
doc: |
  Instances with `repeat`: a table at a position that the data give, whose entries are bytes of a size that the data
  give, or structures of that size (if there is a table at all). The count comes from the data too.
seq:
  - id: ofs
    type: u4
  - id: entry_size
    type: u4
  - id: qty
    type: u4
instances:
  entries:
    pos: ofs
    size: entry_size
    repeat: expr
    repeat-expr: qty
  records:
    pos: ofs
    type: rec
    size: entry_size
    repeat: expr
    repeat-expr: qty
    if: ofs > 0
types:
  rec:
    seq:
      - id: a
        type: u2
      - id: b
        type: u2
