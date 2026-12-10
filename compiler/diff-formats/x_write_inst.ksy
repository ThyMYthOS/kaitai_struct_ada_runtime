# Write of parse instances in the stream of their type: after the seq, at their position; zeros in the gap
# between the end of the seq and a position beyond it; a value that overlaps the seq (the header read again)
# or another instance; the stream size as a position; an instance with an `if`; instances of the elements of
# a repetition and of a field with a size (the position counts in the stream of the field)
meta:
  id: x_write_inst
  endian: le
seq:
  - id: count
    type: u1
  - id: head_len
    type: u1
  - id: tail_ofs
    type: u2
  - id: items
    type: item
    repeat: expr
    repeat-expr: count
  - id: boxed
    type: box
    size: 8
instances:
  tail:
    pos: tail_ofs
    type: u4
  tag:
    pos: 0
    size: head_len
  again:
    pos: tail_ofs + 2
    type: u2
  last_byte:
    pos: _io.size - 1
    type: u1
  name:
    pos: tail_ofs + 4
    type: str
    size: 3
    encoding: ASCII
  second_item:
    pos: 1
    type: u1
    if: count > 1
types:
  item:
    seq:
      - id: ofs
        type: u1
    instances:
      word:
        pos: ofs
        type: u2
  box:
    seq:
      - id: a
        type: u1
    instances:
      inner:
        pos: 4
        type: u2
      sub:
        pos: 2
        type: pair
  pair:
    seq:
      - id: x
        type: u1
      - id: y
        type: u1
