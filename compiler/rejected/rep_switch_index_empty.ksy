# error: repetition whose count comes from the data, whose elements may read nothing, and whose parse depends on `_index`
#
# The case `_` is a type that reads nothing, and the number of elements is the one in the data: nothing bounds the
# loop, since the elements after one that read nothing are not all the same (the value that is switched on is the
# number of the element).
meta:
  id: rep_switch_index_empty
seq:
  - id: qty
    type: u4le
  - id: items
    repeat: expr
    repeat-expr: qty
    type:
      switch-on: _index
      cases:
        0: one
        _: nothing
types:
  one:
    seq:
      - id: a
        type: u1
  nothing:
    seq: []
