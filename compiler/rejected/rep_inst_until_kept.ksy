# error: parse instance `inst` used in an expression (it cannot be kept: it has `repeat-until`)
#
# An instance that the `seq` needs is read by `Parse` and kept in the record; with `repeat-until` the number of
# elements is not known before the loop has run, and the record keeps the slice of integers only for `repeat-expr` and
# `repeat-eos`.
meta:
  id: rep_inst_until_kept
seq:
  - id: a
    size: 0
    if: inst.size == 0
instances:
  inst:
    pos: 0
    type: u1
    repeat: until
    repeat-until: _ == 0
