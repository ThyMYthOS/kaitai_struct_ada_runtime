# error: cast of the field `body` to `three`: none of its cases has that type
meta:
  id: cast_no_case
seq:
  - id: tag
    type: u1
  - id: body
    type:
      switch-on: tag
      cases:
        1: one
        2: two
instances:
  z:
    value: body.as<three>
types:
  one:
    seq:
      - id: n
        type: u1
  two:
    seq:
      - id: n
        type: u1
  three:
    seq:
      - id: n
        type: u1
