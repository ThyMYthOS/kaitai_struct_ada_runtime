# _io.size, _io.pos and _io.eof in value instances: the stream as it is after the type has been parsed. For the
# top-level type that is the whole data, for a type with `size` the substream of the field, wherever the type stopped
# reading.
meta:
  id: x_io_value
  endian: le
seq:
  - id: head
    type: u1
  - id: one
    size: 4
    type: item
  - id: two
    size: 6
    type: item
  - id: bits
    size: 2
    type: bit_item
  - id: wrap
    size: 5
    type: wrap_type
  - id: tail
    type: u2
    if: head != 0
instances:
  root_pos:
    value: _io.pos
  root_eof:
    value: _io.eof
  root_size:
    value: _io.size
  root_left:
    value: _io.size - _io.pos
types:
  item:
    seq:
      - id: first
        type: u2
      - id: second
        type: u2
        if: not _io.eof
      - id: third
        type: u1
        if: _io.size - _io.pos > 1
    instances:
      at_end:
        value: _io.eof
      end_pos:
        value: _io.pos
      total:
        value: _io.size
      left:
        value: _io.size - _io.pos
      long_left:
        value: (_io.size - _io.pos) > 1
      cond_pos:
        value: "second > 0 ? _io.pos : -1"
        if: not _io.eof
  bit_item:
    seq:
      - id: a
        type: b3
      - id: b
        type: b4
        if: _io.size > 1
    instances:
      bits_eof:
        value: _io.eof
      bits_pos:
        value: _io.pos
  wrap_type:
    seq:
      - id: inner
        size: 4
        type: item
      - id: more
        type: u1
    instances:
      wrap_pos:
        value: _io.pos
      wrap_eof:
        value: _io.eof
      inner_end:
        value: inner.end_pos
