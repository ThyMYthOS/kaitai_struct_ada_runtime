# parse instances that read nothing, at a position at the end of the data or beyond it: the other targets do not
# look at the position, only a read there fails
meta:
  id: x_inst_beyond
  endian: le
seq:
  - id: ofs
    type: u2
  - id: len
    type: u1
  - id: flag
    type: u1
  - id: win
    size: 3
    type: win_type
  - id: marker
    type: u1
    if: kept_empty.size == 0
  - id: counted
    size: kept_rep.size
instances:
  # read by Parse, because the fields above need them
  kept_empty:
    pos: ofs
    size: 0
  kept_rep:
    pos: ofs
    type: u1
    repeat: expr
    repeat-expr: len
  nothing_at_ofs:
    pos: ofs
    size: 0
  nothing_after:
    pos: _io.size + ofs
    size: 0
  nothing_far:
    pos: 1000
    size: 0
  empty_user:
    pos: ofs
    type: empty_type
  optional_user:
    pos: ofs
    type: optional_type(0)
  dynamic_bytes:
    pos: ofs
    size: len
  dynamic_str:
    pos: ofs
    size: len
    type: str
    encoding: ASCII
  text_zero:
    pos: ofs
    size: 0
    type: str
    encoding: UTF-8
  flagged:
    pos: ofs
    type: u1
    if: flag != 0
  root_nothing:
    io: _root._io
    pos: ofs
    size: 0
  win_nothing:
    io: win._io
    pos: ofs
    size: 0
types:
  empty_type: {}
  optional_type:
    params:
      - id: n
        type: u1
    seq:
      - id: a
        type: u1
        if: n > 0
  win_type:
    seq:
      - id: all
        size-eos: true
