# error: parse instance with `repeat` whose elements are integers or floats of a fixed size, that the `seq` does not need
#
# The procedure of such an instance gives a cursor, which delivers structures, bytes and strings. Integers of a fixed
# size are a slice, which an instance that `Parse` does not read has no place for in `This`.
meta:
  id: rep_inst_fixed
  endian: le
seq:
  - id: ofs
    type: u1
instances:
  words:
    pos: ofs
    type: u2
    repeat: expr
    repeat-expr: 3
