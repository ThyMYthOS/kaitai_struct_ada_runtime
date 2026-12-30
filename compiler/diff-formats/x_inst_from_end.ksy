meta:
  id: x_inst_from_end
  endian: le
doc: |
  Parse instances at a position that is counted from the end of the stream (`_io.size`), which do not read up to the
  end: the output has to be as long as the stream of the input, or the positions are others when it is read again.
  In the top-level type and in a window.
seq:
  - id: head
    type: u1
  - id: box
    size: 8
    type: boxed
instances:
  near_end:
    pos: _io.size - 4
    type: u1
types:
  boxed:
    seq:
      - id: first
        type: u1
    instances:
      near_end:
        pos: _io.size - 3
        type: u1
