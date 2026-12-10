# The order in which the instances of a type are written. All of them are written from the bytes of one input, so where
# they overlap the bytes agree and any order gives the input again, also where the value of an instance does not read
# all that it covers: `b_text` covers the bytes after its terminator, which `a_num` reads, and its output keeps them
# (written from its value, it would write the terminator byte over them)
meta:
  id: x_inst_order
  endian: le
seq:
  - id: head
    type: u1
instances:
  a_num:
    pos: 3
    type: u4
  b_text:
    pos: 1
    type: str
    size: 8
    terminator: 0
    encoding: ASCII
  c_text:
    pos: 2
    type: str
    size: 6
    terminator: 0
    encoding: ASCII
