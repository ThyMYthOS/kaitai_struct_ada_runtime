meta:
  id: x_inst_pos
  endian: le
doc: |
  Parse instances that the `seq` needs and whose position depends on `_io.pos` or `_io.eof`: the position of the stream
  where an expression first needs the instance, which `Write` has to know to put the instance back. `n_rows` is needed
  by the `repeat-expr` of `rows` (the position at the start of the field), `stop` by the `repeat-until` of `marks` (the
  position after the first element), `ready` by the `if` of `late` and `szv` by the `size` of `sized`, from the position
  where that field starts. `ready2` depends on `ready` and not on `_io.pos` itself. `win` has a stream of its own,
  where `len`, `probe` and `ending` (`_io.eof`) count from the start of the window. Instances lie over the fields that
  come before and after them, and the one of `win` in the data of the parent. The field `ready_at` has the name of the
  component that holds the position of `ready`.
seq:
  - id: head
    type: u1
  - id: rows
    type: u1
    repeat: expr
    repeat-expr: n_rows
  - id: win
    size: 8
    type: inner
  - id: marks
    type: u1
    repeat: until
    repeat-until: _ == stop
  - id: late
    type: u1
    if: ready != 0
  - id: sized
    size: szv
  - id: opt2
    type: u1
    if: ready2 != 0
  - id: ready_at
    type: u1
  - id: tail
    type: u1
    repeat: eos
instances:
  n_rows:
    pos: _io.pos + 9
    type: u1
  stop:
    pos: _io.pos + 4
    type: u1
  ready:
    pos: _io.pos + 1
    type: u1
  szv:
    pos: _io.pos + 3
    type: u1
  ready2:
    pos: ready + 20
    type: u1
types:
  inner:
    seq:
      - id: a
        type: u1
      - id: body
        size: len
      - id: z
        type: u1
        if: probe > 0
      - id: rest
        size-eos: true
      - id: last
        type: u1
        if: ending == 7
    instances:
      len:
        pos: _io.pos + 2
        type: u1
      probe:
        pos: '_io.eof ? 0 : 1'
        type: u1
      ending:
        pos: '_io.eof ? 0 : 1'
        type: u1
