# error: a choice between a slice of the input and another bytes or string value
meta:
  id: made_ternary_slice
  encoding: UTF-8
seq:
  - id: flag
    type: u1
  - id: name
    type: str
    size: 3
instances:
  pick:
    value: 'flag == 1 ? name : "none"'
