# a parse instance that reads nothing, at a position beyond the end of the data, whose type asks `_io.pos`: the other
# targets give the position that was asked for.  The instance keeps `Seek` and fails there, rather than deliver the
# end of the data as the position (a known difference of scripts/diff-python.sh)
meta:
  id: x_inst_beyond_pos
  endian: le
seq:
  - id: ofs
    type: u2
instances:
  sub:
    pos: ofs
    type: sub_type
  nested:
    pos: ofs
    type: outer_type
types:
  sub_type:
    seq:
      - id: far
        size: 0
        if: _io.pos > 4
      - id: near
        size: 0
        if: _io.pos <= 4
  outer_type:
    seq:
      - id: inner
        type: sub_type
