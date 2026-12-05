# error: `scale` has the type float; a value from outside is an integer, a boolean or an enumeration, or a parameter of a user type that is kept as a whole
meta:
  id: float_parameter
  endian: le
seq:
  - id: inner
    type: item(2.5)
types:
  item:
    params:
      - id: scale
        type: f8
    seq:
      - id: v
        type: u1
    instances:
      scaled:
        value: v * scale
