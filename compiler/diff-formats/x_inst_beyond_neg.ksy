# a negative position fails in the other targets, also where nothing is read; here too
meta:
  id: x_inst_beyond_neg
  endian: le
seq:
  - id: ofs
    type: u1
instances:
  nothing_neg:
    pos: ofs - 8
    size: 0
  empty_neg:
    pos: ofs - 8
    type: empty_type
types:
  empty_type: {}
