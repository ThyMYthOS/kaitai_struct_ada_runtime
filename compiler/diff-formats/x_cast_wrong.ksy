# the cast of a case that the value is not: p and q have the same member, so the other targets read it from the other type
meta:
  id: x_cast_wrong
seq:
  - id: tag
    type: u1
  - id: body
    type:
      switch-on: tag
      cases:
        1: p
        2: q
instances:
  as_q_n:
    value: body.as<q>.n
types:
  p:
    seq:
      - id: n
        type: u1
  q:
    seq:
      - id: n
        type: u1
