meta:
  id: x_rep_io_arg
  endian: le
doc: |
  A repetition whose elements take what the stream says as an argument: the position before the element
  (`_io.pos`), the size of the stream and whether it is at its end. The element is read again by the cursor of the
  repetition, which has a stream of its own.
seq:
  - id: count
    type: u1
  - id: counted
    type: item(_io.pos, _io.size)
    repeat: expr
    repeat-expr: count
  - id: rest
    type: tail(_io.pos, _io.size - _io.pos)
    repeat: eos
types:
  item:
    params:
      - id: ofs
        type: u4
      - id: total
        type: u4
    seq:
      - id: len
        type: u1
      - id: body
        size: len
    instances:
      next_ofs:
        value: ofs + 1 + len
      left:
        value: total - next_ofs
  tail:
    params:
      - id: ofs
        type: u4
      - id: left
        type: u4
    seq:
      - id: value
        type: u1
    instances:
      sum:
        value: ofs + left
      is_last:
        value: left == 1
