# error: parse instance `entries` used in an expression (it cannot be kept: it has `repeat` and its elements are not integers or floats of a fixed size)
#
# An instance with a position that the `seq` does not need is parsed when it is asked for, and a value instance is an
# expression function that cannot read the buffer.
meta:
  id: rep_inst_size_value
  endian: le
seq:
  - id: ofs
    type: u1
instances:
  entries:
    pos: ofs
    size: 2
    repeat: expr
    repeat-expr: 2
  num_entries:
    value: entries.size
