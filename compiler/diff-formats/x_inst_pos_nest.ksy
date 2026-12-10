meta:
  id: x_inst_pos_nest
  endian: le
doc: |
  A parse instance that the `seq` needs, whose position depends on `_io.pos`, in a nested type: in the elements of a
  repetition, where it is first needed by the `size` of a field of each element, and in a field with a `size`, where
  the position counts from the start of the window. `Parse` keeps the position of each value (`Blen_At`), and `Write`
  parses the elements again to write them. The instance lies inside the field that needs it, and in the element that
  follows.
seq:
  - id: n
    type: u1
  - id: items
    type: item
    repeat: expr
    repeat-expr: n
  - id: boxed
    type: item
    size: 6
types:
  item:
    seq:
      - id: tag
        type: u1
      - id: body
        size: blen
      - id: tail
        type: u1
    instances:
      blen:
        pos: _io.pos + 1
        type: u1
