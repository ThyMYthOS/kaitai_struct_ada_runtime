# error: that is cast to `param_whole_two_casts::one` and `param_whole_two_casts::two`: the value would have to be several types
meta:
  id: param_whole_two_casts
seq:
  - id: first
    type: one
  - id: use
    type: wants(first)
types:
  one:
    seq:
      - id: n
        type: u1
  two:
    seq:
      - id: n
        type: u1
  wants:
    params:
      - id: o
        type: struct
    instances:
      as_one:
        value: o.as<one>
      as_two:
        value: o.as<two>
