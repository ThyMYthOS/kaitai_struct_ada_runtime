# error: value instance `again` that is the parse instance `tail`, which has `if`
meta:
  id: cast_alias_if
seq:
  - id: flag
    type: u1
instances:
  tail:
    pos: 1
    type: u1
    if: flag != 0
  again:
    value: tail
types: {}
