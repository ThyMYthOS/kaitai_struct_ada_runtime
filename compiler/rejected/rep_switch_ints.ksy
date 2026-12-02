# error: repetition of a field whose type depends on a value and has only integer cases
#
# The elements would be integers of the widest case, held without a type of their own; a description that needs it
# gives the elements one type of their own.
meta:
  id: rep_switch_ints
  endian: le
seq:
  - id: kinds
    type: u1
    repeat: expr
    repeat-expr: 2
  - id: items
    repeat: expr
    repeat-expr: 2
    type:
      switch-on: kinds[_index]
      cases:
        1: u1
        2: u2
        _: u4
