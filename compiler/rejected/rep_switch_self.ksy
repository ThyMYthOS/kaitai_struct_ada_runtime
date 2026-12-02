# error: `switch-on` or an argument of a case of the repeated field `items` that uses the field itself
#
# The other targets evaluate `items.size` with the elements up to the current one in the field (`len(self.items)` is the
# number of the element), while the field of `Parse` is whole or empty when the element is parsed.
meta:
  id: rep_switch_self
seq:
  - id: items
    size: 1
    repeat: expr
    repeat-expr: 3
    type:
      switch-on: items.size
      cases:
        0: one
        1: one
        _: one
types:
  one:
    seq:
      - id: a
        size-eos: true
