# error: which an expression of the `seq` or of a parse instance of the same type uses
#
# The other targets keep the value of the first use of an instance. Here that is in the middle of the parse, at the
# position after `a`, and the accessor of the Ada backend delivers the position at the end of it.
meta:
  id: io_value_used_early
  endian: le
seq:
  - id: a
    type: u2
  - id: b
    type: u2
    if: here > 1
  - id: c
    type: u2
instances:
  here:
    value: _io.pos
