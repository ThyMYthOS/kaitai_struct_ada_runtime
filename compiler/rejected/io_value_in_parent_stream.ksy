# error: which is also read in the stream of its parent
#
# `_io.pos` in a value instance is where the stream of the type is when the instance is first asked. A type that is
# read in the stream of its parent leaves that stream wherever the parent goes on, and the other targets take the
# position at the moment of the first call, so the record would have to know where the parent has got to.
meta:
  id: io_value_in_parent_stream
  endian: le
seq:
  - id: first
    type: item
  - id: second
    type: item
types:
  item:
    seq:
      - id: a
        type: u2
    instances:
      end_pos:
        value: _io.pos
