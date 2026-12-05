# error: whose elements can read nothing, where the types contain each other
# options: --read-write
#
# The elements of `items` can be empty (all their fields have a condition), and their type holds a field that is
# parsed late. The loop that writes them could not stop at the first element that reads nothing, so a count of
# billions in a short input would take billions of turns.
meta:
  id: write_cycle_empty
seq:
  - id: num_items
    type: u4le
  - id: items
    type: a
    repeat: expr
    repeat-expr: num_items
types:
  a:
    seq:
      - id: b
        type: b
        if: false
  b:
    seq:
      - id: kind
        type: u1
      - id: a
        type: a
        if: kind == 1
