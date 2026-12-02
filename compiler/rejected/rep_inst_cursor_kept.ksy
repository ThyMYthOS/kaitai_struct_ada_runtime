# error: parse instance `inst` used in an expression (it cannot be kept: it has `repeat` and its elements are not integers or floats of a fixed size)
#
# Kept elements would have to be a cursor in the record, and no description needs it.
meta:
  id: rep_inst_cursor_kept
seq:
  - id: a
    size: 0
    if: inst.size == 0
instances:
  inst:
    pos: 0
    type: item
    repeat: expr
    repeat-expr: 2
types:
  item:
    seq:
      - id: v
        type: u1
