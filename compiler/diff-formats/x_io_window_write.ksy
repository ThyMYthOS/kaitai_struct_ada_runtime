meta:
  id: x_io_window_write
  endian: le
doc: |
  Parse instances that read the window of a field, as `Write` has to write them, in the shapes that
  `x_io_window` does not have: a value of a user type read from the window of a field of the root, whose type has an
  instance of the root stream and one of its own window itself; an instance with a condition; an instance of a type
  under a `switch-on` and in a window that lies in another window.
seq:
  - id: num_refs
    type: u1
  - id: refs
    type: ref
    repeat: expr
    repeat-expr: num_refs
  - id: kind
    type: u1
  - id: choice
    size: 4
    type:
      switch-on: kind
      cases:
        1: ref
        _: pool
  - id: outer
    size: 6
    type: outer_box
  - id: tail
    size-eos: true
    type: pool
types:
  ref:
    seq:
      - id: at
        type: u1
      - id: flag
        type: u1
    instances:
      item:
        io: _root.tail._io
        pos: at
        type: item
      marked:
        io: _root.tail._io
        pos: at
        type: u1
        if: flag != 0
  item:
    seq:
      - id: ofs_far
        type: u1
      - id: box
        size: 2
        type: pool
    instances:
      far:
        io: _root._io
        pos: ofs_far
        size: 1
      in_box:
        io: box._io
        pos: 1
        type: u1
  outer_box:
    seq:
      - id: head
        type: u1
      - id: inner
        size: 3
        type: pool
    instances:
      inner_last:
        io: inner._io
        pos: 2
        type: u1
      from_tail:
        io: _root.tail._io
        pos: head
        size: 2
  pool:
    seq:
      - id: data
        size-eos: true
