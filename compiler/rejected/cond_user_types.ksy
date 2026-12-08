# error: conditional expression between values of the types
meta:
  id: cond_user_types
seq:
  - id: flag
    type: u1
  - id: a
    type: one
  - id: b
    type: two
instances:
  pick:
    value: 'flag == 1 ? a : b'
types:
  one:
    seq:
      - id: x
        type: u1
  two:
    seq:
      - id: x
        type: u1
