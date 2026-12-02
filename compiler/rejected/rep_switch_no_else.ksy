# error: repetition of a field whose type depends on a value, with no `_` case and no size
#
# The other targets add an element only where a case applies, so an element that no case names is left out of the
# array and the ones after it move down by one. The loop of `Parse` counts every turn, so the numbers would differ.
meta:
  id: rep_switch_no_else
  endian: le
seq:
  - id: kinds
    type: u1
    repeat: expr
    repeat-expr: 3
  - id: items
    repeat: expr
    repeat-expr: 3
    type:
      switch-on: kinds[_index]
      cases:
        1: one
        2: two
types:
  one:
    seq:
      - id: a
        type: u1
  two:
    seq:
      - id: b
        type: u2
