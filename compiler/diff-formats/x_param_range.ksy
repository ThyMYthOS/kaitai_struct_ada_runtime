# an argument outside the range of the parameter: Ada does not parse it, the other targets do
meta:
  id: x_param_range
  endian: le
seq:
  - id: base
    type: u1
  - id: item
    type: item(base + 200)
types:
  item:
    params:
      - id: n
        type: u1
    seq:
      - id: v
        type: u1
    instances:
      twice:
        value: n * 2
